package com.ultimatebank.web;

import com.ultimatebank.service.AccountManagementService;
import com.ultimatebank.web.AccountDtos.AccountView;
import com.ultimatebank.web.AccountDtos.CreateAccountRequest;
import com.ultimatebank.web.AccountDtos.DepositRequest;
import com.ultimatebank.web.AccountDtos.DepositResult;
import com.ultimatebank.web.AccountDtos.LedgerEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Account management for the standalone bank — create an account, deposit, read the balance
 * and ledger. Independent of any e-commerce order. The checkout debit path still runs
 * through the Kafka consumer and {@code /transactions/*}; this is the rest of a real bank.
 */
@RestController
@RequestMapping("/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountManagementService accountService;

    /** Open a new customer + account. Requires an {@code Idempotency-Key} header. */
    @PostMapping
    public ResponseEntity<AccountView> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody CreateAccountRequest body) {
        AccountView view = accountService.createAccount(idempotencyKey, body);
        return ResponseEntity.status(view.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(view);
    }

    /** Balance + holder + recent ledger. 404 if there is no such account. */
    @GetMapping("/{accountId}")
    public AccountView lookup(@PathVariable String accountId) {
        return accountService.lookup(accountId);
    }

    /** Paged ledger history, most recent first. */
    @GetMapping("/{accountId}/transactions")
    public List<LedgerEntry> transactions(@PathVariable String accountId,
                                          @RequestParam(defaultValue = "50") int limit) {
        return accountService.history(accountId, Math.min(Math.max(limit, 1), 200));
    }

    /** Take funds out. 409 if the balance is short. Requires an {@code Idempotency-Key} header. */
    @PostMapping("/{accountId}/withdraw")
    public DepositResult withdraw(
            @PathVariable String accountId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody DepositRequest body) {
        return accountService.withdraw(accountId, idempotencyKey, body.amountPaise(), body.note());
    }

    /** Add funds. Requires an {@code Idempotency-Key} header. */
    @PostMapping("/{accountId}/deposit")
    public DepositResult deposit(
            @PathVariable String accountId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody DepositRequest body) {
        return accountService.deposit(accountId, idempotencyKey, body.amountPaise(), body.note());
    }
}
