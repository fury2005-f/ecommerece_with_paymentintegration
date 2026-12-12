package com.ultimatebank.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Payload records for the {@code payment-events} topic — see {@code events/payment-events.schema.json}.
 * All monetary amounts are integer paise ({@code long}).
 */
public final class PaymentPayloads {
    private PaymentPayloads() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PaymentRequested(
            String orderId,
            String customerId,
            String bankAccountId,
            long amountPaise,
            String currency,
            String idempotencyKey,
            int attempt,
            /** demo-only deterministic failure injection: insufficient_funds | gateway_timeout | risk_block | limit_exceeded */
            String forceFailure,
            /** the shopper pressed "try again": never auto-settled */
            boolean customerRetry
    ) {}

    public record PaymentSucceeded(
            String orderId,
            String idempotencyKey,
            String transactionId,
            long amountPaise,
            int attempt,
            String bankAccountId,
            long balanceAfterPaise,
            boolean replayed
    ) {}

    public record PaymentFailed(
            String orderId,
            String idempotencyKey,
            int attempt,
            String reasonCode,
            String reasonDetail,
            String bankAccountId,
            long amountPaise,
            String customerId,
            String customerEmail,
            String customerPhone,
            boolean replayed
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RefundRequested(
            String orderId,
            String bankAccountId,
            long amountPaise,
            String refundKey,
            /** "cancelled" | "returned" — informational */
            String reason
    ) {}

    public record PaymentRefunded(
            String orderId,
            String refundKey,
            /** true if a real DEBIT was found and credited back; false if there was nothing to refund. */
            boolean refunded,
            String refundTransactionId,
            /** paise actually credited back — the real debit amount, never a synthetic settlement credit. */
            long amountPaise,
            String bankAccountId
    ) {}
}
