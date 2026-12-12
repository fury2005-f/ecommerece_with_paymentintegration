package com.paysave.web.dto;

import com.paysave.model.AuditLog;
import com.paysave.model.FailureEvent;
import com.paysave.model.Payment;
import com.paysave.model.RecoveryAction;

import java.util.List;

/** The "best demo screen": everything PaySave knows and did about one payment, in order. */
public record PaymentTimelineResponse(Payment payment, FailureEvent failureEvent,
                                       List<RecoveryAction> recoveryActions, List<AuditLog> auditLog) {}
