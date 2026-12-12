package com.paysave.model;

public enum FailureEventStatus {
    /** Just classified, no recovery action taken yet. */
    DETECTED,
    /** An auto-retry or link/nudge has been scheduled or sent, awaiting outcome. */
    IN_PROGRESS,
    /** Money came back - the payment succeeded after a recovery action. */
    RECOVERED,
    /** Handed to the human review queue (risk block, retries exhausted, or 48h hard stop). */
    ESCALATED,
    /** Escalated case was reviewed and closed as not recoverable. */
    UNRECOVERABLE
}
