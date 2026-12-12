package com.paysave.repository;

import com.paysave.model.ActionType;
import com.paysave.model.RecoveryAction;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface RecoveryActionRepository extends MongoRepository<RecoveryAction, String> {
    List<RecoveryAction> findByFailureEventIdOrderByScheduledAtAsc(String failureEventId);
    List<RecoveryAction> findByFailureEventIdAndActionType(String failureEventId, ActionType actionType);
    List<RecoveryAction> findAllByOrderByScheduledAtDesc();
    java.util.Optional<RecoveryAction> findByRazorpayOrderId(String razorpayOrderId);
}
