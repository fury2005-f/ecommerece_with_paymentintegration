package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "processed_event")
@Getter
@Setter
public class ProcessedEvent {

    @EmbeddedId
    private Key id;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    public ProcessedEvent() {}

    public ProcessedEvent(String eventId, String consumer) {
        this.id = new Key(eventId, consumer);
    }

    @Embeddable
    @Getter
    @Setter
    public static class Key implements Serializable {
        @Column(name = "event_id")
        private String eventId;
        @Column(name = "consumer")
        private String consumer;

        public Key() {}

        public Key(String eventId, String consumer) {
            this.eventId = eventId;
            this.consumer = consumer;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key key)) return false;
            return Objects.equals(eventId, key.eventId) && Objects.equals(consumer, key.consumer);
        }

        @Override
        public int hashCode() {
            return Objects.hash(eventId, consumer);
        }
    }
}
