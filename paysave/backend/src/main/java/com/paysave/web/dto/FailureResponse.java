package com.paysave.web.dto;

import com.paysave.model.FailureEventStatus;
import com.paysave.model.RootCause;

import java.time.Instant;

public record FailureResponse(
        String failureEventId,
        String paymentId,
        String customerName,
        String customerEmail,
        long amount,
        String currency,
        RootCause rootCause,
        double confidence,
        String reasoning,
        FailureEventStatus status,
        int retryCount,
        int linkResendCount,
        Instant detectedAt,
        Instant recoveredAt,
        Long amountRecovered,
        String unrecoveredReason
) {}
