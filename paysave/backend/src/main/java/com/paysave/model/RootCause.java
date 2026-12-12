package com.paysave.model;

/**
 * The five explainable root-cause buckets the rule-based classifier can assign to a
 * failed payment. Each bucket maps 1:1 to exactly one recovery policy in
 * {@link com.paysave.service.RecoveryOrchestrator} - see README "Root cause classification".
 */
public enum RootCause {
    /** Card/account had insufficient balance at the time of charge. Retry later or offer an alternate method. */
    INSUFFICIENT_FUNDS,
    /** Bank declined the charge, or authentication (OTP/3DS) failed. Offer an alternate method or a manual retry link. */
    BANK_DECLINED,
    /** Transient gateway timeout or network error between Razorpay and the bank. Safe to auto-retry immediately. */
    GATEWAY_TIMEOUT,
    /** Malformed request or invalid payment details supplied by the customer. Ask the customer to re-enter details via a fresh link. */
    BAD_REQUEST,
    /** Razorpay's risk engine blocked the payment. Defense-only: never retried, always escalated to a human. */
    RISK_BLOCK,
    /** Did not match any known Razorpay error code/reason. Escalated to a human rather than guessed at. */
    UNKNOWN
}
