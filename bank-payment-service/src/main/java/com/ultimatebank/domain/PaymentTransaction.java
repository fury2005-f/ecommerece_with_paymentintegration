package com.ultimatebank.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Append-only ledger row. One per processed {@code PaymentRequested} (success or failure). */
@Entity
@Table(name = "payment_transaction")
@Getter
@Setter
@NoArgsConstructor
public class PaymentTransaction {

    public enum Direction { DEBIT, CREDIT }

    public enum Status { SUCCESS, FAILED }

    /** How a ledger row came to be — see {@code V2__account_management.sql}. */
    public static final class Channel {
        private Channel() {}
        public static final String PAYMENT = "PAYMENT";
        public static final String OPENING = "OPENING";
        public static final String DEPOSIT = "DEPOSIT";
        public static final String REFUND  = "REFUND";
        public static final String WITHDRAWAL = "WITHDRAWAL";
    }

    @Id
    private String id;

    @Column(name = "account_id")
    private String accountId;

    /** Null for rows not tied to a checkout (OPENING / DEPOSIT). */
    @Column(name = "order_id")
    private String orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Direction direction;

    @Column(nullable = false)
    private String channel = Channel.PAYMENT;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "reason_code")
    private String reasonCode;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(nullable = false)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static PaymentTransaction create(Direction direction, Status status, String orderId,
                                            String accountId, long amountPaise, String idempotencyKey,
                                            String reasonCode, String note) {
        return create(direction, status, Channel.PAYMENT, orderId, accountId, amountPaise,
                idempotencyKey, reasonCode, note);
    }

    public static PaymentTransaction create(Direction direction, Status status, String channel,
                                            String orderId, String accountId, long amountPaise,
                                            String idempotencyKey, String reasonCode, String note) {
        PaymentTransaction t = new PaymentTransaction();
        t.id = "txn_" + UUID.randomUUID().toString().replace("-", "");
        t.direction = direction;
        t.channel = channel == null ? Channel.PAYMENT : channel;
        t.status = status;
        t.orderId = orderId;
        t.accountId = accountId;
        t.amountPaise = amountPaise;
        t.idempotencyKey = idempotencyKey;
        t.reasonCode = reasonCode;
        t.note = note == null ? "" : note;
        t.createdAt = Instant.now();
        return t;
    }
}
