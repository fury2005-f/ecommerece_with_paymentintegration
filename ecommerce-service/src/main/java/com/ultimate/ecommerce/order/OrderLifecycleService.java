package com.ultimate.ecommerce.order;

import com.ultimate.ecommerce.domain.AppUser;
import com.ultimate.ecommerce.domain.OrderEntity;
import com.ultimate.ecommerce.domain.OrderSaga;
import com.ultimate.ecommerce.event.Events;
import com.ultimate.ecommerce.event.OutboxWriter;
import com.ultimate.ecommerce.repo.OrderRepository;
import com.ultimate.ecommerce.repo.OrderSagaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * User-initiated cancel / return. Owner-only. Does NOT move money or inventory itself — it
 * flips the order into a {@code CANCELLING}/{@code RETURNING} holding state and emits ONE
 * {@code RefundRequested} event. {@code bank-payment-service} is authoritative on whether
 * there was a debit to give back; the saga finalizes the order on {@code PaymentRefunded}
 * (restock + terminal status + {@code OrderCancelled}/{@code OrderReturned}). Same
 * event-driven, idempotent shape as the rest of the system — no second refund path.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderLifecycleService {

    /** Cancel is allowed anywhere before fulfilment. Return is FULFILLED-only. */
    private static final Set<String> CANCELABLE = Set.of(
            "PENDING", "INVENTORY_RESERVED", "PAYMENT_PENDING", "RECOVERING", "CONFIRMED");

    private final OrderRepository orders;
    private final OrderSagaRepository sagas;
    private final OutboxWriter outbox;

    @Transactional
    public OrderEntity cancel(String orderId, AppUser user) {
        return act(orderId, user, false);
    }

    @Transactional
    public OrderEntity requestReturn(String orderId, AppUser user) {
        return act(orderId, user, true);
    }

    private OrderEntity act(String orderId, AppUser user, boolean isReturn) {
        OrderEntity o = orders.findById(orderId).orElseThrow(OrderLifecycleService::notFound);
        // Owner-only. A guest order (userId == null) or another user's order → 404, never 403,
        // so we don't confirm the order id even exists to someone who shouldn't see it.
        if (o.getUserId() == null || !o.getUserId().equals(user.getId())) {
            throw notFound();
        }
        OrderSaga s = sagas.findById(orderId).orElseThrow(OrderLifecycleService::notFound);
        String st = o.getStatus();

        if (isReturn) {
            if (!"FULFILLED".equals(st)) {
                throw conflict("only a fulfilled order can be returned (this one is " + st + ")");
            }
        } else if ("FULFILLED".equals(st)) {
            throw conflict("this order is already fulfilled — request a return instead");
        } else if (!CANCELABLE.contains(st)) {
            throw conflict("an order in status " + st + " can't be cancelled");
        }

        String holding = isReturn ? OrderSaga.RETURNING : OrderSaga.CANCELLING;
        Instant now = Instant.now();
        o.setStatus(holding);
        o.setUpdatedAt(now);
        orders.save(o);
        s.setState(holding);
        s.setLastEvent(isReturn ? "return_requested" : "cancel_requested");
        s.setUpdatedAt(now);
        sagas.save(s);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("bankAccountId", o.getBankAccountId());
        payload.put("amountPaise", o.getTotalPaise());
        payload.put("refundKey", orderId + ":refund");
        payload.put("reason", isReturn ? "returned" : "cancelled");
        outbox.enqueue(Events.T_PAYMENT, Events.REFUND_REQUESTED, orderId, o.getTraceId(), payload);

        log.info("{} requested for {} by {} (status {} -> {})",
                isReturn ? "return" : "cancel", orderId, user.getEmail(), st, holding);
        return o;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order");
    }

    private static ResponseStatusException conflict(String msg) {
        return new ResponseStatusException(HttpStatus.CONFLICT, msg);
    }
}
