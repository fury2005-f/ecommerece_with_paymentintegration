package com.ultimatebank.event;

/** Kafka topic + event-type names. Must match {@code events/README.md}. */
public final class Topics {
    private Topics() {}

    public static final String PAYMENT_EVENTS = "payment-events";

    public static final String PRODUCER_NAME = "bank-payment-service";

    // event types this service reads / writes
    public static final String PAYMENT_REQUESTED = "PaymentRequested";
    public static final String PAYMENT_SUCCEEDED = "PaymentSucceeded";
    public static final String PAYMENT_FAILED = "PaymentFailed";
    /** ecommerce → bank: compensate a successful debit for a cancelled/returned order. */
    public static final String REFUND_REQUESTED = "RefundRequested";
    public static final String PAYMENT_REFUNDED = "PaymentRefunded";
}
