package com.paysave.service;

import com.paysave.config.RecoveryProperties;
import com.paysave.model.ActionType;
import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.RootCause;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class RecoveryDecisionEngineTest {

    private final RecoveryDecisionEngine engine = new RecoveryDecisionEngine();
    private RecoveryProperties props;
    private Instant now;

    @BeforeEach
    void setUp() {
        props = new RecoveryProperties();
        props.setMaxAutoRetries(2);
        props.setRetryBackoffMinutes(new int[]{5, 30});
        props.setMaxLinkResendsPer24h(1);
        props.setHardStopHours(48);
        now = Instant.parse("2026-01-01T00:00:00Z");
    }

    private FailureEvent baseEvent(RootCause rootCause) {
        return FailureEvent.builder()
                .id("fe1")
                .paymentId("pay1")
                .rootCause(rootCause)
                .detectedAt(now)
                .escalationDeadline(now.plus(48, ChronoUnit.HOURS))
                .status(FailureEventStatus.DETECTED)
                .build();
    }

    @Test
    void riskBlockIsEscalatedImmediatelyAndNeverRetried() {
        FailureEvent event = baseEvent(RootCause.RISK_BLOCK);
        Optional<RecoveryDecision> decision = engine.decide(event, now, props);
        assertThat(decision).isPresent();
        assertThat(decision.get().actionType()).isEqualTo(ActionType.ESCALATE_HUMAN);
        assertThat(decision.get().stoppingRuleTriggered()).isEqualTo("risk_block_never_retried");
    }

    @Test
    void terminalEventsProduceNoFurtherDecisions() {
        FailureEvent event = baseEvent(RootCause.GATEWAY_TIMEOUT);
        event.setStatus(FailureEventStatus.RECOVERED);
        assertThat(engine.decide(event, now, props)).isEmpty();
        event.setStatus(FailureEventStatus.ESCALATED);
        assertThat(engine.decide(event, now, props)).isEmpty();
    }

    @Test
    void gatewayTimeoutRetriesImmediatelyThenBacksOffThenEscalatesAfterMax() {
        FailureEvent event = baseEvent(RootCause.GATEWAY_TIMEOUT);

        // attempt 1 due at detectedAt (retryCount 0 -> backoff[0]=5min from anchor=detectedAt)
        Optional<RecoveryDecision> before5min = engine.decide(event, now.plus(1, ChronoUnit.MINUTES), props);
        assertThat(before5min).isEmpty(); // not due yet

        Optional<RecoveryDecision> attempt1 = engine.decide(event, now.plus(6, ChronoUnit.MINUTES), props);
        assertThat(attempt1).isPresent();
        assertThat(attempt1.get().actionType()).isEqualTo(ActionType.AUTO_RETRY);
        assertThat(attempt1.get().attemptNumber()).isEqualTo(1);

        // simulate attempt 1 having executed and failed
        event.setRetryCount(1);
        event.setLastActionAt(now.plus(6, ChronoUnit.MINUTES));

        Optional<RecoveryDecision> tooSoonForAttempt2 = engine.decide(event, now.plus(10, ChronoUnit.MINUTES), props);
        assertThat(tooSoonForAttempt2).isEmpty();

        Optional<RecoveryDecision> attempt2 = engine.decide(event, now.plus(40, ChronoUnit.MINUTES), props);
        assertThat(attempt2).isPresent();
        assertThat(attempt2.get().attemptNumber()).isEqualTo(2);

        // exhausted after 2 retries -> escalate, stopping rule named
        event.setRetryCount(2);
        Optional<RecoveryDecision> exhausted = engine.decide(event, now.plus(41, ChronoUnit.MINUTES), props);
        assertThat(exhausted).isPresent();
        assertThat(exhausted.get().actionType()).isEqualTo(ActionType.ESCALATE_HUMAN);
        assertThat(exhausted.get().stoppingRuleTriggered()).isEqualTo("max_auto_retries_exhausted");
    }

    @Test
    void insufficientFundsNudgesFirstThenOffersOneLinkResend() {
        FailureEvent event = baseEvent(RootCause.INSUFFICIENT_FUNDS);

        Optional<RecoveryDecision> first = engine.decide(event, now, props);
        assertThat(first).isPresent();
        assertThat(first.get().actionType()).isEqualTo(ActionType.ALT_METHOD_NUDGE);

        event.setAltMethodNudgeSent(true);
        Optional<RecoveryDecision> second = engine.decide(event, now.plus(1, ChronoUnit.HOURS), props);
        assertThat(second).isPresent();
        assertThat(second.get().actionType()).isEqualTo(ActionType.PAYMENT_LINK_RESEND);
        assertThat(second.get().attemptNumber()).isEqualTo(1);
    }

    @Test
    void linkResendIsCappedAtOnePerRolling24Hours() {
        FailureEvent event = baseEvent(RootCause.BAD_REQUEST);

        Optional<RecoveryDecision> firstLink = engine.decide(event, now, props);
        assertThat(firstLink.get().actionType()).isEqualTo(ActionType.PAYMENT_LINK_RESEND);

        event.setLinkResendCount(1);
        event.setLastLinkResendAt(now);

        // within 24h - blocked by the resend cooldown, no decision at all (not even escalation, deadline is 48h away)
        Optional<RecoveryDecision> withinCooldown = engine.decide(event, now.plus(10, ChronoUnit.HOURS), props);
        assertThat(withinCooldown).isEmpty();

        // after 24h (but before the 48h hard stop) - one more resend is allowed
        Optional<RecoveryDecision> afterCooldown = engine.decide(event, now.plus(25, ChronoUnit.HOURS), props);
        assertThat(afterCooldown).isPresent();
        assertThat(afterCooldown.get().actionType()).isEqualTo(ActionType.PAYMENT_LINK_RESEND);
        assertThat(afterCooldown.get().attemptNumber()).isEqualTo(2);
    }

    @Test
    void hardStopEscalatesUnconditionallyAfter48Hours() {
        FailureEvent event = baseEvent(RootCause.INSUFFICIENT_FUNDS);
        event.setAltMethodNudgeSent(true);
        event.setLinkResendCount(1);
        event.setLastLinkResendAt(now.plus(1, ChronoUnit.HOURS));

        Optional<RecoveryDecision> afterDeadline = engine.decide(event, now.plus(49, ChronoUnit.HOURS), props);
        assertThat(afterDeadline).isPresent();
        assertThat(afterDeadline.get().actionType()).isEqualTo(ActionType.ESCALATE_HUMAN);
        assertThat(afterDeadline.get().stoppingRuleTriggered()).isEqualTo("hard_stop_48h");
    }

    @Test
    void unknownRootCauseIsEscalatedRatherThanGuessed() {
        FailureEvent event = baseEvent(RootCause.UNKNOWN);
        Optional<RecoveryDecision> decision = engine.decide(event, now, props);
        assertThat(decision).isPresent();
        assertThat(decision.get().actionType()).isEqualTo(ActionType.ESCALATE_HUMAN);
        assertThat(decision.get().stoppingRuleTriggered()).isEqualTo("unclassified_escalation");
    }
}
