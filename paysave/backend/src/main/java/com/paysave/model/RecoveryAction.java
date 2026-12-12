package com.paysave.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One bounded recovery attempt taken against a FailureEvent. Every row here has a
 * matching pair of audit_log entries (INTENT before executedAt is set, OUTCOME after).
 */
@Document(collection = "recovery_actions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecoveryAction {

    @Id
    private String id;

    private String failureEventId;
    private String paymentId;

    private ActionType actionType;

    /** 1-based attempt number within this action type (e.g. retry attempt 1 or 2). */
    private int attemptNumber;

    private Instant scheduledAt;
    private Instant executedAt;

    @Builder.Default
    private ActionOutcome outcome = ActionOutcome.SCHEDULED;

    /** Name of the stopping rule that blocked this action, if outcome == SKIPPED. */
    private String stoppingRuleTriggered;

    /** New Razorpay payment link URL, if actionType == PAYMENT_LINK_RESEND. */
    private String paymentLinkUrl;
    private String paymentLinkId;
    /** The order id backing the new payment link - matched against incoming webhooks to detect recovery. */
    private String razorpayOrderId;

    private String notes;
}
