package com.paysave.kafka;

import com.paysave.model.FailureEvent;
import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import com.paysave.repository.PaymentRepository;
import com.paysave.service.RecoveryOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Consumes {@code PaymentFailed} off {@code payment-events} and feeds it into paysave's
 * EXISTING recovery pipeline through the exact entrypoints the Razorpay webhook uses
 * ({@code detectAndClassify} then {@code advance}). The {@code DetectionScheduler} keeps
 * advancing the FailureEvent afterwards. A {@link RecoveryLink} records the mapping so
 * {@link RecoveryTerminalPublisher} can emit the terminal event back onto the bus.
 *
 * <p>Off unless {@code paysave.kafka.enabled=true} — standalone paysave is unchanged.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "paysave.kafka.enabled", havingValue = "true")
public class PaymentFailedConsumer {

    static final String CONSUMER = "paysave-recovery";

    private final ProcessedKafkaEventRepository processedRepo;
    private final RecoveryLinkRepository linkRepo;
    private final PaymentRepository paymentRepository;
    private final RecoveryOrchestrator orchestrator;

    @KafkaListener(topics = "payment-events", groupId = CONSUMER)
    public void onPaymentEvent(ConsumerRecord<String, String> record) {
        KafkaEnvelope env;
        try {
            env = KafkaEnvelope.parse(record.value());
        } catch (Exception e) {
            log.warn("paysave-kafka: undeserializable payment-event: {}", e.toString());
            return;
        }
        if (!"PaymentFailed".equals(env.eventType())) {
            return;
        }
        if (env.eventId() != null && processedRepo.existsById(env.eventId())) {
            log.debug("paysave-kafka: duplicate PaymentFailed {} — skip", env.eventId());
            return;
        }

        Instant now = Instant.now();
        String reasonCode = env.pString("reasonCode");

        Payment payment = Payment.builder()
                .orderId(env.orderId())
                .customerId(env.pString("customerId") != null ? env.pString("customerId") : env.orderId())
                .customerEmail(env.pString("customerEmail"))
                .customerPhone(env.pString("customerPhone"))
                .amount(env.pLong("amountPaise", 0))
                .currency("INR")
                .status(PaymentStatus.FAILED)
                .razorpayErrorReason(ReasonCodeMapper.razorpayReason(reasonCode))
                .razorpayErrorCode(ReasonCodeMapper.razorpayCode(reasonCode))
                .razorpayErrorDescription("ecommerce-checkout PaymentFailed reasonCode=" + reasonCode
                        + (env.pString("reasonDetail") != null ? " (" + env.pString("reasonDetail") + ")" : ""))
                .source("ecommerce-checkout")
                .createdAt(now)
                .updatedAt(now)
                .build();
        payment = paymentRepository.save(payment);

        FailureEvent failureEvent = orchestrator.detectAndClassify(payment, now);
        orchestrator.advance(failureEvent, false); // false = no live Razorpay API

        linkRepo.save(RecoveryLink.builder()
                .paymentId(payment.getId())
                .failureEventId(failureEvent.getId())
                .orderId(env.orderId())
                .originalIdempotencyKey(env.pString("idempotencyKey"))
                .attempt(env.pInt("attempt", 1))
                .traceId(env.traceId())
                .terminalPublished(false)
                .createdAt(now)
                .build());

        processedRepo.save(new ProcessedKafkaEvent(env.eventId(), CONSUMER, now));
        log.info("paysave-kafka: ingested PaymentFailed order={} reason={} -> failureEvent={}",
                env.orderId(), reasonCode, failureEvent.getId());
    }
}
