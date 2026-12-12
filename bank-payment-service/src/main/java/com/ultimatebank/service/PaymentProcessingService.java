package com.ultimatebank.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.domain.Account;
import com.ultimatebank.domain.IdempotencyRecord;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.domain.PaymentTransaction.Direction;
import com.ultimatebank.domain.PaymentTransaction.Status;
import com.ultimatebank.domain.ReasonCode;
import com.ultimatebank.event.PaymentPayloads.PaymentRequested;
import com.ultimatebank.repo.AccountRepository;
import com.ultimatebank.repo.IdempotencyRepository;
import com.ultimatebank.repo.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

/**
 * The core rail. One method, one ACID transaction: check the idempotency key, then either
 * re-emit a recorded outcome or run the balance check + debit + ledger insert + idempotency
 * insert together. Nothing here calls another service.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PaymentProcessingService {

    private final AccountRepository accounts;
    private final PaymentTransactionRepository ledger;
    private final IdempotencyRepository idempotency;
    private final ObjectMapper objectMapper;

    @Value("${bank.payment.per-txn-cap-paise:50000000}")
    private long perTxnCapPaise;

    /**
     * When true, a <b>recovery retry</b> (attempt &ge; 2) against an under-funded account is
     * treated as "paysave's alternate-method / payment-link flow delivered the funds": the
     * shortfall is booked as a synthetic {@code CREDIT} ledger row before the {@code DEBIT},
     * so the recovered-then-confirmed path is demoable end to end. The balance math and the
     * ledger are still real. Set false to make recovery retries fail like any other charge.
     */
    @Value("${bank.payment.recovery-auto-settle:true}")
    private boolean recoveryAutoSettle;

    @Transactional
    public PaymentResult process(PaymentRequested req) {
        String key = req.idempotencyKey();

        Optional<IdempotencyRecord> prior = idempotency.findById(key);
        if (prior.isPresent()) {
            log.info("Idempotency hit for {} - re-emitting recorded {} outcome (no balance change)",
                    key, prior.get().getOutcome());
            return deserialize(prior.get()).withReplayed(true);
        }

        // deterministic demo failure injection
        if (req.forceFailure() != null && !req.forceFailure().isBlank()) {
            ReasonCode rc = ReasonCode.fromWire(req.forceFailure());
            return recordFailure(req, rc, "forced failure injection (demo): " + rc.wire());
        }

        Optional<Account> maybeAccount = accounts.findByAccountIdForUpdate(req.bankAccountId());
        if (maybeAccount.isEmpty()) {
            return recordFailure(req, ReasonCode.ACCOUNT_NOT_FOUND,
                    "no bank account " + req.bankAccountId());
        }
        Account account = maybeAccount.get();

        if (req.amountPaise() > perTxnCapPaise) {
            return recordFailure(req, ReasonCode.LIMIT_EXCEEDED,
                    "amount " + req.amountPaise() + "p exceeds per-transaction cap " + perTxnCapPaise + "p");
        }

        BigDecimal amountRupees = BigDecimal.valueOf(req.amountPaise()).movePointLeft(2);
        boolean shortfall = account.getBalance().compareTo(amountRupees) < 0;

        if (shortfall) {
            boolean recoveryRetry = req.attempt() >= 2 && !req.customerRetry();
            if (recoveryRetry && recoveryAutoSettle) {
                long shortPaise = req.amountPaise() - account.balancePaise();
                BigDecimal creditRupees = BigDecimal.valueOf(shortPaise).movePointLeft(2);
                account.setBalance(account.getBalance().add(creditRupees));
                ledger.save(PaymentTransaction.create(Direction.CREDIT, Status.SUCCESS, req.orderId(),
                        account.getAccountId(), shortPaise, key + ":settle", null,
                        "recovery settlement (demo): paysave alternate-method/link flow delivered funds"));
                log.info("Recovery retry {} on under-funded {} - booked synthetic settlement CREDIT of {}p",
                        key, account.getAccountId(), shortPaise);
            } else {
                return recordFailure(req, ReasonCode.INSUFFICIENT_FUNDS,
                        "balance " + account.balancePaise() + "p < amount " + req.amountPaise() + "p");
            }
        }

        // debit
        account.setBalance(account.getBalance().subtract(amountRupees));
        PaymentTransaction txn = PaymentTransaction.create(Direction.DEBIT, Status.SUCCESS, req.orderId(),
                account.getAccountId(), req.amountPaise(), key, null,
                "charge for order " + req.orderId() + " (attempt " + req.attempt() + ")");
        ledger.save(txn);

        PaymentResult.Success success = new PaymentResult.Success(req.orderId(), key, txn.getId(),
                req.amountPaise(), req.attempt(), account.getAccountId(), account.balancePaise(), false);
        idempotency.save(new IdempotencyRecord(key, hash(req), Status.SUCCESS, serialize(success)));
        log.info("Charged {}p from {} for order {} -> txn {} (balance now {}p)",
                req.amountPaise(), account.getAccountId(), req.orderId(), txn.getId(), account.balancePaise());
        return success;
    }

    private PaymentResult.Failure recordFailure(PaymentRequested req, ReasonCode rc, String detail) {
        PaymentTransaction txn = PaymentTransaction.create(Direction.DEBIT, Status.FAILED, req.orderId(),
                req.bankAccountId(), req.amountPaise(), req.idempotencyKey(), rc.wire(),
                "declined: " + detail);
        ledger.save(txn);
        PaymentResult.Failure failure = new PaymentResult.Failure(req.orderId(), req.idempotencyKey(),
                req.attempt(), rc, detail, req.bankAccountId(), req.amountPaise(), req.customerId(), false);
        idempotency.save(new IdempotencyRecord(req.idempotencyKey(), hash(req), Status.FAILED, serialize(failure)));
        log.info("Declined order {} ({}) - {}", req.orderId(), rc.wire(), detail);
        return failure;
    }

    // --- helpers ---

    private String serialize(PaymentResult r) {
        try {
            return objectMapper.writeValueAsString(r);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize PaymentResult", e);
        }
    }

    private PaymentResult deserialize(IdempotencyRecord rec) {
        try {
            Class<? extends PaymentResult> type = rec.getOutcome() == Status.SUCCESS
                    ? PaymentResult.Success.class : PaymentResult.Failure.class;
            return objectMapper.readValue(rec.getResponseJson(), type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot deserialize stored PaymentResult for " + rec.getIdKey(), e);
        }
    }

    private String hash(PaymentRequested req) {
        String canonical = req.orderId() + "|" + req.bankAccountId() + "|" + req.amountPaise() + "|" + req.attempt();
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            return Integer.toHexString(canonical.hashCode());
        }
    }
}
