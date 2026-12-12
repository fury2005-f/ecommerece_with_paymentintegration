package com.paysave.kafka;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Links one inbound {@code PaymentFailed} (and the paysave {@code Payment} / {@code FailureEvent}
 * it produced) to the terminal {@code PaymentRecovered} / {@code PaymentRecoveryFailed} the
 * publisher must eventually emit back onto {@code recovery-events}.
 */
@Document(collection = "recovery_link")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecoveryLink {

    @Id
    private String id;

    private String paymentId;
    private String failureEventId;     // nullable until resolved
    private String orderId;
    private String originalIdempotencyKey;
    private int attempt;

    /** The inbound traceId — reused on the terminal event so the whole order shares one trace id. */
    private String traceId;

    @Builder.Default
    private boolean terminalPublished = false;

    private Instant createdAt;
}
