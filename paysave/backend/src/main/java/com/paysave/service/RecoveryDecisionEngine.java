package com.paysave.service;

import com.paysave.config.RecoveryProperties;
import com.paysave.model.ActionType;
import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.RootCause;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * The bounded recovery policy, as a pure function of (event, now, config) -> next action.
 * No I/O, no Mongo, no Razorpay calls - everything here is deterministic and unit-tested
 * in RecoveryDecisionEngineTest. RecoveryOrchestrator is the only caller; it takes the
 * decision this class returns and is responsible for executing it and writing the audit
 * trail.
 *
 * Named stopping rules enforced here (mirrors README "Stopping rules"):
 *  - "risk_block_never_retried"     : RISK_BLOCK is escalated on sight, never retried
 *  - "max_auto_retries_exhausted"   : at most {@link RecoveryProperties#getMaxAutoRetries()} AUTO_RETRY attempts
 *  - "max_link_resends_per_24h"     : at most {@link RecoveryProperties#getMaxLinkResendsPer24h()} link resend(s) per rolling 24h
 *  - "hard_stop_48h"                : escalate unconditionally once {@link RecoveryProperties#getHardStopHours()} has elapsed
 */
@Component
public class RecoveryDecisionEngine {

    public Optional<RecoveryDecision> decide(FailureEvent event, Instant now, RecoveryProperties props) {
        // Terminal states: nothing more to do, ever.
        if (event.getStatus() == FailureEventStatus.RECOVERED
                || event.getStatus() == FailureEventStatus.ESCALATED
                || event.getStatus() == FailureEventStatus.UNRECOVERABLE) {
            return Optional.empty();
        }

        RootCause rootCause = event.getRootCause();

        // Rule: risk_block is defense-only - never retried, escalated immediately and unconditionally.
        if (rootCause == RootCause.RISK_BLOCK) {
            return Optional.of(new RecoveryDecision(ActionType.ESCALATE_HUMAN, 1,
                    "Root cause is RISK_BLOCK - defense stays defense, this is never auto-retried.",
                    "risk_block_never_retried"));
        }

        // Rule: an unclassified failure is escalated rather than guessed at.
        if (rootCause == RootCause.UNKNOWN) {
            return Optional.of(new RecoveryDecision(ActionType.ESCALATE_HUMAN, 1,
                    "Root cause classifier returned UNKNOWN with low confidence - escalating instead of guessing.",
                    "unclassified_escalation"));
        }

        // Rule: hard stop - 48h with no recovery is escalated unconditionally, whatever bucket it's in.
        if (event.getEscalationDeadline() != null && !now.isBefore(event.getEscalationDeadline())) {
            return Optional.of(new RecoveryDecision(ActionType.ESCALATE_HUMAN, 1,
                    "No recovery after " + props.getHardStopHours() + "h since detection - hard stop reached.",
                    "hard_stop_48h"));
        }

        return switch (rootCause) {
            case GATEWAY_TIMEOUT -> decideGatewayTimeout(event, now, props);
            case INSUFFICIENT_FUNDS, BANK_DECLINED -> decideNudgeThenLink(event, now, props);
            case BAD_REQUEST -> decideLinkOnly(event, now, props);
            default -> Optional.empty();
        };
    }

    private Optional<RecoveryDecision> decideGatewayTimeout(FailureEvent event, Instant now, RecoveryProperties props) {
        if (event.getRetryCount() >= props.getMaxAutoRetries()) {
            return Optional.of(new RecoveryDecision(ActionType.ESCALATE_HUMAN, 1,
                    "Exhausted the max " + props.getMaxAutoRetries() + " automated retries with no success.",
                    "max_auto_retries_exhausted"));
        }
        int[] backoff = props.getRetryBackoffMinutes();
        int delayMinutes = backoff[Math.min(event.getRetryCount(), backoff.length - 1)];
        Instant anchor = event.getLastActionAt() != null ? event.getLastActionAt() : event.getDetectedAt();
        Instant dueAt = anchor.plus(delayMinutes, ChronoUnit.MINUTES);
        if (now.isBefore(dueAt)) {
            return Optional.empty(); // backoff window not elapsed yet
        }
        return Optional.of(new RecoveryDecision(ActionType.AUTO_RETRY, event.getRetryCount() + 1,
                "Transient gateway/network failure - safe to auto-retry (attempt " + (event.getRetryCount() + 1)
                        + " of " + props.getMaxAutoRetries() + ", " + delayMinutes + "min backoff).", null));
    }

    /** insufficient_funds / bank_declined / authentication_failed: nudge an alternate method first, then one link resend. */
    private Optional<RecoveryDecision> decideNudgeThenLink(FailureEvent event, Instant now, RecoveryProperties props) {
        if (!event.isAltMethodNudgeSent()) {
            return Optional.of(new RecoveryDecision(ActionType.ALT_METHOD_NUDGE, 1,
                    "Card/bank declined the charge - nudging the customer toward an alternate payment method.", null));
        }
        return decideLinkResend(event, now, props,
                "Alternate-method nudge did not recover the payment - offering a manual retry link.");
    }

    /** bad_request / invalid_details: the same bad input shouldn't be retried, send a fresh link to re-enter details. */
    private Optional<RecoveryDecision> decideLinkOnly(FailureEvent event, Instant now, RecoveryProperties props) {
        return decideLinkResend(event, now, props,
                "Invalid/malformed payment details - sending a fresh payment link for the customer to re-enter them.");
    }

    private Optional<RecoveryDecision> decideLinkResend(FailureEvent event, Instant now, RecoveryProperties props, String firstSendReason) {
        if (event.getLinkResendCount() == 0) {
            return Optional.of(new RecoveryDecision(ActionType.PAYMENT_LINK_RESEND, 1, firstSendReason, null));
        }
        // Stopping rule: max maxLinkResendsPer24h resend(s) per rolling 24h - blocked until the cooldown elapses.
        boolean cooldownElapsed = event.getLastLinkResendAt() == null
                || now.isAfter(event.getLastLinkResendAt().plus(24, ChronoUnit.HOURS));
        if (!cooldownElapsed) {
            return Optional.empty();
        }
        return Optional.of(new RecoveryDecision(ActionType.PAYMENT_LINK_RESEND, event.getLinkResendCount() + 1,
                "24h cooldown elapsed since the last link - resending once more within the recovery window.", null));
    }
}
