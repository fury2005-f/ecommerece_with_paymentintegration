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

/**
 * Written in the <b>same transaction</b> as the debit + ledger row. A redelivered
 * {@code PaymentRequested} (Kafka is at-least-once) finds this row and the recorded
 * outcome is re-emitted without touching the balance again.
 */
@Entity
@Table(name = "payment_idempotency")
@Getter
@Setter
@NoArgsConstructor
public class IdempotencyRecord {

    @Id
    @Column(name = "id_key")
    private String idKey;

    @Column(name = "request_hash", nullable = false)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentTransaction.Status outcome;

    @Column(name = "response_json", nullable = false, length = 4000)
    private String responseJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public IdempotencyRecord(String idKey, String requestHash, PaymentTransaction.Status outcome, String responseJson) {
        this.idKey = idKey;
        this.requestHash = requestHash;
        this.outcome = outcome;
        this.responseJson = responseJson;
        this.createdAt = Instant.now();
    }
}
