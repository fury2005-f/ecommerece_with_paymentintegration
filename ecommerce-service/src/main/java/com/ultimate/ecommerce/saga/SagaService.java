package com.ultimate.ecommerce.saga;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.catalog.CacheService;
import com.ultimate.ecommerce.domain.*;
import com.ultimate.ecommerce.event.EventEnvelope;
import com.ultimate.ecommerce.event.Events;
import com.ultimate.ecommerce.event.OutboxWriter;
import com.ultimate.ecommerce.repo.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * The orchestrated checkout saga. Every public entry point is idempotent (dedup on
 * envelope.eventId via {@code processed_event}) and does its whole state change +
 * outbox write(s) + timeline row in ONE transaction.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SagaService {

    public static final String CONSUMER = "ecommerce-saga";

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderSagaRepository sagaRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryReservationRepository reservationRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final OutboxWriter outbox;
    private final CacheService cache;
    private final ObjectMapper objectMapper;

    // ---------------------------------------------------------------- dispatch

    @Transactional
    public void handle(String topic, String rawJson) {
        EventEnvelope env;
        try {
            env = objectMapper.readValue(rawJson, EventEnvelope.class);
        } catch (Exception e) {
            log.error("undeserializable envelope on {}: {}", topic, e.toString());
            throw new IllegalArgumentException("bad envelope", e);
        }
        if (env.eventId() == null || env.orderId() == null) {
            log.warn("envelope missing eventId/orderId on {} — skipping", topic);
            return;
        }

        var key = new ProcessedEvent.Key(env.eventId(), CONSUMER);
        if (processedEventRepository.existsById(key)) {
            log.debug("dup event {} ({}) — skip", env.eventId(), env.eventType());
            return;
        }

        MDC.put("traceId", env.traceId() == null ? "" : env.traceId());
        MDC.put("orderId", env.orderId());
        MDC.put("eventType", env.eventType() == null ? "" : env.eventType());
        try {
            outbox.journalIn(env.orderId(), env.eventType(), env.traceId(), summarize(env));
            dispatch(env);
            processedEventRepository.save(new ProcessedEvent(env.eventId(), CONSUMER));
        } finally {
            MDC.clear();
        }
    }

    private void dispatch(EventEnvelope env) {
        switch (env.eventType() == null ? "" : env.eventType()) {
            case Events.ORDER_CREATED -> onOrderCreated(env);
            case Events.INVENTORY_RESERVED -> onInventoryReserved(env);
            case Events.PAYMENT_SUCCEEDED -> onPaymentSucceeded(env);
            case Events.PAYMENT_FAILED -> onPaymentFailed(env);
            case Events.PAYMENT_REFUNDED -> onPaymentRefunded(env);
            case Events.PAYMENT_RECOVERED -> onPaymentRecovered(env);
            case Events.PAYMENT_RECOVERY_FAILED -> onPaymentRecoveryFailed(env);
            default -> log.debug("no saga handler for {} — journalled only", env.eventType());
        }
    }

    // ---------------------------------------------------------------- transitions

    void onOrderCreated(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.PENDING.equals(saga.getState())) {
            log.debug("OrderCreated for {} but saga state={} — ignore", orderId, saga == null ? null : saga.getState());
            return;
        }
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        List<OrderItem> items = orderItemRepository.findByOrderId(orderId);

        // pessimistic reserve
        Map<String, Inventory> locked = new LinkedHashMap<>();
        List<Map<String, Object>> shortfall = new ArrayList<>();
        for (OrderItem it : items) {
            Inventory inv = inventoryRepository.lockBySku(it.getSku()).orElse(null);
            if (inv == null || inv.freeToReserve() < it.getQty()) {
                shortfall.add(Map.of(
                        "sku", it.getSku(),
                        "requested", it.getQty(),
                        "available", inv == null ? 0 : Math.max(inv.freeToReserve(), 0)));
            } else {
                locked.put(it.getSku(), inv);
            }
        }

        if (!shortfall.isEmpty()) {
            setState(saga, OrderSaga.CANCELLED, Events.ORDER_CREATED);
            setOrderStatus(order, "CANCELLED");
            outbox.enqueue(Events.T_INVENTORY, Events.INVENTORY_RESERVATION_FAILED, orderId, env.traceId(),
                    orderedMap("orderId", orderId, "attempt", 1, "shortfall", shortfall));
            outbox.enqueue(Events.T_ORDER, Events.ORDER_CANCELLED, orderId, env.traceId(),
                    orderedMap("orderId", orderId, "reason", "inventory_reservation_failed",
                            "detail", "shortfall on " + shortfall.size() + " line(s)"));
            return;
        }

        List<Map<String, Object>> lines = new ArrayList<>();
        for (OrderItem it : items) {
            Inventory inv = locked.get(it.getSku());
            inv.setReserved(inv.getReserved() + it.getQty());
            inventoryRepository.save(inv);
            cache.setStock(it.getSku(), inv.freeToReserve());

            InventoryReservation r = new InventoryReservation();
            r.setOrderId(orderId);
            r.setSku(it.getSku());
            r.setQty(it.getQty());
            r.setStatus(InventoryReservation.ACTIVE);
            r.setAttempt(1);
            reservationRepository.save(r);

            lines.add(Map.of("sku", it.getSku(), "qty", it.getQty()));
        }

        setState(saga, OrderSaga.INVENTORY_RESERVED, Events.ORDER_CREATED);
        setOrderStatus(order, "INVENTORY_RESERVED");
        outbox.enqueue(Events.T_INVENTORY, Events.INVENTORY_RESERVED, orderId, env.traceId(),
                orderedMap("orderId", orderId, "reservationId", reservationId(orderId, 1), "attempt", 1, "lines", lines));
    }

    void onInventoryReserved(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.INVENTORY_RESERVED.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();

        int attempt = 1;
        order.setCurrentAttempt(attempt);
        orderRepository.save(order);
        saga.setPaymentAttempt(attempt);
        setState(saga, OrderSaga.PAYMENT_PENDING, Events.INVENTORY_RESERVED);
        setOrderStatus(order, "PAYMENT_PENDING");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("customerId", order.getCustomerId());
        payload.put("bankAccountId", order.getBankAccountId());
        payload.put("amountPaise", order.getTotalPaise());
        payload.put("currency", "INR");
        payload.put("idempotencyKey", orderId + ":" + attempt);
        payload.put("attempt", attempt);
        String force = forceFailureFromContext(saga);
        if (force != null) payload.put("forceFailure", force);

        outbox.enqueue(Events.T_PAYMENT, Events.PAYMENT_REQUESTED, orderId, env.traceId(), payload);
    }

    void onPaymentSucceeded(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null) return;
        if (OrderSaga.CONFIRMED.equals(saga.getState()) || OrderSaga.FULFILLED.equals(saga.getState())
                || closing(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        int attempt = Math.max(order.getCurrentAttempt(), env.payloadInt("attempt", 1));

        // commit active reservations
        List<InventoryReservation> active = reservationRepository.findByOrderIdAndStatus(orderId, InventoryReservation.ACTIVE);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (InventoryReservation r : active) {
            Inventory inv = inventoryRepository.lockBySku(r.getSku()).orElseThrow();
            inv.setReserved(Math.max(inv.getReserved() - r.getQty(), 0));
            inv.setAvailable(Math.max(inv.getAvailable() - r.getQty(), 0));
            inventoryRepository.save(inv);
            cache.setStock(r.getSku(), inv.freeToReserve());
            r.setStatus(InventoryReservation.COMMITTED);
            reservationRepository.save(r);
            lines.add(Map.of("sku", r.getSku(), "qty", r.getQty()));
        }

        setState(saga, OrderSaga.CONFIRMED, Events.PAYMENT_SUCCEEDED);
        setOrderStatus(order, "CONFIRMED");
        outbox.enqueue(Events.T_ORDER, Events.ORDER_CONFIRMED, orderId, env.traceId(),
                orderedMap("orderId", orderId, "confirmedAfterRecovery", attempt > 1));
    }

    void onPaymentFailed(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null) return;
        if (OrderSaga.RECOVERING.equals(saga.getState())
                || OrderSaga.CANCELLED.equals(saga.getState())
                || OrderSaga.CONFIRMED.equals(saga.getState())
                || OrderSaga.FULFILLED.equals(saga.getState())
                || closing(saga.getState())) return;

        // HOLD inventory (ARCHITECTURE.md §13.1). Nothing to emit — paysave consumes
        // PaymentFailed off payment-events itself.
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        saga.setRecoveringSince(Instant.now());
        setState(saga, OrderSaga.RECOVERING, Events.PAYMENT_FAILED);
        setOrderStatus(order, "RECOVERING");
    }

    void onPaymentRecovered(EventEnvelope env) {
        recharge(env.orderId(), env.traceId(), Events.PAYMENT_RECOVERED, false);
    }

    /** The shopper topped up and asked to pay again. Ownership is checked by the caller. */
    @Transactional
    public void retryPayment(String orderId, String traceId) {
        if (!recharge(orderId, traceId, "customer_retry", true)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "this order isn't waiting for a payment");
        }
    }

    private boolean recharge(String orderId, String traceId, String trigger, boolean customerRetry) {
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.RECOVERING.equals(saga.getState())) return false;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();

        int attempt = order.getCurrentAttempt() + 1;
        order.setCurrentAttempt(attempt);

        // re-validate ACTIVE reservations still cover every line
        List<OrderItem> items = orderItemRepository.findByOrderId(orderId);
        List<InventoryReservation> active = reservationRepository.findByOrderIdAndStatus(orderId, InventoryReservation.ACTIVE);
        Map<String, Integer> reservedBySku = new HashMap<>();
        for (InventoryReservation r : active) reservedBySku.merge(r.getSku(), r.getQty(), Integer::sum);

        boolean covered = true;
        for (OrderItem it : items) {
            if (reservedBySku.getOrDefault(it.getSku(), 0) < it.getQty()) covered = false;
        }

        if (!covered) {
            // try to re-grab the shortfall under lock
            boolean regrabbed = tryRegrab(orderId, items, reservedBySku, attempt);
            if (!regrabbed) {
                releaseActive(orderId, "payment_recovery_failed", traceId);
                setState(saga, OrderSaga.CANCELLED, trigger);
                setOrderStatus(order, "CANCELLED");
                outbox.enqueue(Events.T_ORDER, Events.ORDER_CANCELLED, orderId, traceId,
                        orderedMap("orderId", orderId, "reason", "payment_recovery_failed",
                                "detail", "inventory no longer available on recovery"));
                orderRepository.save(order);
                return true;
            }
        }

        orderRepository.save(order);
        saga.setPaymentAttempt(attempt);
        setState(saga, OrderSaga.PAYMENT_PENDING, trigger);
        setOrderStatus(order, "PAYMENT_PENDING");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("customerId", order.getCustomerId());
        payload.put("bankAccountId", order.getBankAccountId());
        payload.put("amountPaise", order.getTotalPaise());
        payload.put("currency", "INR");
        payload.put("idempotencyKey", orderId + ":" + attempt);
        payload.put("attempt", attempt);
        if (customerRetry) payload.put("customerRetry", true);
        outbox.enqueue(Events.T_PAYMENT, Events.PAYMENT_REQUESTED, orderId, traceId, payload);
        return true;
    }

    void onPaymentRecoveryFailed(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || OrderSaga.CANCELLED.equals(saga.getState()) || closing(saga.getState())
                || OrderSaga.CONFIRMED.equals(saga.getState()) || OrderSaga.FULFILLED.equals(saga.getState())
                || OrderSaga.PAYMENT_PENDING.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();

        releaseActive(orderId, "payment_recovery_failed", env.traceId());
        setState(saga, OrderSaga.CANCELLED, Events.PAYMENT_RECOVERY_FAILED);
        setOrderStatus(order, "CANCELLED");
        outbox.enqueue(Events.T_ORDER, Events.ORDER_CANCELLED, orderId, env.traceId(),
                orderedMap("orderId", orderId, "reason", "payment_recovery_failed",
                        "detail", env.payloadString("stoppingRule")));
    }

    /**
     * Bank's answer to a user cancel/return ({@code RefundRequested}). Finalizes the order:
     * record the refunded amount, put any still-held/committed stock back, and go terminal
     * ({@code CANCELLED} or {@code RETURNED}). Idempotent — only acts from the
     * {@code CANCELLING}/{@code RETURNING} holding state.
     */
    void onPaymentRefunded(EventEnvelope env) {
        String orderId = env.orderId();
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null) return;
        boolean returning = OrderSaga.RETURNING.equals(saga.getState());
        if (!returning && !OrderSaga.CANCELLING.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();

        long refunded = env.payloadLong("amountPaise", 0);
        order.setRefundedPaise(refunded);

        // restock: ACTIVE reservations were only held (reserved++); COMMITTED ones were
        // subtracted from available at confirm — put them back.
        List<Map<String, Object>> lines = new ArrayList<>();
        for (InventoryReservation r : reservationRepository.findByOrderId(orderId)) {
            if (!InventoryReservation.ACTIVE.equals(r.getStatus())
                    && !InventoryReservation.COMMITTED.equals(r.getStatus())) continue;
            Inventory inv = inventoryRepository.lockBySku(r.getSku()).orElseThrow();
            if (InventoryReservation.ACTIVE.equals(r.getStatus())) {
                inv.setReserved(Math.max(inv.getReserved() - r.getQty(), 0));
            } else {
                inv.setAvailable(inv.getAvailable() + r.getQty());
            }
            inventoryRepository.save(inv);
            cache.setStock(r.getSku(), inv.freeToReserve());
            r.setStatus(InventoryReservation.RELEASED);
            reservationRepository.save(r);
            lines.add(Map.of("sku", r.getSku(), "qty", r.getQty()));
        }

        String terminal = returning ? OrderSaga.RETURNED : OrderSaga.CANCELLED;
        setState(saga, terminal, Events.PAYMENT_REFUNDED);
        setOrderStatus(order, terminal);
        orderRepository.save(order);

        if (!lines.isEmpty()) {
            outbox.enqueue(Events.T_INVENTORY, Events.INVENTORY_RELEASED, orderId, env.traceId(),
                    orderedMap("orderId", orderId, "reservationId", reservationId(orderId, 1),
                            "reason", returning ? "order_returned" : "order_cancelled", "lines", lines));
        }
        outbox.enqueue(Events.T_ORDER, returning ? Events.ORDER_RETURNED : Events.ORDER_CANCELLED, orderId,
                env.traceId(), orderedMap("orderId", orderId,
                        "reason", returning ? "user_returned" : "user_cancelled",
                        "refundedPaise", refunded));
        log.info("{} finalized for {} — refunded {}p, restocked {} line(s)",
                returning ? "return" : "cancel", orderId, refunded, lines.size());
    }

    private static boolean closing(String state) {
        return OrderSaga.CANCELLING.equals(state) || OrderSaga.RETURNING.equals(state)
                || OrderSaga.RETURNED.equals(state);
    }

    // ---------------------------------------------------------------- sweeps

    /** Confirmed orders become FULFILLED after the configured delay. */
    @Transactional
    public void fulfilConfirmed(String orderId, String traceId) {
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.CONFIRMED.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        setState(saga, OrderSaga.FULFILLED, "fulfilment");
        setOrderStatus(order, "FULFILLED");
        outbox.enqueue(Events.T_ORDER, Events.ORDER_FULFILLED, orderId, traceId,
                orderedMap("orderId", orderId, "fulfilledAt", Instant.now().toString()));
    }

    /** Orders stuck in RECOVERING past the timeout are cancelled and inventory released. */
    @Transactional
    public void timeoutRecovering(String orderId, String traceId) {
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.RECOVERING.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        releaseActive(orderId, "saga_timeout", traceId);
        setState(saga, OrderSaga.CANCELLED, "saga_timeout");
        setOrderStatus(order, "CANCELLED");
        outbox.enqueue(Events.T_ORDER, Events.ORDER_CANCELLED, orderId, traceId,
                orderedMap("orderId", orderId, "reason", "saga_timeout", "detail", "recovery window elapsed"));
    }

    /**
     * Orders stuck in PAYMENT_PENDING past {@code app.saga.payment-timeout-seconds}: the
     * bank never answered (unreachable or slow). Move the order into RECOVERING — inventory
     * stays held, exactly as for a real {@code PaymentFailed} — and emit a synthetic
     * {@code PaymentFailed(gateway_timeout)} onto {@code payment-events} so paysave's
     * recovery flow picks it up through the same path (ARCHITECTURE.md §5). Idempotent: a
     * late real {@code PaymentSucceeded}/{@code PaymentFailed} for the same attempt is still
     * handled correctly by {@code onPaymentSucceeded} / {@code onPaymentFailed}, and the
     * bank's idempotency key means the synthetic event never causes a double charge.
     */
    @Transactional
    public void timeoutPaymentPending(String orderId, String traceId) {
        OrderSaga saga = sagaRepository.findById(orderId).orElse(null);
        if (saga == null || !OrderSaga.PAYMENT_PENDING.equals(saga.getState())) return;
        OrderEntity order = orderRepository.findById(orderId).orElseThrow();
        int attempt = Math.max(order.getCurrentAttempt(), Math.max(saga.getPaymentAttempt(), 1));

        saga.setRecoveringSince(Instant.now());
        setState(saga, OrderSaga.RECOVERING, "payment_timeout");
        setOrderStatus(order, "RECOVERING");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("idempotencyKey", orderId + ":" + attempt);
        payload.put("attempt", attempt);
        payload.put("reasonCode", "gateway_timeout");
        payload.put("reasonDetail", "bank-payment-service did not respond within the payment timeout window");
        payload.put("bankAccountId", order.getBankAccountId());
        payload.put("amountPaise", order.getTotalPaise());
        payload.put("customerId", order.getCustomerId());
        outbox.enqueue(Events.T_PAYMENT, Events.PAYMENT_FAILED, orderId, traceId, payload);
        log.info("payment-timeout: {} -> RECOVERING, emitted synthetic PaymentFailed(gateway_timeout)", orderId);
    }

    // ---------------------------------------------------------------- helpers

    private boolean tryRegrab(String orderId, List<OrderItem> items, Map<String, Integer> reservedBySku, int attempt) {
        List<Runnable> commits = new ArrayList<>();
        for (OrderItem it : items) {
            int have = reservedBySku.getOrDefault(it.getSku(), 0);
            int need = it.getQty() - have;
            if (need <= 0) continue;
            Inventory inv = inventoryRepository.lockBySku(it.getSku()).orElse(null);
            if (inv == null || inv.freeToReserve() < need) return false;
            final Inventory finv = inv;
            final int fneed = need;
            commits.add(() -> {
                finv.setReserved(finv.getReserved() + fneed);
                inventoryRepository.save(finv);
                cache.setStock(it.getSku(), finv.freeToReserve());
                InventoryReservation r = new InventoryReservation();
                r.setOrderId(orderId);
                r.setSku(it.getSku());
                r.setQty(fneed);
                r.setStatus(InventoryReservation.ACTIVE);
                r.setAttempt(attempt);
                reservationRepository.save(r);
            });
        }
        commits.forEach(Runnable::run);
        return true;
    }

    private void releaseActive(String orderId, String reason, String traceId) {
        List<InventoryReservation> active = reservationRepository.findByOrderIdAndStatus(orderId, InventoryReservation.ACTIVE);
        if (active.isEmpty()) return;
        List<Map<String, Object>> lines = new ArrayList<>();
        for (InventoryReservation r : active) {
            Inventory inv = inventoryRepository.lockBySku(r.getSku()).orElseThrow();
            inv.setReserved(Math.max(inv.getReserved() - r.getQty(), 0));
            inventoryRepository.save(inv);
            cache.setStock(r.getSku(), inv.freeToReserve());
            r.setStatus(InventoryReservation.RELEASED);
            reservationRepository.save(r);
            lines.add(Map.of("sku", r.getSku(), "qty", r.getQty()));
        }
        outbox.enqueue(Events.T_INVENTORY, Events.INVENTORY_RELEASED, orderId, traceId,
                orderedMap("orderId", orderId, "reservationId", reservationId(orderId, active.get(0).getAttempt()),
                        "reason", reason, "lines", lines));
    }

    private void setState(OrderSaga saga, String state, String lastEvent) {
        saga.setState(state);
        saga.setLastEvent(lastEvent);
        saga.setUpdatedAt(Instant.now());
        sagaRepository.save(saga);
    }

    private void setOrderStatus(OrderEntity order, String status) {
        order.setStatus(status);
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);
    }

    private String forceFailureFromContext(OrderSaga saga) {
        try {
            var node = objectMapper.readTree(saga.getContext() == null ? "{}" : saga.getContext());
            String f = node.path("forceFailure").asText(null);
            return (f == null || f.isBlank()) ? null : f;
        } catch (Exception e) {
            return null;
        }
    }

    private static String reservationId(String orderId, int attempt) {
        return "resv_" + orderId.replace("ord_", "") + "_" + attempt;
    }

    private static Map<String, Object> orderedMap(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    private String summarize(EventEnvelope env) {
        try {
            return objectMapper.writeValueAsString(env.payload());
        } catch (Exception e) {
            return "";
        }
    }
}
