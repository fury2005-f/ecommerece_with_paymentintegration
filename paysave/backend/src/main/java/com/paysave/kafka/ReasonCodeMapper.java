package com.paysave.kafka;

import com.paysave.model.ActionType;

import java.util.Map;

/**
 * Maps the ecommerce/bank {@code reasonCode} vocabulary onto the Razorpay error
 * {@code reason}/{@code code} vocabulary the existing {@link com.paysave.service.RootCauseClassifier}
 * already understands, and maps paysave's terminal state back onto the
 * {@code recovery-events} enums.
 */
public final class ReasonCodeMapper {

    private ReasonCodeMapper() {}

    /** reasonCode -> [razorpayErrorReason, razorpayErrorCode] */
    private static final Map<String, String[]> REASON = Map.of(
            "insufficient_funds", new String[]{"insufficient_funds", "BAD_REQUEST_ERROR"},
            "gateway_timeout",    new String[]{"gateway_timeout",    "GATEWAY_ERROR"},
            "risk_block",         new String[]{"risk_check_failed",  "BAD_REQUEST_ERROR"},
            "limit_exceeded",     new String[]{"card_declined",      "BAD_REQUEST_ERROR"},
            "account_not_found",  new String[]{"invalid_card_number","BAD_REQUEST_ERROR"}
    );

    public static String razorpayReason(String reasonCode) {
        String[] m = REASON.get(reasonCode);
        return m != null ? m[0] : (reasonCode == null ? "payment_failed" : reasonCode);
    }

    public static String razorpayCode(String reasonCode) {
        String[] m = REASON.get(reasonCode);
        return m != null ? m[1] : "SERVER_ERROR";
    }

    public static String recoveryStrategy(ActionType actionType) {
        if (actionType == null) return "human_override";
        return switch (actionType) {
            case AUTO_RETRY -> "auto_retry";
            case PAYMENT_LINK_RESEND -> "payment_link";
            case ALT_METHOD_NUDGE -> "alt_method";
            case ESCALATE_HUMAN -> "human_override";
        };
    }

    /** FailureEvent.unrecoveredReason / RecoveryAction.stoppingRuleTriggered -> recovery-events stoppingRule enum. */
    public static String stoppingRule(String raw) {
        if (raw == null) return "unknown_escalated";
        String s = raw.toLowerCase();
        if (s.contains("risk_block_never_retried") || s.contains("risk")) return "risk_block_never_retried";
        if (s.contains("max_auto_retries_exhausted") || s.contains("retries")) return "max_auto_retries_exhausted";
        if (s.contains("hard_stop") || s.contains("48h")) return "hard_stop_48h";
        if (s.contains("human") || s.contains("reject")) return "human_rejected";
        return "unknown_escalated";
    }
}
