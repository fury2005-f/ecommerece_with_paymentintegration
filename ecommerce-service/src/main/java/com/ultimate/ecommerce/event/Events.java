package com.ultimate.ecommerce.event;

/** Kafka topic names, event-type names and lane names — must match {@code events/README.md}. */
public final class Events {
    private Events() {}

    public static final String PRODUCER = "ecommerce-service";
    public static final int VERSION = 1;

    // topics
    public static final String T_ORDER = "order-events";
    public static final String T_INVENTORY = "inventory-events";
    public static final String T_PAYMENT = "payment-events";
    public static final String T_RECOVERY = "recovery-events";

    // event types produced
    public static final String ORDER_CREATED = "OrderCreated";
    public static final String ORDER_CONFIRMED = "OrderConfirmed";
    public static final String ORDER_FULFILLED = "OrderFulfilled";
    public static final String ORDER_CANCELLED = "OrderCancelled";
    public static final String ORDER_RETURNED = "OrderReturned";
    public static final String INVENTORY_RESERVED = "InventoryReserved";
    public static final String INVENTORY_RELEASED = "InventoryReleased";
    public static final String INVENTORY_RESERVATION_FAILED = "InventoryReservationFailed";
    public static final String PAYMENT_REQUESTED = "PaymentRequested";
    /** ecommerce → bank: compensate a successful debit for a cancelled/returned order. */
    public static final String REFUND_REQUESTED = "RefundRequested";

    // event types consumed
    public static final String PAYMENT_SUCCEEDED = "PaymentSucceeded";
    public static final String PAYMENT_FAILED = "PaymentFailed";
    public static final String PAYMENT_REFUNDED = "PaymentRefunded";
    public static final String PAYMENT_RECOVERED = "PaymentRecovered";
    public static final String PAYMENT_RECOVERY_FAILED = "PaymentRecoveryFailed";

    /** Swimlane an event type belongs to for the SSE view. */
    public static String lane(String eventType) {
        if (eventType == null) return "order";
        if (eventType.startsWith("Inventory")) return "inventory";
        if (eventType.startsWith("PaymentRecover")) return "recovery";
        if (eventType.startsWith("Payment") || eventType.equals(REFUND_REQUESTED)) return "payment";
        return "order";
    }
}
