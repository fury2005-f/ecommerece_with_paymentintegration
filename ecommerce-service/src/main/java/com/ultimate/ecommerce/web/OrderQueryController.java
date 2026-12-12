package com.ultimate.ecommerce.web;

import com.ultimate.ecommerce.auth.AuthService;
import com.ultimate.ecommerce.domain.*;
import com.ultimate.ecommerce.order.OrderLifecycleService;
import com.ultimate.ecommerce.repo.*;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderQueryController {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderSagaRepository sagaRepository;
    private final OrderEventLogRepository eventLogRepository;
    private final AuthService auth;
    private final OrderLifecycleService lifecycle;
    private final com.ultimate.ecommerce.saga.SagaService saga;

    public record ItemView(String sku, int qty, long unitPaise) {}
    public record OrderView(String id, String customerId, String bankAccountId, String status,
                            long totalPaise, long refundedPaise, String currency, String traceId, int currentAttempt,
                            boolean mine, Instant createdAt, Instant updatedAt,
                            String sagaState, String sagaLastEvent, int paymentAttempt,
                            Instant recoveringSince, List<ItemView> items) {}
    public record OrderSummary(String id, String status, long totalPaise, long refundedPaise,
                               String currency, Instant createdAt, int itemCount, String firstItemName) {}
    public record TimelineEntry(String direction, String lane, String eventType, String traceId,
                                String summary, Instant at) {}

    /** The signed-in user's own orders, newest first. */
    @GetMapping
    public List<OrderSummary> myOrders(HttpServletRequest req) {
        AppUser me = auth.requireUser(req);
        return orderRepository.findByUserIdOrderByCreatedAtDesc(me.getId()).stream().map(o -> {
            List<OrderItem> items = orderItemRepository.findByOrderId(o.getId());
            int count = items.stream().mapToInt(OrderItem::getQty).sum();
            String first = items.isEmpty() ? null : items.get(0).getSku();
            return new OrderSummary(o.getId(), o.getStatus(), o.getTotalPaise(), o.getRefundedPaise(),
                    o.getCurrency(), o.getCreatedAt(), count, first);
        }).toList();
    }

    @GetMapping("/{id}")
    public OrderView order(@PathVariable String id, HttpServletRequest req) {
        OrderEntity o = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order"));
        boolean mine = isOwner(o, req);
        // An owned order is private to its owner; a guest order (no userId) stays open so the
        // post-checkout tracking page works without an account.
        if (o.getUserId() != null && !mine) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order");
        }
        OrderSaga s = sagaRepository.findById(id).orElse(null);
        List<ItemView> items = orderItemRepository.findByOrderId(id).stream()
                .map(i -> new ItemView(i.getSku(), i.getQty(), i.getUnitPaise())).toList();
        return new OrderView(o.getId(), o.getCustomerId(), o.getBankAccountId(), o.getStatus(),
                o.getTotalPaise(), o.getRefundedPaise(), o.getCurrency(), o.getTraceId(), o.getCurrentAttempt(),
                mine, o.getCreatedAt(), o.getUpdatedAt(),
                s == null ? null : s.getState(), s == null ? null : s.getLastEvent(),
                s == null ? 0 : s.getPaymentAttempt(), s == null ? null : s.getRecoveringSince(),
                items);
    }

    @GetMapping("/{id}/timeline")
    public List<TimelineEntry> timeline(@PathVariable String id, HttpServletRequest req) {
        OrderEntity o = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order"));
        if (o.getUserId() != null && !isOwner(o, req)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order");
        }
        return eventLogRepository.findByOrderIdOrderByAtAscIdAsc(id).stream()
                .map(e -> new TimelineEntry(e.getDirection(), e.getLane(), e.getEventType(),
                        e.getTraceId(), e.getPayloadSummary(), e.getAt()))
                .toList();
    }

    /** Cancel a not-yet-fulfilled order. Owner-only. Refunds any debit via the event bus. */
    @PostMapping("/{id}/cancel")
    public OrderView cancel(@PathVariable String id, HttpServletRequest req) {
        AppUser me = auth.requireUser(req);
        lifecycle.cancel(id, me);
        return order(id, req);
    }

    /** Return a fulfilled order. Owner-only. Refunds the debit via the event bus. */
    @PostMapping("/{id}/return")
    public OrderView returnOrder(@PathVariable String id, HttpServletRequest req) {
        AppUser me = auth.requireUser(req);
        lifecycle.requestReturn(id, me);
        return order(id, req);
    }

    /** Charge again after the shopper added money. Owner-only. */
    @PostMapping("/{id}/retry-payment")
    public OrderView retryPayment(@PathVariable String id, HttpServletRequest req) {
        auth.requireUser(req);
        OrderEntity o = orderRepository.findById(id)
                .filter(x -> isOwner(x, req))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown order"));
        saga.retryPayment(id, o.getTraceId());
        return order(id, req);
    }

    private boolean isOwner(OrderEntity o, HttpServletRequest req) {
        if (o.getUserId() == null) return false;
        return auth.currentUser(req).map(u -> u.getId().equals(o.getUserId())).orElse(false);
    }
}
