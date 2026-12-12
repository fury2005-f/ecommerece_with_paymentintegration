package com.paysave.service;

import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * The "live path": periodically (1) picks up any `failed` payment that hasn't been
 * classified yet - whether it arrived via the webhook or the seed batch - and
 * (2) advances every still-open FailureEvent by at most one bounded recovery step.
 * This is what makes the pipeline work even for payments that come in through the real
 * Razorpay test-mode webhook, not just the seeded batch.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class DetectionScheduler {

    private final PaymentRepository paymentRepository;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryOrchestrator orchestrator;

    @Scheduled(fixedDelayString = "${paysave.detection.fixed-delay-ms:15000}")
    public void tick() {
        detectNewFailures();
        advanceInFlightEvents();
    }

    private void detectNewFailures() {
        List<Payment> failedPayments = paymentRepository.findByStatus(PaymentStatus.FAILED);
        for (Payment payment : failedPayments) {
            if (failureEventRepository.findByPaymentId(payment.getId()).isPresent()) {
                continue; // already detected/classified
            }
            log.info("Detected new revenue-at-risk payment {}", payment.getId());
            FailureEvent event = orchestrator.detectAndClassify(payment, Instant.now());
            orchestrator.advance(event, true);
        }
    }

    private void advanceInFlightEvents() {
        List<FailureEvent> open = new java.util.ArrayList<>();
        open.addAll(failureEventRepository.findByStatus(FailureEventStatus.DETECTED));
        open.addAll(failureEventRepository.findByStatus(FailureEventStatus.IN_PROGRESS));
        for (FailureEvent event : open) {
            orchestrator.advance(event, true);
        }
    }
}
