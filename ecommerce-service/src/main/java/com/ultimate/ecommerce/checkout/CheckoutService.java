package com.ultimate.ecommerce.checkout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.cart.CartService;
import com.ultimate.ecommerce.checkout.CheckoutDtos.CheckoutRequest;
import com.ultimate.ecommerce.checkout.CheckoutDtos.CheckoutResponse;
import com.ultimate.ecommerce.checkout.CheckoutDtos.Line;
import com.ultimate.ecommerce.common.Ulid;
import com.ultimate.ecommerce.domain.AppUser;
import com.ultimate.ecommerce.domain.*;
import com.ultimate.ecommerce.event.Events;
import com.ultimate.ecommerce.event.OutboxWriter;
import com.ultimate.ecommerce.repo.*;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class CheckoutService {

    private static final Set<String> FORCE_FAILURES =
            Set.of("insufficient_funds", "gateway_timeout", "risk_block", "limit_exceeded");

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderSagaRepository sagaRepository;
    private final ProductRepository productRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final OutboxWriter outbox;
    private final CartService cartService;
    private final ObjectMapper objectMapper;

    public record Result(CheckoutResponse body, boolean created, String cartId) {}

    @Transactional
    @SneakyThrows
    public Result checkout(String idempotencyKey, CheckoutRequest req, String cartId, AppUser user) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }
        if (req == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }
        // Signed in: the account owns the order and its email is the canonical customerId;
        // a saved default bank account fills in when the body omits one. Guest: as before.
        String customerId = user != null ? user.getEmail() : req.customerId();
        if (customerId == null || customerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerId is required");
        }
        String bankAccountId = req.bankAccountId() != null && !req.bankAccountId().isBlank()
                ? req.bankAccountId().trim()
                : (user != null ? user.getDefaultBankAccountId() : null);
        if (bankAccountId == null || bankAccountId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bankAccountId is required");
        }
        String force = req.forceFailure();
        if (force != null && !force.isBlank() && !FORCE_FAILURES.contains(force)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid forceFailure: " + force);
        }

        // resolve lines: body wins, else current cart
        List<Line> lines = req.items();
        if (lines == null || lines.isEmpty()) {
            Map<String, Integer> cart = cartId == null ? Map.of() : cartService.raw(cartId);
            lines = cart.entrySet().stream().map(e -> new Line(e.getKey(), e.getValue())).toList();
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cart is empty");
        }
        for (Line l : lines) {
            if (l.sku() == null || l.sku().isBlank() || l.qty() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad line: " + l);
            }
        }

        String requestHash = hash(canonical(customerId, bankAccountId, lines, force));

        // Replay of an already-completed request?
        Result replay = resolveIdempotent(idempotencyKey, requestHash, cartId);
        if (replay != null) return replay;

        // Atomically claim the key. The DB unique index is the concurrency gate: of N
        // concurrent identical requests exactly one inserts the row (returns 1); the rest
        // block until it commits, then get 0 and replay its stored response.
        if (idempotencyKeyRepository.tryClaim(idempotencyKey, requestHash) == 0) {
            Result afterRace = resolveIdempotent(idempotencyKey, requestHash, cartId);
            if (afterRace != null) return afterRace;
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a checkout for this Idempotency-Key is already in progress");
        }

        // price the lines
        long total = 0;
        List<OrderItem> items = new ArrayList<>();
        for (Line l : lines) {
            Product p = productRepository.findById(l.sku())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown sku: " + l.sku()));
            if (!p.isActive()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "inactive sku: " + l.sku());
            }
            OrderItem it = new OrderItem();
            it.setSku(l.sku());
            it.setQty(l.qty());
            it.setUnitPaise(p.getPricePaise());
            items.add(it);
            total += (long) p.getPricePaise() * l.qty();
        }

        String orderId = Ulid.orderId();
        String traceId = UUID.randomUUID().toString();

        OrderEntity order = new OrderEntity();
        order.setId(orderId);
        order.setCustomerId(customerId);
        order.setUserId(user != null ? user.getId() : null);
        order.setBankAccountId(bankAccountId);
        order.setStatus("PENDING");
        order.setTotalPaise(total);
        order.setCurrency("INR");
        order.setTraceId(traceId);
        order.setCurrentAttempt(0);
        orderRepository.save(order);

        List<Map<String, Object>> eventLines = new ArrayList<>();
        for (OrderItem it : items) {
            it.setOrderId(orderId);
            orderItemRepository.save(it);
            Map<String, Object> el = new LinkedHashMap<>();
            el.put("sku", it.getSku());
            el.put("qty", it.getQty());
            el.put("unitPaise", it.getUnitPaise());
            eventLines.add(el);
        }

        OrderSaga saga = new OrderSaga();
        saga.setOrderId(orderId);
        saga.setState(OrderSaga.PENDING);
        saga.setLastEvent("checkout");
        saga.setPaymentAttempt(0);
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (force != null && !force.isBlank()) ctx.put("forceFailure", force);
        saga.setContext(objectMapper.writeValueAsString(ctx));
        sagaRepository.save(saga);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("customerId", customerId);
        payload.put("bankAccountId", bankAccountId);
        payload.put("currency", "INR");
        payload.put("totalPaise", total);
        payload.put("lines", eventLines);
        outbox.enqueue(Events.T_ORDER, Events.ORDER_CREATED, orderId, traceId, payload);

        CheckoutResponse resp = new CheckoutResponse(orderId, traceId, "PENDING");
        idempotencyKeyRepository.complete(idempotencyKey, objectMapper.writeValueAsString(resp));

        return new Result(resp, true, cartId);
    }

    /**
     * Returns a replay Result if this key is already COMPLETED, null if it is unclaimed or
     * still IN_PROGRESS. Throws 409 if the same key was used with a different body.
     */
    @SneakyThrows
    private Result resolveIdempotent(String key, String requestHash, String cartId) {
        IdempotencyKey row = idempotencyKeyRepository.findById(key).orElse(null);
        if (row == null) return null;
        if (!row.getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency-Key already used with a different request body");
        }
        if (IdempotencyKey.COMPLETED.equals(row.getStatus()) && row.getResponseJson() != null) {
            return new Result(objectMapper.readValue(row.getResponseJson(), CheckoutResponse.class), false, cartId);
        }
        return null;
    }

    private static String canonical(String customerId, String bankAccountId, List<Line> lines, String force) {
        List<String> parts = new ArrayList<>();
        parts.add("c=" + customerId);
        parts.add("b=" + (bankAccountId == null ? "" : bankAccountId));
        parts.add("f=" + (force == null ? "" : force));
        lines.stream()
                .map(l -> l.sku() + "x" + l.qty())
                .sorted()
                .forEach(parts::add);
        return String.join("|", parts);
    }

    @SneakyThrows
    private static String hash(String s) {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
