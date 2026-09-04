package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Persisted saga state machine (one row per order). States:
 * PENDING, INVENTORY_RESERVED, PAYMENT_PENDING, CONFIRMED, FULFILLED, RECOVERING, CANCELLED.
 */
@Entity
@Table(name = "order_saga")
@Getter
@Setter
public class OrderSaga {

    public static final String PENDING = "PENDING";
    public static final String INVENTORY_RESERVED = "INVENTORY_RESERVED";
    public static final String PAYMENT_PENDING = "PAYMENT_PENDING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String FULFILLED = "FULFILLED";
    public static final String RECOVERING = "RECOVERING";
    /** User asked to cancel/return a paid order; waiting on the bank's PaymentRefunded. */
    public static final String CANCELLING = "CANCELLING";
    public static final String RETURNING = "RETURNING";
    public static final String CANCELLED = "CANCELLED";
    public static final String RETURNED = "RETURNED";

    @Id
    @Column(name = "order_id")
    private String orderId;

    @Column(nullable = false)
    private String state;

    @Column(name = "last_event")
    private String lastEvent;

    @Column(name = "payment_attempt", nullable = false)
    private int paymentAttempt = 0;

    @Column(name = "recovering_since")
    private Instant recoveringSince;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String context = "{}";
}
