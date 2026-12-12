package com.paysave.kafka;

import org.json.JSONObject;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The shared event envelope — see {@code events/envelope.schema.json}. Parsed / built with
 * {@code org.json} (already on the classpath via razorpay-java) so the adapter adds no new
 * dependency beyond spring-kafka. {@code payload} stays a loose map so unknown future
 * fields are tolerated.
 */
public record KafkaEnvelope(
        String eventId,
        String eventType,
        String occurredAt,
        String traceId,
        String orderId,
        int version,
        String producer,
        JSONObject payload
) {
    public static KafkaEnvelope parse(String json) {
        JSONObject o = new JSONObject(json);
        return new KafkaEnvelope(
                o.optString("eventId", null),
                o.optString("eventType", null),
                o.optString("occurredAt", null),
                o.optString("traceId", null),
                o.optString("orderId", null),
                o.optInt("version", 1),
                o.optString("producer", null),
                o.optJSONObject("payload") != null ? o.optJSONObject("payload") : new JSONObject()
        );
    }

    public static String build(String eventType, String traceId, String orderId, Map<String, Object> payload) {
        JSONObject o = new JSONObject();
        o.put("eventId", UUID.randomUUID().toString());
        o.put("eventType", eventType);
        o.put("occurredAt", Instant.now().toString());
        o.put("traceId", traceId != null ? traceId : UUID.randomUUID().toString());
        o.put("orderId", orderId);
        o.put("version", 1);
        o.put("producer", "paysave-backend");
        o.put("payload", new JSONObject(payload));
        return o.toString();
    }

    public String pString(String k) {
        return payload.has(k) && !payload.isNull(k) ? payload.getString(k) : null;
    }

    public long pLong(String k, long dflt) {
        return payload.has(k) && !payload.isNull(k) ? payload.optLong(k, dflt) : dflt;
    }

    public int pInt(String k, int dflt) {
        return payload.has(k) && !payload.isNull(k) ? payload.optInt(k, dflt) : dflt;
    }
}
