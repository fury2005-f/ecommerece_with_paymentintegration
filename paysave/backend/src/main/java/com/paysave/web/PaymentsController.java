package com.paysave.web;

import com.paysave.config.RazorpayProperties;
import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import com.paysave.repository.AuditLogRepository;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.PaymentRepository;
import com.paysave.repository.RecoveryActionRepository;
import com.paysave.service.RazorpayService;
import com.paysave.web.dto.CreateTestOrderRequest;
import com.paysave.web.dto.CreateTestOrderResponse;
import com.paysave.web.dto.PaymentTimelineResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Powers the "live path": creates a REAL Razorpay test-mode order that a demo can open in
 * Razorpay Checkout and deliberately fail (e.g. test card 4000 0000 0000 0002 for a
 * decline), so a genuine payment.failed webhook flows through the same pipeline as the
 * seeded batch. This endpoint requires a valid merchant-admin JWT, same as the rest of
 * the dashboard API - only the webhook itself is public.
 */
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentsController {

    private final RazorpayService razorpayService;
    private final RazorpayProperties razorpayProperties;
    private final PaymentRepository paymentRepository;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryActionRepository recoveryActionRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping
    public List<Payment> list() {
        return paymentRepository.findAll();
    }

    /** The payment detail/timeline view: detection -> diagnosis -> each recovery attempt -> outcome. */
    @GetMapping("/{id}/timeline")
    public ResponseEntity<PaymentTimelineResponse> timeline(@PathVariable String id) {
        Payment payment = paymentRepository.findById(id).orElse(null);
        if (payment == null) return ResponseEntity.notFound().build();
        var failureEvent = failureEventRepository.findByPaymentId(id).orElse(null);
        var actions = failureEvent != null
                ? recoveryActionRepository.findByFailureEventIdOrderByScheduledAtAsc(failureEvent.getId())
                : List.<com.paysave.model.RecoveryAction>of();
        var audit = auditLogRepository.findByPaymentIdOrderByTimestampAsc(id);
        return ResponseEntity.ok(new PaymentTimelineResponse(payment, failureEvent, actions, audit));
    }

    @PostMapping("/test-order")
    public ResponseEntity<CreateTestOrderResponse> createTestOrder(@Valid @RequestBody CreateTestOrderRequest request) {
        String customerId = "cust_" + UUID.randomUUID().toString().substring(0, 8);
        RazorpayService.OrderResult order = razorpayService.createOrder(
                request.amount(), request.currency(), "paysave_" + customerId);

        Payment payment = Payment.builder()
                .orderId(order.orderId())
                .customerId(customerId)
                .customerName(request.customerName())
                .customerEmail(request.customerEmail())
                .customerPhone(request.customerPhone())
                .amount(request.amount())
                .currency(request.currency())
                .status(PaymentStatus.PENDING)
                .source("live-checkout")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        payment = paymentRepository.save(payment);

        return ResponseEntity.ok(new CreateTestOrderResponse(
                payment.getId(), order.orderId(), request.amount(), request.currency(),
                razorpayProperties.getKeyId(), order.live()));
    }
}
