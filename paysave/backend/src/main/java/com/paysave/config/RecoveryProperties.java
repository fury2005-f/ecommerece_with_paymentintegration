package com.paysave.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * The stopping rules, in one place, with the defaults mandated by the spec. These are
 * genuinely hard limits enforced in {@link com.paysave.service.RecoveryOrchestrator} -
 * the properties exist only so a demo can be re-run with different numbers without a
 * recompile; the defaults below ARE the policy.
 */
@Component
@ConfigurationProperties(prefix = "paysave.recovery")
@Data
public class RecoveryProperties {

    /** Stopping rule 1: max automated retries per payment. */
    private int maxAutoRetries = 2;

    /** Exponential backoff schedule for retries 1..N, in minutes: 5 -> 30. */
    private int[] retryBackoffMinutes = {5, 30};

    /** Stopping rule 2: max recovery-link resends per customer per 24h. */
    private int maxLinkResendsPer24h = 1;

    /** Stopping rule 3: hard stop and escalate after this many hours with no recovery. */
    private int hardStopHours = 48;

    /**
     * Demo-determinism knob (same spirit as {@code Payment.forceSimulatedRetryFailure}):
     * when set to a value in [0,1] it replaces the weighted-random simulated AUTO_RETRY
     * outcome with a fixed success probability. Null (the default) keeps the real
     * 0.55 / 0.70 curve. docker-compose sets this to 1.0 so the e-commerce
     * "failure → recovery → re-charge → confirmed" path reproduces on every run.
     */
    private Double simulatedRetrySuccessRate = null;
}
