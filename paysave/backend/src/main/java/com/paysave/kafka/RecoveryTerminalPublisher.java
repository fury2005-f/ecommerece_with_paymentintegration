package com.paysave.kafka;

import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.RecoveryAction;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.RecoveryActionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Polls {@link RecoveryLink}s whose FailureEvent has reached a terminal state and emits the
 * matching {@code PaymentRecovered} / {@code PaymentRecoveryFailed} onto {@code recovery-events},
 * reusing the inbound {@code traceId} so the whole order keeps one trace id.
 *
 * <p>Off unless {@code paysave.kafka.enabled=true}.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "paysave.kafka.enabled", havingValue = "true")
public class RecoveryTerminalPublisher {

    private static final String TOPIC = "recovery-events";

    private final RecoveryLinkRepository linkRepo;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryActionRepository recoveryActionRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelayString = "${paysave.kafka.publish-poll-ms:10000}")
    public void publishTerminals() {
        for (RecoveryLink link : linkRepo.findByTerminalPublishedFalse()) {
            try {
                publishOne(link);
            } catch (Exception e) {
                log.warn("paysave-kafka: publish failed for link {} (order {}): {}",
                        link.getId(), link.getOrderId(), e.toString());
            }
        }
    }

    private void publishOne(RecoveryLink link) throws Exception { // NOSONAR - checked exception from kafka future
        String feId = link.getFailureEventId();
        if (feId == null) {
            feId = failureEventRepository.findByPaymentId(link.getPaymentId())
                    .map(FailureEvent::getId).orElse(null);
            if (feId == null) return; // not classified yet
            link.setFailureEventId(feId);
        }
        FailureEvent fe = failureEventRepository.findById(feId).orElse(null);
        if (fe == null) return;

        FailureEventStatus st = fe.getStatus();
        if (st == FailureEventStatus.RECOVERED) {
            emit("PaymentRecovered", link, recoveredPayload(link, fe));
        } else if (st == FailureEventStatus.ESCALATED || st == FailureEventStatus.UNRECOVERABLE) {
            emit("PaymentRecoveryFailed", link, failedPayload(link, fe));
        } else {
            return; // still in flight
        }

        link.setTerminalPublished(true);
        linkRepo.save(link);
        log.info("paysave-kafka: published terminal for order {} (feStatus={})", link.getOrderId(), st);
    }

    private Map<String, Object> recoveredPayload(RecoveryLink link, FailureEvent fe) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("orderId", link.getOrderId());
        p.put("originalIdempotencyKey", link.getOriginalIdempotencyKey());
        p.put("recoveryStrategy", ReasonCodeMapper.recoveryStrategy(latestActionType(fe.getId())));
        p.put("paysaveFailureEventId", fe.getId());
        p.put("recoveredAt", (fe.getRecoveredAt() != null ? fe.getRecoveredAt() : Instant.now()).toString());
        return p;
    }

    private Map<String, Object> failedPayload(RecoveryLink link, FailureEvent fe) {
        String raw = fe.getUnrecoveredReason();
        if (raw == null) {
            raw = lastStoppingRule(fe.getId());
        }
        if (fe.getStatus() == FailureEventStatus.UNRECOVERABLE && (raw == null || raw.isBlank())) {
            raw = "human_rejected";
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("orderId", link.getOrderId());
        p.put("originalIdempotencyKey", link.getOriginalIdempotencyKey());
        p.put("paysaveFailureEventId", fe.getId());
        p.put("stoppingRule", ReasonCodeMapper.stoppingRule(raw));
        p.put("failedAt", Instant.now().toString());
        return p;
    }

    private com.paysave.model.ActionType latestActionType(String failureEventId) {
        List<RecoveryAction> actions = recoveryActionRepository.findByFailureEventIdOrderByScheduledAtAsc(failureEventId);
        return actions.isEmpty() ? null : actions.get(actions.size() - 1).getActionType();
    }

    private String lastStoppingRule(String failureEventId) {
        List<RecoveryAction> actions = recoveryActionRepository.findByFailureEventIdOrderByScheduledAtAsc(failureEventId);
        for (int i = actions.size() - 1; i >= 0; i--) {
            if (actions.get(i).getStoppingRuleTriggered() != null) {
                return actions.get(i).getStoppingRuleTriggered();
            }
        }
        return null;
    }

    private void emit(String eventType, RecoveryLink link, Map<String, Object> payload) throws Exception {
        String json = KafkaEnvelope.build(eventType, link.getTraceId(), link.getOrderId(), payload);
        kafkaTemplate.send(TOPIC, link.getOrderId(), json).get(10, TimeUnit.SECONDS);
    }
}
