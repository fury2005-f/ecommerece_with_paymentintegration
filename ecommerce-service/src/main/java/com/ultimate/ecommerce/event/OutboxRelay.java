package com.ultimate.ecommerce.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.config.AppProperties;
import com.ultimate.ecommerce.domain.OrderEventLog;
import com.ultimate.ecommerce.domain.Outbox;
import com.ultimate.ecommerce.repo.OrderEventLogRepository;
import com.ultimate.ecommerce.repo.OutboxRepository;
import com.ultimate.ecommerce.sse.EventStreamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The single publisher. Polls unsent {@code outbox} rows, sends to Kafka, marks them sent,
 * appends an OUT row to the per-order timeline and pushes to the SSE swimlane.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxRelay {

    private final OutboxRepository outboxRepository;
    private final OrderEventLogRepository eventLogRepository;
    private final EventStreamService sse;
    private final ObjectMapper objectMapper;
    private final AppProperties props;
    private final org.springframework.beans.factory.ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void relay() {
        List<Outbox> batch = outboxRepository.findTop200BySentAtIsNullOrderByIdAsc();
        if (batch.isEmpty()) return;

        for (Outbox row : batch) {
            try {
                String traceId = extractTraceId(row.getPayload());
                MDC.put("traceId", traceId == null ? "" : traceId);
                MDC.put("orderId", row.getAggregateId());
                MDC.put("eventType", row.getEventType());

                if (props.getKafka().isEnabled()) {
                    KafkaTemplate<String, String> tpl = kafkaTemplate.getIfAvailable();
                    if (tpl == null) {
                        log.warn("KafkaTemplate unavailable; leaving outbox row {} for retry", row.getId());
                        continue;
                    }
                    tpl.send(row.getTopic(), row.getMsgKey(), row.getPayload())
                            .get(10, TimeUnit.SECONDS);
                }

                row.setSentAt(Instant.now());
                outboxRepository.save(row);

                OrderEventLog logRow = new OrderEventLog();
                logRow.setOrderId(row.getAggregateId());
                logRow.setDirection(OrderEventLog.OUT);
                logRow.setLane(Events.lane(row.getEventType()));
                logRow.setEventType(row.getEventType());
                logRow.setTraceId(traceId);
                logRow.setPayloadSummary(summarize(row.getPayload()));
                eventLogRepository.save(logRow);

                sse.publish(OrderEventLog.OUT, row.getAggregateId(), row.getEventType(), traceId,
                        summarize(row.getPayload()));

                log.info("relayed {} for {}", row.getEventType(), row.getAggregateId());
            } catch (Exception e) {
                log.warn("relay failed for outbox row {} ({}): {}", row.getId(), row.getEventType(), e.toString());
                // leave sent_at null: retried on the next tick
            } finally {
                MDC.remove("traceId");
                MDC.remove("orderId");
                MDC.remove("eventType");
            }
        }
    }

    private String extractTraceId(String envelopeJson) {
        try {
            return objectMapper.readTree(envelopeJson).path("traceId").asText(null);
        } catch (Exception e) {
            return null;
        }
    }

    private String summarize(String envelopeJson) {
        try {
            JsonNode p = objectMapper.readTree(envelopeJson).path("payload");
            String s = p.toString();
            return s.length() > 500 ? s.substring(0, 500) : s;
        } catch (Exception e) {
            return "";
        }
    }
}
