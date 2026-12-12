package com.ultimatebank.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.domain.Account;
import com.ultimatebank.domain.IdempotencyRecord;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.event.PaymentPayloads.PaymentRequested;
import com.ultimatebank.repo.AccountRepository;
import com.ultimatebank.repo.IdempotencyRepository;
import com.ultimatebank.repo.PaymentTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentProcessingServiceTest {

    @Mock AccountRepository accounts;
    @Mock PaymentTransactionRepository ledger;
    @Mock IdempotencyRepository idempotency;
    @Spy ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks PaymentProcessingService service;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "perTxnCapPaise", 50_000_000L);
        ReflectionTestUtils.setField(service, "recoveryAutoSettle", true);
        lenient().when(ledger.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(idempotency.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private Account account(String id, String rupees) {
        Account a = new Account();
        a.setAccountId(id);
        a.setCustomerId("C001");
        a.setBalance(new BigDecimal(rupees));
        return a;
    }

    private PaymentRequested req(String key, long paise, int attempt, String force) {
        return new PaymentRequested("ord_1", "C001", "A0001", paise, "INR", key, attempt, force, false);
    }

    @Test
    void debits_a_funded_account_and_records_a_success_ledger_row() {
        when(idempotency.findById("ord_1:1")).thenReturn(Optional.empty());
        Account a = account("A0001", "500.00");
        when(accounts.findByAccountIdForUpdate("A0001")).thenReturn(Optional.of(a));

        PaymentResult result = service.process(req("ord_1:1", 20000, 1, null)); // ₹200

        assertThat(result).isInstanceOf(PaymentResult.Success.class);
        assertThat(a.getBalance()).isEqualByComparingTo("300.00");
        verify(idempotency).save(any(IdempotencyRecord.class));
    }

    @Test
    void declines_an_underfunded_account_without_touching_the_balance() {
        when(idempotency.findById("ord_1:1")).thenReturn(Optional.empty());
        Account a = account("A0002", "1.50");
        when(accounts.findByAccountIdForUpdate("A0001")).thenReturn(Optional.of(a));

        PaymentResult result = service.process(req("ord_1:1", 20000, 1, null));

        assertThat(result).isInstanceOf(PaymentResult.Failure.class);
        assertThat(((PaymentResult.Failure) result).reasonCode().wire()).isEqualTo("insufficient_funds");
        assertThat(a.getBalance()).isEqualByComparingTo("1.50");
    }

    @Test
    void a_redelivered_request_re_emits_the_recorded_outcome_and_never_charges_twice() throws Exception {
        PaymentResult.Success stored = new PaymentResult.Success("ord_1", "ord_1:1", "txn_x",
                20000, 1, "A0001", 30000, false);
        IdempotencyRecord rec = new IdempotencyRecord("ord_1:1", "h",
                PaymentTransaction.Status.SUCCESS, new ObjectMapper().writeValueAsString(stored));
        when(idempotency.findById("ord_1:1")).thenReturn(Optional.of(rec));

        PaymentResult result = service.process(req("ord_1:1", 20000, 1, null));

        assertThat(result.replayed()).isTrue();
        verify(accounts, never()).findByAccountIdForUpdate(any());
        verify(idempotency, never()).save(any());
    }

    @Test
    void recovery_retry_on_an_underfunded_account_auto_settles_then_debits() {
        when(idempotency.findById("ord_1:2")).thenReturn(Optional.empty());
        Account a = account("A0001", "50.00"); // ₹50, need ₹200
        when(accounts.findByAccountIdForUpdate("A0001")).thenReturn(Optional.of(a));

        PaymentResult result = service.process(req("ord_1:2", 20000, 2, null)); // attempt 2

        assertThat(result).isInstanceOf(PaymentResult.Success.class);
        assertThat(a.getBalance()).isEqualByComparingTo("0.00"); // +150 settlement, -200 debit
    }

    @Test
    void force_failure_injects_a_deterministic_decline() {
        when(idempotency.findById("ord_1:1")).thenReturn(Optional.empty());

        PaymentResult result = service.process(req("ord_1:1", 20000, 1, "risk_block"));

        assertThat(((PaymentResult.Failure) result).reasonCode().wire()).isEqualTo("risk_block");
        verify(accounts, never()).findByAccountIdForUpdate(any());
    }
}
