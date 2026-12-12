package com.paysave.web;

import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.PaymentRepository;
import com.paysave.repository.RecoveryActionRepository;
import com.paysave.service.RazorpayService;
import com.paysave.service.RecoveryOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * The "live path" entry point: real Razorpay test-mode webhook events land here and flow
 * through the exact same detection -> classification -> recovery pipeline as the seeded
 * batch. Must stay reachable without a JWT (Razorpay calls this, not the merchant admin) -
 * see SecurityConfig.
 *
 * Configure this URL as the webhook endpoint in the Razorpay Dashboard (Test Mode ->
 * Webhooks), subscribed to at least payment.failed and payment.captured.
 */
@RestController
@RequestMapping("/api/webhooks")
@Slf4j
@RequiredArgsConstructor
public class WebhookController {

    private final RazorpayService razorpayService;
    private final PaymentRepository paymentRepository;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryActionRepository recoveryActionRepository;
    private final RecoveryOrchestrator orchestrator;

    @PostMapping("/razorpay")
    public ResponseEntity<Map<String, String>> handle(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {

        if (!razorpayService.verifyWebhookSignature(rawBody, signature)) {
            log.warn("Rejected Razorpay webhook: signature verification failed.");
            return ResponseEntity.status(400).body(Map.of("status", "invalid signature"));
        }

        JSONObject event;
        try {
            event = new JSONObject(rawBody);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("status", "invalid json"));
        }

        String eventType = event.optString("event", "");
        log.info("Received Razorpay webhook: {}", eventType);

        switch (eventType) {
            case "payment.failed" -> handlePaymentFailed(event);
            case "payment.captured", "order.paid" -> handlePaymentCaptured(event);
            default -> log.info("No handler for webhook event '{}' - ignored.", eventType);
        }

        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    private void handlePaymentFailed(JSONObject event) {
        JSONObject entity = extractPaymentEntity(event);
        if (entity == null) return;

        String razorpayPaymentId = entity.optString("id", null);
        Instant now = Instant.now();

        Payment payment = (razorpayPaymentId != null
                ? paymentRepository.findByRazorpayPaymentId(razorpayPaymentId)
                : Optional.<Payment>empty())
                .orElseGet(Payment::new);

        payment.setRazorpayPaymentId(razorpayPaymentId);
        payment.setOrderId(entity.optString("order_id", payment.getOrderId()));
        payment.setAmount(entity.optLong("amount", payment.getAmount()));
        payment.setCurrency(entity.optString("currency", "INR"));
        payment.setStatus(PaymentStatus.FAILED);
        payment.setRazorpayErrorCode(entity.optString("error_code", null));
        payment.setRazorpayErrorReason(entity.optString("error_reason", null));
        payment.setRazorpayErrorDescription(entity.optString("error_description", null));
        payment.setCustomerEmail(entity.optString("email", payment.getCustomerEmail()));
        payment.setCustomerPhone(entity.optString("contact", payment.getCustomerPhone()));
        if (payment.getCustomerId() == null) {
            payment.setCustomerId(razorpayPaymentId != null ? razorpayPaymentId : "webhook-customer");
        }
        payment.setSource("webhook");
        if (payment.getCreatedAt() == null) payment.setCreatedAt(now);
        payment.setUpdatedAt(now);

        boolean alreadyClassified = payment.getId() != null
                && failureEventRepository.findByPaymentId(payment.getId()).isPresent();
        payment = paymentRepository.save(payment);

        if (!alreadyClassified) {
            var failureEvent = orchestrator.detectAndClassify(payment, now);
            orchestrator.advance(failureEvent, true);
        }
    }

    private void handlePaymentCaptured(JSONObject event) {
        JSONObject entity = extractPaymentEntity(event);
        if (entity == null) return;

        String orderId = entity.optString("order_id", null);
        String razorpayPaymentId = entity.optString("id", null);
        if (orderId == null) return;
        Instant now = Instant.now();

        // Case 1: this order id belongs to a payment link WE generated to recover an earlier failure.
        Optional<com.paysave.model.RecoveryAction> recoveryAction = recoveryActionRepository.findByRazorpayOrderId(orderId);
        if (recoveryAction.isPresent()) {
            failureEventRepository.findById(recoveryAction.get().getFailureEventId())
                    .ifPresent(failureEvent -> orchestrator.recordExternalRecovery(failureEvent, razorpayPaymentId, now));
            return;
        }

        // Case 2: a plain first-attempt success on an order we already know about - just reconcile status.
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setRazorpayPaymentId(razorpayPaymentId);
            payment.setUpdatedAt(now);
            paymentRepository.save(payment);
        });
    }

    private JSONObject extractPaymentEntity(JSONObject event) {
        try {
            return event.getJSONObject("payload").getJSONObject("payment").getJSONObject("entity");
        } catch (Exception e) {
            log.warn("Webhook payload missing payload.payment.entity: {}", e.getMessage());
            return null;
        }
    }
}
