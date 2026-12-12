package com.paysave.web;

import com.paysave.model.FailureEvent;
import com.paysave.model.RecoveryAction;
import com.paysave.repository.FailureEventRepository;
import com.paysave.repository.RecoveryActionRepository;
import com.paysave.service.RecoveryOrchestrator;
import com.paysave.web.dto.OverrideRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/recovery")
@RequiredArgsConstructor
public class RecoveryController {

    private final RecoveryActionRepository recoveryActionRepository;
    private final FailureEventRepository failureEventRepository;
    private final RecoveryOrchestrator orchestrator;

    @GetMapping("/actions")
    public List<RecoveryAction> actions() {
        return recoveryActionRepository.findAllByOrderByScheduledAtDesc();
    }

    /** Escalated/risk-flagged human review queue: every FailureEvent currently sitting in ESCALATED. */
    @GetMapping("/queue")
    public List<FailureEvent> queue() {
        return failureEventRepository.findByStatus(com.paysave.model.FailureEventStatus.ESCALATED);
    }

    /** Human approves (mark recovered) or rejects (close as unrecoverable) an escalated case. */
    @PostMapping("/{failureId}/override")
    public ResponseEntity<FailureEvent> override(@PathVariable String failureId, @Valid @RequestBody OverrideRequest request) {
        FailureEvent event = failureEventRepository.findById(failureId).orElse(null);
        if (event == null) return ResponseEntity.notFound().build();
        FailureEvent updated = orchestrator.humanOverride(event, request.approve(), request.note());
        return ResponseEntity.ok(updated);
    }
}
