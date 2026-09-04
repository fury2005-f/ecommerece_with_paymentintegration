package com.ultimatebank.service;

import com.ultimatebank.domain.ReasonCode;
import com.ultimatebank.event.PaymentPayloads.PaymentFailed;
import com.ultimatebank.event.PaymentPayloads.PaymentRequested;
import com.ultimatebank.event.PaymentPayloads.PaymentSucceeded;

/** Outcome of processing one {@link PaymentRequested}. Convertible to the wire payload. */
public sealed interface PaymentResult permits PaymentResult.Success, PaymentResult.Failure {

    boolean replayed();

    PaymentResult withReplayed(boolean replayed);

    record Success(String orderId, String idempotencyKey, String transactionId, long amountPaise,
                   int attempt, String bankAccountId, long balanceAfterPaise, boolean replayed)
            implements PaymentResult {

        @Override
        public PaymentResult withReplayed(boolean r) {
            return new Success(orderId, idempotencyKey, transactionId, amountPaise, attempt, bankAccountId, balanceAfterPaise, r);
        }

        public PaymentSucceeded toPayload() {
            return new PaymentSucceeded(orderId, idempotencyKey, transactionId, amountPaise, attempt,
                    bankAccountId, balanceAfterPaise, replayed);
        }
    }

    record Failure(String orderId, String idempotencyKey, int attempt, ReasonCode reasonCode,
                   String reasonDetail, String bankAccountId, long amountPaise, String customerId,
                   boolean replayed)
            implements PaymentResult {

        @Override
        public PaymentResult withReplayed(boolean r) {
            return new Failure(orderId, idempotencyKey, attempt, reasonCode, reasonDetail, bankAccountId,
                    amountPaise, customerId, r);
        }

        public PaymentFailed toPayload() {
            return new PaymentFailed(orderId, idempotencyKey, attempt, reasonCode.wire(), reasonDetail,
                    bankAccountId, amountPaise, customerId, null, null, replayed);
        }
    }
}
