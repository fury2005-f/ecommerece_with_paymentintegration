package com.paysave.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A revenue-at-risk event raised the moment a payment is detected as `failed`.
 * Carries the classifier's verdict (root cause + confidence + human-readable reasoning)
 * and tracks the recovery lifecycle for the stopping rules in RecoveryOrchestrator.
 */
@Document(collection = "failure_events")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FailureEvent {

    @Id
    private String id;

    private String paymentId;

    private Instant detectedAt;

    private RootCause rootCause;
    private double confidence;
    private String reasoning;

    @Builder.Default
    private FailureEventStatus status = FailureEventStatus.DETECTED;

    /** Number of AUTO_RETRY actions already attempted for this event. Hard-capped at 2. */
    @Builder.Default
    private int retryCount = 0;

    /** Number of PAYMENT_LINK_RESEND actions already sent. Hard-capped at 1 per 24h. */
    @Builder.Default
    private int linkResendCount = 0;

    /** Whether the (single, one-shot) alternate-payment-method nudge has been sent yet. */
    @Builder.Default
    private boolean altMethodNudgeSent = false;

    private Instant lastLinkResendAt;
    private Instant lastActionAt;

    /** Set once, used by the 48h hard-stop rule. */
    private Instant escalationDeadline;

    private Instant recoveredAt;
    private Long amountRecovered;

    /** Filled in only when status == ESCALATED / UNRECOVERABLE, for the honest exceptions list. */
    private String unrecoveredReason;
}
