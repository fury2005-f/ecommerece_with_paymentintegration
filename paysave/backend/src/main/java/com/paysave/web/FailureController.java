package com.paysave.web;

import com.paysave.model.FailureEvent;
import com.paysave.model.FailureEventStatus;
import com.paysave.model.Payment;
import com.paysave.model.RootCause;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.PaymentRepository;
import com.paysave.web.dto.FailureResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/failures")
@RequiredArgsConstructor
public class FailureController {

    private final FailureEventRepository failureEventRepository;
    private final PaymentRepository paymentRepository;

    @GetMapping
    public List<FailureResponse> list(@RequestParam(required = false) RootCause rootCause,
                                       @RequestParam(required = false) FailureEventStatus status) {
        List<FailureEvent> events = failureEventRepository.findAllByOrderByDetectedAtDesc();
        Map<String, Payment> paymentsById = paymentRepository.findAllById(events.stream().map(FailureEvent::getPaymentId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(Payment::getId, p -> p, (a, b) -> a));

        return events.stream()
                .filter(e -> rootCause == null || e.getRootCause() == rootCause)
                .filter(e -> status == null || e.getStatus() == status)
                .map(e -> toResponse(e, paymentsById.get(e.getPaymentId())))
                .toList();
    }

    /** The honest exception list: failures that ended up escalated or unrecoverable. */
    @GetMapping("/exceptions")
    public List<FailureResponse> exceptions() {
        List<FailureEvent> events = failureEventRepository.findAllByOrderByDetectedAtDesc().stream()
                .filter(e -> e.getStatus() == FailureEventStatus.ESCALATED || e.getStatus() == FailureEventStatus.UNRECOVERABLE)
                .toList();
        Map<String, Payment> paymentsById = paymentRepository.findAllById(events.stream().map(FailureEvent::getPaymentId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(Payment::getId, p -> p, (a, b) -> a));
        return events.stream().map(e -> toResponse(e, paymentsById.get(e.getPaymentId()))).toList();
    }

    private FailureResponse toResponse(FailureEvent e, Payment p) {
        return new FailureResponse(
                e.getId(), e.getPaymentId(),
                p != null ? p.getCustomerName() : null,
                p != null ? p.getCustomerEmail() : null,
                p != null ? p.getAmount() : 0,
                p != null ? p.getCurrency() : null,
                e.getRootCause(), e.getConfidence(), e.getReasoning(), e.getStatus(),
                e.getRetryCount(), e.getLinkResendCount(), e.getDetectedAt(), e.getRecoveredAt(),
                e.getAmountRecovered(), e.getUnrecoveredReason());
    }
}
