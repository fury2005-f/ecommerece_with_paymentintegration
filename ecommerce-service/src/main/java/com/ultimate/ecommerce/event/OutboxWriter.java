package com.ultimate.ecommerce.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.domain.Outbox;
import com.ultimate.ecommerce.domain.OrderEventLog;
import com.ultimate.ecommerce.repo.OrderEventLogRepository;
import com.ultimate.ecommerce.repo.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * The ONLY way domain code emits an event: it writes an {@code outbox} row inside the
 * caller's transaction. The {@link OutboxRelay} is the only thing that publishes to Kafka.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxRepository outboxRepository;
    private final OrderEventLogRepository eventLogRepository;
    private final ObjectMapper objectMapper;

    @SneakyThrows
    public void enqueue(String topic, String eventType, String orderId, String traceId, Map<String, Object> payload) {
        EventEnvelope envelope = EventEnvelope.create(eventType, traceId, orderId, payload);
        Outbox row = new Outbox();
        row.setAggregateType("order");
        row.setAggregateId(orderId);
        row.setTopic(topic);
        row.setEventType(eventType);
        row.setMsgKey(orderId);
        row.setPayload(objectMapper.writeValueAsString(envelope));
        row.setHeaders("{\"eventId\":\"" + envelope.eventId() + "\"}");
        outboxRepository.save(row);
    }

    /** Append an inbound (consumed) event to the per-order timeline, inside the saga tx. */
    public void journalIn(String orderId, String eventType, String traceId, String summary) {
        OrderEventLog log = new OrderEventLog();
        log.setOrderId(orderId);
        log.setDirection(OrderEventLog.IN);
        log.setLane(Events.lane(eventType));
        log.setEventType(eventType);
        log.setTraceId(traceId);
        log.setPayloadSummary(summary);
        eventLogRepository.save(log);
    }
}
