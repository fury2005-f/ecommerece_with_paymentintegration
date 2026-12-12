package com.paysave.kafka;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface RecoveryLinkRepository extends MongoRepository<RecoveryLink, String> {
    List<RecoveryLink> findByTerminalPublishedFalse();
    List<RecoveryLink> findByPaymentId(String paymentId);
}
