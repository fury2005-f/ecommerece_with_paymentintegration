package com.ultimatebank.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.domain.Account;
import com.ultimatebank.domain.IdempotencyRecord;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.domain.PaymentTransaction.Status;
import com.ultimatebank.repo.AccountRepository;
import com.ultimatebank.repo.CustomerRepository;
import com.ultimatebank.repo.IdempotencyRepository;
import com.ultimatebank.repo.PaymentTransactionRepository;
import com.ultimatebank.web.AccountDtos.AccountView;
import com.ultimatebank.web.AccountDtos.CreateAccountRequest;
import com.ultimatebank.web.AccountDtos.DepositResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountManagementServiceTest {

    @Mock CustomerRepository customers;
    @Mock AccountRepository accounts;
    @Mock PaymentTransactionRepository ledger;
    @Mock IdempotencyRepository idempotency;
    @Mock PlatformTransactionManager txManager;
    @Spy ObjectMapper objectMapper = new ObjectMapper();

    AccountManagementService service;

    @BeforeEach
    void setup() {
        service = new AccountManagementService(customers, accounts, ledger, idempotency, objectMapper, txManager);
        ReflectionTestUtils.setField(service, "perTxnCapPaise", 50_000_000L);
        lenient().when(customers.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(accounts.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(ledger.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(idempotency.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private Account account(String id, String rupees) {
        Account a = new Account();
        a.setAccountId(id);
        a.setCustomerId("C001");
        a.setBalance(new BigDecimal(rupees));
        a.setAccountType("Current");
        return a;
    }

    // ---------------------------------------------------------------- create

    @Test
    void opens_customer_and_account_with_next_ids_and_an_opening_credit() {
        when(idempotency.findById("open:k1")).thenReturn(Optional.empty());
        when(customers.findMaxCustomerId()).thenReturn(Optional.of("C005"));
        when(accounts.findMaxAccountId()).thenReturn(Optional.of("A0005"));

        AccountView view = service.createAccount("k1",
                new CreateAccountRequest("Ravi Kumar", null, null, null, "Saving", 120000L)); // ₹1,200

        assertThat(view.accountId()).isEqualTo("A0006");
        assertThat(view.customerId()).isEqualTo("C006");
        assertThat(view.balancePaise()).isEqualTo(120000L);
        assertThat(view.holderName()).isEqualTo("Ravi Kumar");
        assertThat(view.replayed()).isFalse();

        ArgumentCaptor<PaymentTransaction> row = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(ledger).save(row.capture());
        assertThat(row.getValue().getChannel()).isEqualTo(PaymentTransaction.Channel.OPENING);
        assertThat(row.getValue().getDirection()).isEqualTo(PaymentTransaction.Direction.CREDIT);
        assertThat(row.getValue().getOrderId()).isNull();
        verify(idempotency).save(any(IdempotencyRecord.class));
    }

    @Test
    void opening_with_zero_balance_writes_no_ledger_row() {
        when(idempotency.findById("open:k2")).thenReturn(Optional.empty());
        when(customers.findMaxCustomerId()).thenReturn(Optional.empty());
        when(accounts.findMaxAccountId()).thenReturn(Optional.empty());

        AccountView view = service.createAccount("k2",
                new CreateAccountRequest("First Customer", null, null, null, null, 0L));

        assertThat(view.accountId()).isEqualTo("A0001");
        assertThat(view.customerId()).isEqualTo("C001");
        verify(ledger, never()).save(any());
    }

    @Test
    void create_replays_a_recorded_result_without_inserting_again() throws Exception {
        AccountView stored = new AccountView("A0006", "C006", "Ravi Kumar", 120000L, "Saving", false, java.util.List.of());
        IdempotencyRecord rec = new IdempotencyRecord("open:k1",
                AccountManagementService.hash(AccountManagementService.canonicalCreate("Ravi Kumar", 120000L, "Saving")),
                Status.SUCCESS, objectMapper.writeValueAsString(stored));
        when(idempotency.findById("open:k1")).thenReturn(Optional.of(rec));

        AccountView view = service.createAccount("k1",
                new CreateAccountRequest("Ravi Kumar", null, null, null, "Saving", 120000L));

        assertThat(view.replayed()).isTrue();
        assertThat(view.accountId()).isEqualTo("A0006");
        verify(customers, never()).save(any());
        verify(accounts, never()).save(any());
    }

    @Test
    void create_requires_an_idempotency_key() {
        assertThatThrownBy(() -> service.createAccount(" ",
                new CreateAccountRequest("Ravi", null, null, null, null, 0L)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Idempotency-Key");
    }

    @Test
    void create_rejects_a_blank_customer_name() {
        assertThatThrownBy(() -> service.createAccount("k1",
                new CreateAccountRequest("  ", null, null, null, null, 0L)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("customerName");
    }

    // ---------------------------------------------------------------- deposit

    @Test
    void deposit_adds_to_the_balance_and_writes_a_credit_row() {
        when(idempotency.findById("deposit:A0006:d1")).thenReturn(Optional.empty());
        Account a = account("A0006", "100.00");
        when(accounts.findByAccountIdForUpdate("A0006")).thenReturn(Optional.of(a));

        DepositResult r = service.deposit("A0006", "d1", 5000, "salary"); // ₹50

        assertThat(a.getBalance()).isEqualByComparingTo("150.00");
        assertThat(r.balancePaise()).isEqualTo(15000L);
        assertThat(r.replayed()).isFalse();

        ArgumentCaptor<PaymentTransaction> row = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(ledger).save(row.capture());
        assertThat(row.getValue().getChannel()).isEqualTo(PaymentTransaction.Channel.DEPOSIT);
        assertThat(row.getValue().getDirection()).isEqualTo(PaymentTransaction.Direction.CREDIT);
        assertThat(row.getValue().getNote()).isEqualTo("salary");
        verify(idempotency).save(any(IdempotencyRecord.class));
    }

    @Test
    void deposit_replays_a_recorded_result_and_never_credits_twice() throws Exception {
        DepositResult stored = new DepositResult("A0006", 15000L, "txn_x", false);
        IdempotencyRecord rec = new IdempotencyRecord("deposit:A0006:d1",
                AccountManagementService.hash(AccountManagementService.canonicalDeposit("A0006", 5000)),
                Status.SUCCESS, objectMapper.writeValueAsString(stored));
        when(idempotency.findById("deposit:A0006:d1")).thenReturn(Optional.of(rec));

        DepositResult r = service.deposit("A0006", "d1", 5000, "salary");

        assertThat(r.replayed()).isTrue();
        assertThat(r.balancePaise()).isEqualTo(15000L);
        verify(accounts, never()).findByAccountIdForUpdate(any());
        verify(ledger, never()).save(any());
    }

    @Test
    void deposit_into_a_missing_account_is_404() {
        when(idempotency.findById("deposit:A9999:d1")).thenReturn(Optional.empty());
        when(accounts.findByAccountIdForUpdate("A9999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deposit("A9999", "d1", 5000, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("no account A9999");
    }

    @Test
    void deposit_rejects_a_non_positive_amount() {
        assertThatThrownBy(() -> service.deposit("A0006", "d1", 0, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("positive");
    }

    // ---------------------------------------------------------------- withdraw

    @Test
    void overdraw_is_rejected_and_leaves_the_balance_alone() {
        when(idempotency.findById("withdraw:A0006:w1")).thenReturn(Optional.empty());
        Account a = account("A0006", "100.00");
        when(accounts.findByAccountIdForUpdate("A0006")).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.withdraw("A0006", "w1", 10001, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("insufficient funds");

        assertThat(a.getBalance()).isEqualByComparingTo("100.00");
        verify(ledger, never()).save(any());
    }

    // ---------------------------------------------------------------- id minting

    @Test
    void nextId_pads_and_increments_or_starts_at_one() {
        assertThat(AccountManagementService.nextId("C", null, 3)).isEqualTo("C001");
        assertThat(AccountManagementService.nextId("C", "C009", 3)).isEqualTo("C010");
        assertThat(AccountManagementService.nextId("A", "A0005", 4)).isEqualTo("A0006");
        assertThat(AccountManagementService.nextId("A", "A0999", 4)).isEqualTo("A1000");
    }
}
