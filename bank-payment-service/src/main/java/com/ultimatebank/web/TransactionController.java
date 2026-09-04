package com.ultimatebank.web;

import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.event.PaymentPayloads.PaymentRequested;
import com.ultimatebank.repo.PaymentTransactionRepository;
import com.ultimatebank.service.PaymentProcessingService;
import com.ultimatebank.service.PaymentResult;
import com.ultimatebank.service.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Thin synchronous surface over the same logic the Kafka path uses — handy for the
 * QA harness and for running the bank rail standalone without a broker.
 */
@RestController
@RequestMapping("/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final PaymentProcessingService processing;
    private final RefundService refunds;
    private final PaymentTransactionRepository ledger;

    /** Synchronous charge. Body is a {@code PaymentRequested} payload. */
    @PostMapping("/charge")
    public ResponseEntity<?> charge(@RequestBody PaymentRequested req) {
        PaymentResult result = processing.process(req);
        if (result instanceof PaymentResult.Success s) {
            return ResponseEntity.ok(s.toPayload());
        }
        return ResponseEntity.unprocessableEntity().body(((PaymentResult.Failure) result).toPayload());
    }

    @PostMapping("/{txnId}/refund")
    public ResponseEntity<PaymentTransaction> refund(@PathVariable String txnId,
                                                     @RequestBody(required = false) Map<String, String> body) {
        String refundKey = body != null ? body.getOrDefault("refundKey", txnId + ":refund") : txnId + ":refund";
        return ResponseEntity.ok(refunds.refund(txnId, refundKey));
    }

    @GetMapping
    public List<PaymentTransaction> byOrder(@RequestParam String orderId) {
        return ledger.findByOrderIdOrderByCreatedAtAsc(orderId);
    }
}
