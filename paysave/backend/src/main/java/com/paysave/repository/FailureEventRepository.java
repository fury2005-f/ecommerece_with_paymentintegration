package com.paysave.repository;

import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface FailureEventRepository extends MongoRepository<FailureEvent, String> {
    List<FailureEvent> findByStatus(FailureEventStatus status);
    Optional<FailureEvent> findByPaymentId(String paymentId);
    List<FailureEvent> findAllByOrderByDetectedAtDesc();
}
