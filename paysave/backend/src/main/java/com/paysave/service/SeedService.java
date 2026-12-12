package com.paysave.service;

import com.paysave.model.ActionType;
import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import com.paysave.repository.AuditLogRepository;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.PaymentRepository;
import com.paysave.repository.RecoveryActionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Loads a synthetic batch of >= 50 payment attempts (dev/demo only - POST /api/seed) and
 * replays each failed one through the exact same RecoveryOrchestrator/RecoveryDecisionEngine
 * that the live webhook path uses, just with a backdated "virtual clock" (spread over the
 * last ~3 days) instead of waiting on real wall-clock backoffs. This is what lets a fresh
 * demo show a fully-resolved batch - recovered, escalated, and honestly-unrecovered
 * payments - the second POST /api/seed returns, instead of waiting 48 real hours.
 *
 * Where a recovery genuinely depends on the customer acting (paying a resent link), we
 * simulate that action with a seeded random draw and then call the SAME
 * RecoveryOrchestrator#recordExternalRecovery(...) the real payment.captured webhook
 * handler calls - so "recovered" always means the exact same code path fired, seeded or live.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SeedService {

    private final PaymentRepository paymentRepository;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryActionRepository recoveryActionRepository;
    private final AuditLogRepository auditLogRepository;
    private final RecoveryOrchestrator orchestrator;

    private record ErrorScenario(String code, String reason, String description) {}

    private static final List<ErrorScenario> INSUFFICIENT_FUNDS = List.of(
            new ErrorScenario("BAD_REQUEST_ERROR", "insufficient_funds", "Your card/account has insufficient balance."));
    private static final List<ErrorScenario> BANK_DECLINED = List.of(
            new ErrorScenario("GATEWAY_ERROR", "card_declined", "Card declined by the issuing bank."),
            new ErrorScenario("BAD_REQUEST_ERROR", "authentication_failed", "3DS/OTP authentication failed."),
            new ErrorScenario("GATEWAY_ERROR", "issuer_declined", "Payment declined by the issuer."));
    private static final List<ErrorScenario> GATEWAY_TIMEOUT = List.of(
            new ErrorScenario("GATEWAY_ERROR", "gateway_timeout", "The bank/gateway did not respond in time."),
            new ErrorScenario("SERVER_ERROR", "network_error", "A network error occurred while processing the payment."));
    private static final List<ErrorScenario> BAD_REQUEST = List.of(
            new ErrorScenario("BAD_REQUEST_ERROR", "invalid_card_number", "The card number entered is invalid."),
            new ErrorScenario("BAD_REQUEST_ERROR", "input_validation_failed", "Invalid payment details supplied."));
    private static final List<ErrorScenario> RISK_BLOCK = List.of(
            new ErrorScenario("BAD_REQUEST_ERROR", "risk_check_failed", "Blocked by Razorpay's risk engine."));

    private static final String[] FIRST_NAMES = {"Aarav", "Vivaan", "Diya", "Ananya", "Ishaan", "Myra", "Kabir",
            "Saanvi", "Reyansh", "Anika", "Vihaan", "Priya", "Aditya", "Meera", "Rohan", "Kavya", "Arjun", "Neha"};
    private static final String[] LAST_NAMES = {"Sharma", "Verma", "Iyer", "Nair", "Gupta", "Reddy", "Khan",
            "Patel", "Rao", "Singh", "Das", "Mehta", "Kapoor", "Joshi"};

    /** Wipes the demo collections and reloads a fresh synthetic batch. Dev/demo only. */
    public SeedSummary seed() {
        auditLogRepository.deleteAll();
        recoveryActionRepository.deleteAll();
        failureEventRepository.deleteAll();
        paymentRepository.deleteAll();

        Instant now = Instant.now();
        List<Payment> allPayments = new ArrayList<>();

        // 1) The one deliberate, guaranteed "exhausts all retries, gets escalated" scenario.
        Payment gracefulFailure = buildPayment("cust_demo_escalation", "Rahul Bansal", "rahul.bansal@example.com",
                "+919812345000", 249900, GATEWAY_TIMEOUT.get(0), now.minus(46, ChronoUnit.HOURS));
        gracefulFailure.setForceSimulatedRetryFailure(true);
        allPayments.add(gracefulFailure);

        Random rng = new Random(20260902); // fixed seed - reproducible sample metrics for the README

        int failedCount = 0;
        int totalFailedTarget = 30;
        while (failedCount < totalFailedTarget) {
            List<ErrorScenario> bucket = pickBucket(failedCount, totalFailedTarget);
            ErrorScenario scenario = bucket.get(rng.nextInt(bucket.size()));
            Instant backdated = now.minus(rng.nextInt(72), ChronoUnit.HOURS).minus(rng.nextInt(60), ChronoUnit.MINUTES);
            allPayments.add(randomPayment(rng, scenario, backdated));
            failedCount++;
        }

        int successCount = 20;
        for (int i = 0; i < successCount; i++) {
            Instant backdated = now.minus(rng.nextInt(72), ChronoUnit.HOURS);
            Payment p = randomBasePayment(rng, backdated);
            p.setStatus(PaymentStatus.SUCCESS);
            allPayments.add(p);
        }

        int pendingCount = 6;
        for (int i = 0; i < pendingCount; i++) {
            Instant backdated = now.minus(rng.nextInt(6), ChronoUnit.HOURS);
            Payment p = randomBasePayment(rng, backdated);
            p.setStatus(PaymentStatus.PENDING);
            allPayments.add(p);
        }

        List<Payment> saved = paymentRepository.saveAll(allPayments);

        int recovered = 0;
        int escalated = 0;
        int stillInProgress = 0;
        for (Payment payment : saved) {
            if (payment.getStatus() != PaymentStatus.FAILED) continue;
            FailureEvent event = replay(payment, rng);
            switch (event.getStatus()) {
                case RECOVERED -> recovered++;
                case ESCALATED, UNRECOVERABLE -> escalated++;
                default -> stillInProgress++;
            }
        }

        log.info("Seeded {} payments ({} failed -> {} recovered, {} escalated, {} still in progress).",
                saved.size(), failedCount + 1, recovered, escalated, stillInProgress);

        return new SeedSummary(saved.size(), failedCount + 1, successCount, pendingCount, recovered, escalated, stillInProgress);
    }

    /** Drives one failed payment's FailureEvent through its full lifecycle on a virtual clock. */
    private FailureEvent replay(Payment payment, Random rng) {
        Instant t0 = payment.getCreatedAt();
        FailureEvent event = orchestrator.detectAndClassify(payment, t0);

        switch (event.getRootCause()) {
            case RISK_BLOCK, UNKNOWN -> orchestrator.advance(event, payment, t0, false);

            case GATEWAY_TIMEOUT -> {
                orchestrator.advance(event, payment, t0.plus(6, ChronoUnit.MINUTES), false);
                if (event.getStatus() == FailureEventStatus.IN_PROGRESS) {
                    orchestrator.advance(event, payment, t0.plus(37, ChronoUnit.MINUTES), false);
                }
                if (event.getStatus() == FailureEventStatus.IN_PROGRESS) {
                    orchestrator.advance(event, payment, t0.plus(38, ChronoUnit.MINUTES), false); // exhausted -> escalate
                }
            }

            case INSUFFICIENT_FUNDS, BANK_DECLINED -> {
                orchestrator.advance(event, payment, t0, false); // alt-method nudge
                replayLinkLadder(event, payment, t0.plus(1, ChronoUnit.HOURS), rng);
            }

            case BAD_REQUEST -> replayLinkLadder(event, payment, t0, rng);

            default -> { /* no-op */ }
        }
        return event;
    }

    /** First link resend, then (if still unresolved) a second after the 24h cooldown, then the 48h hard stop. */
    private void replayLinkLadder(FailureEvent event, Payment payment, Instant firstLinkAt, Random rng) {
        orchestrator.advance(event, payment, firstLinkAt, false);
        if (event.getStatus() != FailureEventStatus.IN_PROGRESS) return;

        double customerPays = rng.nextDouble();
        if (customerPays < 0.55) {
            orchestrator.recordExternalRecovery(event, "pay_seed_" + shortId(), firstLinkAt.plus(3, ChronoUnit.HOURS));
            return;
        }

        Instant secondLinkAt = firstLinkAt.plus(25, ChronoUnit.HOURS);
        orchestrator.advance(event, payment, secondLinkAt, false);
        if (event.getStatus() != FailureEventStatus.IN_PROGRESS) return;

        double customerPaysSecond = rng.nextDouble();
        if (customerPaysSecond < 0.45) {
            orchestrator.recordExternalRecovery(event, "pay_seed_" + shortId(), secondLinkAt.plus(3, ChronoUnit.HOURS));
            return;
        }

        // Never paid - the 48h hard stop fires here (honest exception).
        orchestrator.advance(event, payment, event.getDetectedAt().plus(49, ChronoUnit.HOURS), false);
    }

    private List<ErrorScenario> pickBucket(int index, int total) {
        // Fixed rough distribution across the five explainable buckets.
        double p = (double) index / total;
        if (p < 0.20) return INSUFFICIENT_FUNDS;
        if (p < 0.45) return BANK_DECLINED;
        if (p < 0.68) return GATEWAY_TIMEOUT;
        if (p < 0.90) return BAD_REQUEST;
        return RISK_BLOCK;
    }

    private Payment randomPayment(Random rng, ErrorScenario scenario, Instant createdAt) {
        Payment p = randomBasePayment(rng, createdAt);
        p.setStatus(PaymentStatus.FAILED);
        p.setRazorpayErrorCode(scenario.code());
        p.setRazorpayErrorReason(scenario.reason());
        p.setRazorpayErrorDescription(scenario.description());
        return p;
    }

    private Payment randomBasePayment(Random rng, Instant createdAt) {
        String first = FIRST_NAMES[rng.nextInt(FIRST_NAMES.length)];
        String last = LAST_NAMES[rng.nextInt(LAST_NAMES.length)];
        String name = first + " " + last;
        String custId = "cust_" + shortIdFrom(rng);
        String email = (first + "." + last + custId.substring(5, 9) + "@example.com").toLowerCase();
        String phone = "+9198" + String.format("%08d", rng.nextInt(100_000_000));
        long amount = (5 + rng.nextInt(495)) * 100L; // INR 5.00 - 500.00 in paise
        return buildPayment(custId, name, email, phone, amount, null, createdAt);
    }

    private Payment buildPayment(String customerId, String name, String email, String phone, long amount,
                                  ErrorScenario scenario, Instant createdAt) {
        Payment.PaymentBuilder builder = Payment.builder()
                .orderId("order_seed_" + shortId())
                .customerId(customerId)
                .customerName(name)
                .customerEmail(email)
                .customerPhone(phone)
                .amount(amount)
                .currency("INR")
                .status(PaymentStatus.FAILED)
                .source("seed")
                .createdAt(createdAt)
                .updatedAt(createdAt);
        if (scenario != null) {
            builder.razorpayErrorCode(scenario.code())
                    .razorpayErrorReason(scenario.reason())
                    .razorpayErrorDescription(scenario.description());
        }
        return builder.build();
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String shortIdFrom(Random rng) {
        return String.format("%08x", rng.nextInt());
    }

    public record SeedSummary(int totalPayments, int failedPayments, int successPayments, int pendingPayments,
                               int recovered, int escalated, int stillInProgress) {}
}
