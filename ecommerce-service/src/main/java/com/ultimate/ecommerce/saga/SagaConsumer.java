package com.ultimate.ecommerce.saga;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.domain.OrderEventLog;
import com.ultimate.ecommerce.event.EventEnvelope;
import com.ultimate.ecommerce.sse.EventStreamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The saga consumer. One listener, group {@code ecommerce-saga}, all four topics.
 * Deserialization is lenient (raw JSON string parsed by {@link SagaService}).
 * Retry + DLT handled by the {@code DefaultErrorHandler} in KafkaConfig.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class SagaConsumer {

    private final SagaService sagaService;
    private final EventStreamService sse;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            id = "ecommerce-saga",
            groupId = "ecommerce-saga",
            topics = {"order-events", "inventory-events", "payment-events", "recovery-events"})
    public void onMessage(ConsumerRecord<String, String> record) {
        sagaService.handle(record.topic(), record.value());
        try {
            EventEnvelope env = objectMapper.readValue(record.value(), EventEnvelope.class);
            sse.publish(OrderEventLog.IN, env.orderId(), env.eventType(), env.traceId(),
                    objectMapper.writeValueAsString(env.payload()));
        } catch (Exception ignored) {
            // SSE is best-effort; the DB timeline is the source of truth
        }
    }
}
