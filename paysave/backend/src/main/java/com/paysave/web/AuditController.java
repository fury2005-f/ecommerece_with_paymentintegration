package com.paysave.web;

import com.paysave.model.AuditLog;
import com.paysave.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The full append-only audit trail - proof that every money action was gated, explainable, and bounded. */
@RestController
@RequestMapping("/api/audit-log")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogRepository auditLogRepository;

    @GetMapping
    public List<AuditLog> list(@RequestParam(required = false) String paymentId) {
        if (paymentId != null && !paymentId.isBlank()) {
            return auditLogRepository.findByPaymentIdOrderByTimestampAsc(paymentId);
        }
        return auditLogRepository.findAllByOrderByTimestampDesc();
    }
}
