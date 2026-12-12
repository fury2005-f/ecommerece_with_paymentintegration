package com.paysave.model;

public enum AuditPhase {
    /** Logged BEFORE a money-related action executes: what the agent is about to do and why. */
    INTENT,
    /** Logged AFTER the action executes: what actually happened. */
    OUTCOME
}
