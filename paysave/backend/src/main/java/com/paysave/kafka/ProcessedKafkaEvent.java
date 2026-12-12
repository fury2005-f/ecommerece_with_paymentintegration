package com.paysave.kafka;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Consumer dedupe store — one row per handled Kafka {@code eventId}. */
@Document(collection = "processed_kafka_events")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProcessedKafkaEvent {

    @Id
    private String eventId;

    private String consumer;
    private Instant processedAt;
}
