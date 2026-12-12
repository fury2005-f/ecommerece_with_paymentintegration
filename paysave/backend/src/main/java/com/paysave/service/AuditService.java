package com.paysave.service;

import com.paysave.model.Actor;
import com.paysave.model.AuditLog;
import com.paysave.model.AuditPhase;
import com.paysave.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Every money-related decision point in PaySave calls this - once BEFORE it acts
 * (logIntent) and once AFTER (logOutcome) - so the audit_log collection is a complete,
 * append-only, before/after record of everything the agent did and why.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditLog logIntent(String entityType, String entityId, String paymentId, String correlationId,
                               Actor actor, String intent, String reasoning, Instant timestamp) {
        AuditLog log = AuditLog.builder()
                .entityType(entityType)
                .entityId(entityId)
                .paymentId(paymentId)
                .correlationId(correlationId)
                .phase(AuditPhase.INTENT)
                .actor(actor)
                .intent(intent)
                .decisionReasoning(reasoning)
                .timestamp(timestamp != null ? timestamp : Instant.now())
                .build();
        return auditLogRepository.save(log);
    }

    public AuditLog logOutcome(String entityType, String entityId, String paymentId, String correlationId,
                                Actor actor, String intent, String reasoning, String result, Instant timestamp) {
        AuditLog log = AuditLog.builder()
                .entityType(entityType)
                .entityId(entityId)
                .paymentId(paymentId)
                .correlationId(correlationId)
                .phase(AuditPhase.OUTCOME)
                .actor(actor)
                .intent(intent)
                .decisionReasoning(reasoning)
                .timestamp(timestamp != null ? timestamp : Instant.now())
                .result(result)
                .build();
        return auditLogRepository.save(log);
    }
}
