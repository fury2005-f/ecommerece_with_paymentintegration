package com.paysave.service;

import com.paysave.model.RootCause;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Rule-based, fully explainable root-cause classifier - deliberately NOT a black-box ML
 * model. Every branch below is a named rule over Razorpay's own error taxonomy
 * (https://razorpay.com/docs/payments/payments/error-codes/), so the "reasoning" string
 * returned always names the exact signal that fired.
 *
 * Precedence matters and is intentional: a risk block is checked first (defense must
 * never be shadowed by a more "helpful" bucket), then the increasingly specific buckets,
 * with UNKNOWN as an honest fallback instead of a guess.
 */
@Component
public class RootCauseClassifier {

    private static final Set<String> RISK_SIGNALS = Set.of(
            "fraudulent", "risk_check_failed", "blocked", "suspected_fraud", "risk_block", "fraud_suspected"
    );

    private static final Set<String> INSUFFICIENT_FUNDS_SIGNALS = Set.of(
            "insufficient_funds", "low_balance"
    );

    private static final Set<String> BANK_DECLINED_SIGNALS = Set.of(
            "card_declined", "issuer_declined", "payment_declined", "authentication_failed", "otp_failed", "incorrect_otp"
    );

    private static final Set<String> GATEWAY_SIGNALS = Set.of(
            "gateway_error", "payment_timed_out", "network_error", "gateway_timeout", "server_error", "connection_reset"
    );

    private static final Set<String> BAD_REQUEST_SIGNALS = Set.of(
            "invalid_card_number", "invalid_expiry", "invalid_cvv", "invalid_details",
            "input_validation_failed", "invalid_request", "invalid_upi_pin"
    );

    /**
     * @param razorpayErrorCode   e.g. BAD_REQUEST_ERROR, GATEWAY_ERROR, SERVER_ERROR (may be null)
     * @param razorpayErrorReason e.g. insufficient_funds, card_declined (may be null)
     */
    public ClassificationResult classify(String razorpayErrorCode, String razorpayErrorReason, String razorpayErrorDescription) {
        String reason = normalize(razorpayErrorReason);
        String description = normalize(razorpayErrorDescription);

        // Rule 1 - risk block always wins: defense-only, never retried.
        if (RISK_SIGNALS.contains(reason) || containsAny(description, RISK_SIGNALS) || "risk_block".equals(reason)) {
            return new ClassificationResult(RootCause.RISK_BLOCK, 0.98,
                    "Razorpay risk engine flagged this payment (reason='" + razorpayErrorReason + "'). "
                            + "Rule: risk-block signals are never retried and go straight to human review.");
        }

        // Rule 2 - insufficient funds.
        if (INSUFFICIENT_FUNDS_SIGNALS.contains(reason)) {
            return new ClassificationResult(RootCause.INSUFFICIENT_FUNDS, 0.97,
                    "error.reason='" + razorpayErrorReason + "' matches the insufficient-funds signal set. "
                            + "Rule: recommend retry later or an alternate payment method.");
        }

        // Rule 3 - bank declined / authentication failed.
        if (BANK_DECLINED_SIGNALS.contains(reason)) {
            return new ClassificationResult(RootCause.BANK_DECLINED, 0.92,
                    "error.reason='" + razorpayErrorReason + "' matches the bank-declined/authentication-failed signal set. "
                            + "Rule: recommend an alternate payment method or a manual retry link.");
        }

        // Rule 4 - transient gateway/network error. Reason-driven only: error.code alone (e.g.
        // BAD_REQUEST_ERROR/GATEWAY_ERROR) is too generic in Razorpay's own taxonomy to be a
        // reliable signal by itself - almost every failure reason can show up under either code.
        if (GATEWAY_SIGNALS.contains(reason)) {
            return new ClassificationResult(RootCause.GATEWAY_TIMEOUT, 0.88,
                    "error.code='" + razorpayErrorCode + "', error.reason='" + razorpayErrorReason + "' indicate a transient "
                            + "gateway/network failure, not a customer or bank decision. Rule: safe to auto-retry immediately.");
        }

        // Rule 5 - malformed request / invalid customer-entered details.
        if (BAD_REQUEST_SIGNALS.contains(reason)) {
            return new ClassificationResult(RootCause.BAD_REQUEST, 0.9,
                    "error.code='" + razorpayErrorCode + "', error.reason='" + razorpayErrorReason + "' indicate invalid/malformed "
                            + "payment details. Rule: don't auto-retry the same bad input - send a fresh payment link instead.");
        }

        // Rule 6 - honest fallback. We do not guess; an unclassified failure is escalated.
        return new ClassificationResult(RootCause.UNKNOWN, 0.3,
                "error.code='" + razorpayErrorCode + "', error.reason='" + razorpayErrorReason + "' did not match any known "
                        + "rule. Rule: unclassified failures are escalated to human review rather than guessed at.");
    }

    private static boolean containsAny(String haystack, Set<String> needles) {
        if (haystack == null) return false;
        return needles.stream().anyMatch(haystack::contains);
    }

    private static String normalize(String s) {
        return s == null ? null : s.trim().toLowerCase(Locale.ROOT);
    }
}
