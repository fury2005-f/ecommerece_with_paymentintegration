package com.ultimate.ecommerce.sse;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory swimlane feed. Every event produced (by the outbox relay) or consumed (by the
 * saga) is pushed here; new SSE subscribers get the last 200 replayed. Thread-safe.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EventStreamService {

    public record StreamEvent(String traceId, String orderId, String eventType,
                              String occurredAt, String lane, String summary) {}

    private static final int RING = 200;
    private final Deque<StreamEvent> buffer = new ArrayDeque<>(RING);
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final ObjectMapper objectMapper;

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L); // no timeout
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        List<StreamEvent> snapshot;
        synchronized (buffer) {
            snapshot = List.copyOf(buffer);
        }
        for (StreamEvent e : snapshot) {
            trySend(emitter, e);
        }
        return emitter;
    }

    public void publish(String direction, String orderId, String eventType, String traceId, String summary) {
        StreamEvent e = new StreamEvent(traceId, orderId, eventType, Instant.now().toString(),
                com.ultimate.ecommerce.event.Events.lane(eventType), summary);
        synchronized (buffer) {
            if (buffer.size() >= RING) buffer.pollFirst();
            buffer.addLast(e);
        }
        for (SseEmitter emitter : emitters) {
            trySend(emitter, e);
        }
    }

    @SneakyThrows
    private void trySend(SseEmitter emitter, StreamEvent e) {
        try {
            emitter.send(SseEmitter.event()
                    .name("event")
                    .data(objectMapper.writeValueAsString(e), org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            emitters.remove(emitter);
        }
    }

    public List<StreamEvent> recent() {
        synchronized (buffer) {
            return List.copyOf(buffer);
        }
    }
}
