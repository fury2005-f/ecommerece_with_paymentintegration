package com.paysave.model;

public enum ActionType {
    /** Re-attempt the same charge automatically. Max 2 per payment, exponential backoff 5min -> 30min. */
    AUTO_RETRY,
    /** Generate a fresh Razorpay Payment Link and send it (simulated) to the customer. Max 1 per 24h. */
    PAYMENT_LINK_RESEND,
    /** Simulated nudge suggesting an alternate payment method (UPI/netbanking/other card). */
    ALT_METHOD_NUDGE,
    /** Hand off to the human review queue. Terminal action - no further automated attempts follow it. */
    ESCALATE_HUMAN
}
