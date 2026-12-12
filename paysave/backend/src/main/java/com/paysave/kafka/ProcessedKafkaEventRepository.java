package com.paysave.kafka;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProcessedKafkaEventRepository extends MongoRepository<ProcessedKafkaEvent, String> {
}
