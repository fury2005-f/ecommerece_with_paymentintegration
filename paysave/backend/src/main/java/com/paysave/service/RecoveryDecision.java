package com.paysave.service;

import com.paysave.model.ActionType;

/**
 * The next single, bounded step the orchestrator should take for a FailureEvent -
 * or nothing, if RecoveryDecisionEngine.decide(...) returns Optional.empty() because
 * nothing is due yet or the event is already terminal.
 *
 * @param stoppingRuleTriggered non-null only when this decision IS an escalation caused
 *                              by a named stopping rule (see README "Stopping rules")
 */
public record RecoveryDecision(ActionType actionType, int attemptNumber, String reasoning, String stoppingRuleTriggered) {
}
