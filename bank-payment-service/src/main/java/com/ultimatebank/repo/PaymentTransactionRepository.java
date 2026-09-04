package com.ultimatebank.repo;

import com.ultimatebank.domain.PaymentTransaction;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, String> {

    List<PaymentTransaction> findByOrderIdOrderByCreatedAtAsc(String orderId);

    List<PaymentTransaction> findByAccountIdOrderByCreatedAtDesc(String accountId);

    List<PaymentTransaction> findByAccountIdOrderByCreatedAtDesc(String accountId, Pageable pageable);

    Optional<PaymentTransaction> findFirstByIdempotencyKeyAndStatus(String idempotencyKey, PaymentTransaction.Status status);

    Optional<PaymentTransaction> findFirstByOrderIdAndDirectionAndStatusOrderByCreatedAtAsc(
            String orderId, PaymentTransaction.Direction direction, PaymentTransaction.Status status);
}
