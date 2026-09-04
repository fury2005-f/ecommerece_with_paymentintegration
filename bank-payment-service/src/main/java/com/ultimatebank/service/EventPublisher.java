package com.ultimatebank.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.event.EventEnvelope;
import com.ultimatebank.event.Topics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Serialises an {@link EventEnvelope} to JSON and publishes it keyed by {@code orderId}. */
@Component
@Slf4j
@RequiredArgsConstructor
public class EventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;

    public void publish(String topic, String eventType, String traceId, String orderId, Object payloadRecord) {
        Map<String, Object> payload = objectMapper.convertValue(payloadRecord, new TypeReference<>() {});
        EventEnvelope env = EventEnvelope.of(eventType, traceId, orderId, Topics.PRODUCER_NAME, payload);
        try {
            String json = objectMapper.writeValueAsString(env);
            kafka.send(topic, orderId, json);
            log.info("-> {} {} order={} eventId={}", topic, eventType, orderId, env.eventId());
        } catch (Exception e) {
            log.error("failed to publish {} for order {}", eventType, orderId, e);
            throw new RuntimeException(e);
        }
    }
}
