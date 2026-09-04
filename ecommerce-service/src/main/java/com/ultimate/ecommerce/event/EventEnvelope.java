package com.ultimate.ecommerce.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The common envelope wrapping every message on every topic — see {@code events/envelope.schema.json}.
 * {@code payload} stays a loose map so consumers tolerate unknown future fields.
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
    /** Mint a fresh envelope produced by this service. */
    public static EventEnvelope create(String eventType, String traceId, String orderId, Map<String, Object> payload) {
        return new EventEnvelope(
                UUID.randomUUID().toString(),
                eventType,
                Instant.now().toString(),
                traceId != null ? traceId : UUID.randomUUID().toString(),
                orderId,
                Events.VERSION,
                Events.PRODUCER,
                payload
        );
    }

    @SuppressWarnings("unchecked")
    public <T> T payloadValue(String key) {
        return payload == null ? null : (T) payload.get(key);
    }

    public long payloadLong(String key, long dflt) {
        Object v = payload == null ? null : payload.get(key);
        return v instanceof Number n ? n.longValue() : dflt;
    }

    public int payloadInt(String key, int dflt) {
        Object v = payload == null ? null : payload.get(key);
        return v instanceof Number n ? n.intValue() : dflt;
    }

    public String payloadString(String key) {
        Object v = payload == null ? null : payload.get(key);
        return v == null ? null : String.valueOf(v);
    }
}
