package com.paysave.repository;

import com.paysave.model.AuditLog;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface AuditLogRepository extends MongoRepository<AuditLog, String> {
    List<AuditLog> findAllByOrderByTimestampDesc();
    List<AuditLog> findByEntityIdOrderByTimestampAsc(String entityId);
    List<AuditLog> findByEntityTypeAndEntityIdOrderByTimestampAsc(String entityType, String entityId);
    List<AuditLog> findByPaymentIdOrderByTimestampAsc(String paymentId);
}
