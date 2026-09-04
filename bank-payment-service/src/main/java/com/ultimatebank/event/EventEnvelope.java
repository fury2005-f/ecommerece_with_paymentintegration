package com.ultimatebank.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The common envelope every message on every topic carries — see {@code events/envelope.schema.json}.
 * {@code payload} is left as a loose map so consumers tolerate unknown future fields;
 * callers convert it to a concrete payload record via Jackson.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(
        String eventId,
        String eventType,
        String occurredAt,
        String traceId,
        String orderId,
        int version,
        String producer,
        Map<String, Object> payload
) {
    public static EventEnvelope of(String eventType, String traceId, String orderId,
                                   String producer, Map<String, Object> payload) {
        return new EventEnvelope(
                UUID.randomUUID().toString(),
                eventType,
                Instant.now().toString(),
                traceId != null ? traceId : UUID.randomUUID().toString(),
                orderId,
                1,
                producer,
                payload
        );
    }
}
