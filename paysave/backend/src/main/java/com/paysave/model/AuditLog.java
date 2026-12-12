package com.paysave.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Append-only audit trail. Every decision point in the system writes an INTENT row
 * before doing anything, and an OUTCOME row after - this is what proves each money
 * action was explainable, bounded and gated, not a black box.
 */
@Document(collection = "audit_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {

    @Id
    private String id;

    /** PAYMENT | FAILURE_EVENT | RECOVERY_ACTION */
    private String entityType;
    private String entityId;

    /** The payment this row ultimately traces back to, regardless of entityType - powers the per-payment timeline. */
    private String paymentId;

    /** Correlates an INTENT row to its later OUTCOME row (usually the RecoveryAction id). */
    private String correlationId;

    private AuditPhase phase;

    private Actor actor;

    /** What the agent/human is about to do (INTENT) or did (OUTCOME), in plain English. */
    private String intent;

    /** Why - references the rule/policy that justifies it (classifier reasoning or stopping rule name). */
    private String decisionReasoning;

    private Instant timestamp;

    /** Null at INTENT time; filled in at OUTCOME time, e.g. "SUCCESS - payment recovered, INR 499.00". */
    private String result;
}
