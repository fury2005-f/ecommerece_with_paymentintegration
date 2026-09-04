package com.ultimatebank.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.event.EventEnvelope;
import com.ultimatebank.event.PaymentPayloads.PaymentRefunded;
import com.ultimatebank.event.PaymentPayloads.PaymentRequested;
import com.ultimatebank.event.PaymentPayloads.RefundRequested;
import com.ultimatebank.event.Topics;
import com.ultimatebank.service.EventPublisher;
import com.ultimatebank.service.PaymentProcessingService;
import com.ultimatebank.service.PaymentResult;
import com.ultimatebank.service.RefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Consumes {@code payment-events}. Acts on:
 * <ul>
 *   <li>{@code PaymentRequested} → debit → {@code PaymentSucceeded}/{@code PaymentFailed}</li>
 *   <li>{@code RefundRequested} → compensating credit for the order's real debit →
 *       {@code PaymentRefunded}</li>
 * </ul>
 * Everything this service itself produced is ignored (filtered by {@code eventType}).
 * Both paths are idempotent downstream (idempotency key / refund key in the same tx as the
 * ledger write), so at-least-once redelivery never double-moves money.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentRequestedListener {

    private final ObjectMapper objectMapper;
    private final PaymentProcessingService processing;
    private final RefundService refunds;
    private final EventPublisher publisher;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "bank-payment-service")
    public void onMessage(String raw) throws Exception {
        EventEnvelope env = objectMapper.readValue(raw, EventEnvelope.class);

        if (Topics.PAYMENT_REQUESTED.equals(env.eventType())) {
            onPaymentRequested(env);
        } else if (Topics.REFUND_REQUESTED.equals(env.eventType())) {
            onRefundRequested(env);
        }
        // else: our own PaymentSucceeded/PaymentFailed/PaymentRefunded, or anything else
    }

    private void onPaymentRequested(EventEnvelope env) {
        PaymentRequested req = objectMapper.convertValue(env.payload(), PaymentRequested.class);
        log.info("<- PaymentRequested order={} account={} amount={}p attempt={} key={}",
                req.orderId(), req.bankAccountId(), req.amountPaise(), req.attempt(), req.idempotencyKey());

        PaymentResult result = processing.process(req);
        if (result instanceof PaymentResult.Success s) {
            publisher.publish(Topics.PAYMENT_EVENTS, Topics.PAYMENT_SUCCEEDED, env.traceId(), env.orderId(), s.toPayload());
        } else if (result instanceof PaymentResult.Failure f) {
            publisher.publish(Topics.PAYMENT_EVENTS, Topics.PAYMENT_FAILED, env.traceId(), env.orderId(), f.toPayload());
        }
    }

    private void onRefundRequested(EventEnvelope env) {
        RefundRequested req = objectMapper.convertValue(env.payload(), RefundRequested.class);
        String refundKey = req.refundKey() != null ? req.refundKey() : req.orderId() + ":refund";
        log.info("<- RefundRequested order={} account={} reason={} key={}",
                req.orderId(), req.bankAccountId(), req.reason(), refundKey);

        Optional<PaymentTransaction> credit = refunds.refundByOrder(req.orderId(), refundKey);
        PaymentRefunded out = credit
                .map(c -> new PaymentRefunded(req.orderId(), refundKey, true, c.getId(),
                        c.getAmountPaise(), c.getAccountId()))
                .orElseGet(() -> new PaymentRefunded(req.orderId(), refundKey, false, null, 0L, req.bankAccountId()));
        publisher.publish(Topics.PAYMENT_EVENTS, Topics.PAYMENT_REFUNDED, env.traceId(), env.orderId(), out);
    }
}
