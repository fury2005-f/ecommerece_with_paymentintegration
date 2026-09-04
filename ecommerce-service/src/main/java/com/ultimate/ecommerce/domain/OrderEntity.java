package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Order aggregate. Status vocabulary:
 * PENDING, INVENTORY_RESERVED, PAYMENT_PENDING, CONFIRMED, FULFILLED, RECOVERING,
 * CANCELLING, RETURNING, CANCELLED, RETURNED.
 */
@Entity
@Table(name = "orders")
@Getter
@Setter
public class OrderEntity {

    @Id
    private String id;

    @Column(name = "customer_id", nullable = false)
    private String customerId;

    /** Owning end-user account, or null for a guest checkout. */
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "bank_account_id")
    private String bankAccountId;

    @Column(nullable = false)
    private String status;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(nullable = false)
    private String currency = "INR";

    @Column(name = "trace_id")
    private String traceId;

    @Column(name = "current_attempt", nullable = false)
    private int currentAttempt = 0;

    @Column(name = "refunded_paise", nullable = false)
    private long refundedPaise = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
