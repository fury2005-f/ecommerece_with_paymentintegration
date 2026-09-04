package com.ultimatebank.service;

import com.ultimatebank.domain.Account;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.domain.PaymentTransaction.Direction;
import com.ultimatebank.domain.PaymentTransaction.Status;
import com.ultimatebank.repo.AccountRepository;
import com.ultimatebank.repo.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

/** Compensating credit for a successful debit. Idempotent on {@code refundKey}. */
@Service
@Slf4j
@RequiredArgsConstructor
public class RefundService {

    private final PaymentTransactionRepository ledger;
    private final AccountRepository accounts;

    /**
     * Refund by order id — used by the {@code RefundRequested} consumer for a user
     * cancel/return. Credits back the <b>real successful DEBIT</b> for the order (never a
     * synthetic recovery-settlement credit). Idempotent on {@code refundKey}.
     *
     * @return the CREDIT row, or empty if the order has no successful debit (nothing owed).
     */
    @Transactional
    public java.util.Optional<PaymentTransaction> refundByOrder(String orderId, String refundKey) {
        java.util.Optional<PaymentTransaction> already =
                ledger.findFirstByIdempotencyKeyAndStatus(refundKey, Status.SUCCESS);
        if (already.isPresent()) {
            log.info("Refund idempotency hit for order {} (key {}) - existing credit {}",
                    orderId, refundKey, already.get().getId());
            return already;
        }
        java.util.Optional<PaymentTransaction> debit =
                ledger.findFirstByOrderIdAndDirectionAndStatusOrderByCreatedAtAsc(orderId, Direction.DEBIT, Status.SUCCESS);
        if (debit.isEmpty()) {
            log.info("Refund requested for order {} but there is no successful debit - nothing to refund", orderId);
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(refund(debit.get().getId(), refundKey));
    }

    @Transactional
    public PaymentTransaction refund(String debitTxnId, String refundKey) {
        PaymentTransaction debit = ledger.findById(debitTxnId)
                .orElseThrow(() -> new IllegalArgumentException("no transaction " + debitTxnId));
        if (debit.getDirection() != Direction.DEBIT || debit.getStatus() != Status.SUCCESS) {
            throw new IllegalStateException("transaction " + debitTxnId + " is not a successful debit");
        }

        Optional<PaymentTransaction> existing =
                ledger.findFirstByIdempotencyKeyAndStatus(refundKey, Status.SUCCESS);
        if (existing.isPresent()) {
            log.info("Refund idempotency hit for key {} - returning existing credit {}", refundKey, existing.get().getId());
            return existing.get();
        }

        Account account = accounts.findByAccountIdForUpdate(debit.getAccountId())
                .orElseThrow(() -> new IllegalStateException("account " + debit.getAccountId() + " vanished"));
        BigDecimal amountRupees = BigDecimal.valueOf(debit.getAmountPaise()).movePointLeft(2);
        account.setBalance(account.getBalance().add(amountRupees));

        PaymentTransaction credit = PaymentTransaction.create(Direction.CREDIT, Status.SUCCESS,
                PaymentTransaction.Channel.REFUND, debit.getOrderId(), account.getAccountId(),
                debit.getAmountPaise(), refundKey, null, "refund of " + debitTxnId);
        ledger.save(credit);
        log.info("Refunded {}p to {} (order {}) -> credit {}",
                debit.getAmountPaise(), account.getAccountId(), debit.getOrderId(), credit.getId());
        return credit;
    }
}
