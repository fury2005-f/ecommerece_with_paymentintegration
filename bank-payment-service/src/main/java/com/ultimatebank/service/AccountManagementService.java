package com.ultimatebank.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimatebank.domain.Account;
import com.ultimatebank.domain.Customer;
import com.ultimatebank.domain.IdempotencyRecord;
import com.ultimatebank.domain.PaymentTransaction;
import com.ultimatebank.domain.PaymentTransaction.Channel;
import com.ultimatebank.domain.PaymentTransaction.Direction;
import com.ultimatebank.domain.PaymentTransaction.Status;
import com.ultimatebank.repo.AccountRepository;
import com.ultimatebank.repo.CustomerRepository;
import com.ultimatebank.repo.IdempotencyRepository;
import com.ultimatebank.repo.PaymentTransactionRepository;
import com.ultimatebank.web.AccountDtos.AccountView;
import com.ultimatebank.web.AccountDtos.CreateAccountRequest;
import com.ultimatebank.web.AccountDtos.DepositResult;
import com.ultimatebank.web.AccountDtos.LedgerEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Account-management operations for the standalone bank: open an account (customer + account
 * in one shot), deposit funds, read the balance + ledger. These are the operations that make
 * the bank a system in its own right rather than a payment executor — no e-commerce order
 * need exist.
 *
 * <p>The same guarantees as the debit path apply, extended here:
 * <ul>
 *   <li><b>One ACID transaction</b> per mutation — the {@code account.balance} change and the
 *       {@code payment_transaction} ledger row commit together.</li>
 *   <li><b>Idempotency</b> — create and deposit both require an {@code Idempotency-Key}; the
 *       key row lands in {@code payment_idempotency} in the same transaction (unique PK is the
 *       gate). A retried request re-emits the recorded response and never moves money twice.</li>
 *   <li><b>Pessimistic lock</b> — deposit takes the same {@code SELECT ... FOR UPDATE} on the
 *       account row that a debit does.</li>
 * </ul>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AccountManagementService {

    private static final int RECENT_LEDGER = 20;
    private static final int MAX_ID_ALLOC_ATTEMPTS = 5;

    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final PaymentTransactionRepository ledger;
    private final IdempotencyRepository idempotency;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager txManager;

    @Value("${bank.payment.per-txn-cap-paise:50000000}")
    private long perTxnCapPaise;

    // ------------------------------------------------------------------ create

    /**
     * Open a new customer + account. Not {@code @Transactional} itself: each id-allocation
     * attempt runs in its own transaction so a lost race on the {@code C###}/{@code A####}
     * sequence (the legacy schema has no real sequence) can be retried cleanly. The unique
     * constraints on {@code customer_id} / {@code account_id} are the concurrency gate.
     */
    public AccountView createAccount(String idempotencyKey, CreateAccountRequest req) {
        requireKey(idempotencyKey);
        String name = req == null ? null : trimToNull(req.customerName());
        if (name == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerName is required");
        }
        long openingPaise = req.openingBalancePaise() == null ? 0L : req.openingBalancePaise();
        if (openingPaise < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "openingBalancePaise cannot be negative");
        }
        if (openingPaise > perTxnCapPaise) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "openingBalancePaise " + openingPaise + " exceeds the per-transaction cap " + perTxnCapPaise);
        }

        String idKey = "open:" + idempotencyKey;
        String requestHash = hash(canonicalCreate(name, openingPaise, req.accountType()));

        AccountView replay = replayView(idKey, requestHash);
        if (replay != null) return replay;

        DataIntegrityViolationException last = null;
        for (int attempt = 1; attempt <= MAX_ID_ALLOC_ATTEMPTS; attempt++) {
            try {
                TransactionTemplate tx = new TransactionTemplate(txManager);
                return tx.execute(status -> doCreate(idKey, requestHash, name, openingPaise, req));
            } catch (DataIntegrityViolationException e) {
                last = e;
                // Either the id sequence was raced, or the idempotency key was inserted
                // concurrently. If it was the key, a replay now returns the winner's result.
                AccountView afterRace = replayView(idKey, requestHash);
                if (afterRace != null) return afterRace;
                log.warn("account-open id allocation race (attempt {}/{}) — retrying", attempt, MAX_ID_ALLOC_ATTEMPTS);
            }
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "could not allocate an account id after " + MAX_ID_ALLOC_ATTEMPTS + " attempts", last);
    }

    private AccountView doCreate(String idKey, String requestHash, String name, long openingPaise,
                                 CreateAccountRequest req) {
        String customerId = nextId("C", customers.findMaxCustomerId().orElse(null), 3);
        String accountId = nextId("A", accounts.findMaxAccountId().orElse(null), 4);

        Customer c = new Customer();
        c.setCustomerId(customerId);
        c.setCustomerName(name);
        c.setBranch(nvlOr(req.branch(), "Online"));
        c.setCity(nvlOr(req.city(), "-"));
        c.setPhone(nvlOr(req.phone(), "-"));
        customers.save(c);

        BigDecimal openingRupees = BigDecimal.valueOf(openingPaise).movePointLeft(2);
        Account a = new Account();
        a.setAccountId(accountId);
        a.setCustomerId(customerId);
        a.setBalance(openingRupees);
        a.setAccountType(nvlOr(req.accountType(), "Current"));
        accounts.save(a);

        List<LedgerEntry> recent = List.of();
        if (openingPaise > 0) {
            PaymentTransaction opening = PaymentTransaction.create(Direction.CREDIT, Status.SUCCESS,
                    Channel.OPENING, null, accountId, openingPaise, idKey, null,
                    "account opened with an initial balance");
            ledger.save(opening);
            recent = List.of(LedgerEntry.of(opening));
        }

        AccountView view = new AccountView(accountId, customerId, name, openingPaise,
                a.getAccountType(), false, recent);
        idempotency.save(new IdempotencyRecord(idKey, requestHash, Status.SUCCESS, serialize(view)));
        log.info("opened account {} for customer {} ({}) with {}p", accountId, customerId, name, openingPaise);
        return view;
    }

    // ------------------------------------------------------------------ deposit

    @Transactional
    public DepositResult deposit(String accountId, String idempotencyKey, long amountPaise, String note) {
        requireKey(idempotencyKey);
        if (amountPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountPaise must be positive");
        }
        if (amountPaise > perTxnCapPaise) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "amountPaise " + amountPaise + " exceeds the per-transaction cap " + perTxnCapPaise);
        }

        String idKey = "deposit:" + accountId + ":" + idempotencyKey;
        String requestHash = hash(canonicalDeposit(accountId, amountPaise));

        Optional<IdempotencyRecord> prior = idempotency.findById(idKey);
        if (prior.isPresent()) {
            assertSameRequest(prior.get(), requestHash, idKey);
            DepositResult stored = deserialize(prior.get().getResponseJson(), DepositResult.class);
            log.info("deposit idempotency hit for {} — re-emitting recorded result (no balance change)", idKey);
            return stored.withReplayed(true);
        }

        Account account = accounts.findByAccountIdForUpdate(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no account " + accountId));

        BigDecimal amountRupees = BigDecimal.valueOf(amountPaise).movePointLeft(2);
        account.setBalance(account.getBalance().add(amountRupees));

        PaymentTransaction credit = PaymentTransaction.create(Direction.CREDIT, Status.SUCCESS,
                Channel.DEPOSIT, null, accountId, amountPaise, idKey, null,
                trimToNull(note) == null ? "deposit" : note.trim());
        ledger.save(credit);

        DepositResult result = new DepositResult(accountId, account.balancePaise(), credit.getId(), false);
        idempotency.save(new IdempotencyRecord(idKey, requestHash, Status.SUCCESS, serialize(result)));
        log.info("deposited {}p into {} -> txn {} (balance now {}p)",
                amountPaise, accountId, credit.getId(), account.balancePaise());
        return result;
    }

    // ------------------------------------------------------------------ withdraw

    // ponytail: no auth on account endpoints (demo, localhost only). Add a PIN before any real exposure.
    @Transactional
    public DepositResult withdraw(String accountId, String idempotencyKey, long amountPaise, String note) {
        requireKey(idempotencyKey);
        if (amountPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountPaise must be positive");
        }
        if (amountPaise > perTxnCapPaise) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "amountPaise " + amountPaise + " exceeds the per-transaction cap " + perTxnCapPaise);
        }

        String idKey = "withdraw:" + accountId + ":" + idempotencyKey;
        String requestHash = hash(canonicalDeposit(accountId, amountPaise));

        Optional<IdempotencyRecord> prior = idempotency.findById(idKey);
        if (prior.isPresent()) {
            assertSameRequest(prior.get(), requestHash, idKey);
            return deserialize(prior.get().getResponseJson(), DepositResult.class).withReplayed(true);
        }

        Account account = accounts.findByAccountIdForUpdate(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no account " + accountId));
        if (account.balancePaise() < amountPaise) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "insufficient funds");
        }
        account.setBalance(account.getBalance().subtract(BigDecimal.valueOf(amountPaise).movePointLeft(2)));

        PaymentTransaction debit = PaymentTransaction.create(Direction.DEBIT, Status.SUCCESS,
                Channel.WITHDRAWAL, null, accountId, amountPaise, idKey, null,
                trimToNull(note) == null ? "withdrawal" : note.trim());
        ledger.save(debit);

        DepositResult result = new DepositResult(accountId, account.balancePaise(), debit.getId(), false);
        idempotency.save(new IdempotencyRecord(idKey, requestHash, Status.SUCCESS, serialize(result)));
        log.info("withdrew {}p from {} -> txn {}", amountPaise, accountId, debit.getId());
        return result;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public AccountView lookup(String accountId) {
        Account a = accounts.findByAccountId(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no account " + accountId));
        List<LedgerEntry> recent = ledger
                .findByAccountIdOrderByCreatedAtDesc(accountId, PageRequest.of(0, RECENT_LEDGER))
                .stream().map(LedgerEntry::of).toList();
        return new AccountView(a.getAccountId(), nvl(a.getCustomerId()), holderName(a.getCustomerId()),
                a.balancePaise(), a.getAccountType(), false, recent);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> history(String accountId, int limit) {
        if (accounts.findByAccountId(accountId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no account " + accountId);
        }
        return ledger.findByAccountIdOrderByCreatedAtDesc(accountId, PageRequest.of(0, limit))
                .stream().map(LedgerEntry::of).toList();
    }

    // ------------------------------------------------------------------ helpers

    private AccountView replayView(String idKey, String requestHash) {
        Optional<IdempotencyRecord> prior = idempotency.findById(idKey);
        if (prior.isEmpty()) return null;
        assertSameRequest(prior.get(), requestHash, idKey);
        log.info("account-open idempotency hit for {} — re-emitting recorded account", idKey);
        return deserialize(prior.get().getResponseJson(), AccountView.class).withReplayed(true);
    }

    private void assertSameRequest(IdempotencyRecord rec, String requestHash, String idKey) {
        if (!rec.getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency-Key " + idKey + " was already used with a different request body");
        }
    }

    private String holderName(String customerId) {
        if (customerId == null || customerId.isBlank()) return "";
        return customers.findByCustomerId(customerId).map(Customer::getCustomerName).orElse("");
    }

    /** {@code prefix} + zero-padded (max + 1); {@code C001} / {@code A0001} when the table is empty. */
    static String nextId(String prefix, String currentMax, int width) {
        long next = 1;
        if (currentMax != null && currentMax.length() > 1) {
            try {
                next = Long.parseLong(currentMax.substring(1).trim()) + 1;
            } catch (NumberFormatException ignored) {
                // legacy row with an unparseable id — fall back to 1 and let the unique
                // constraint bounce us into a retry
            }
        }
        return prefix + String.format("%0" + width + "d", next);
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static String nvlOr(String s, String fallback) {
        String t = trimToNull(s);
        return t == null ? fallback : t;
    }

    private String serialize(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize idempotent response", e);
        }
    }

    private <T> T deserialize(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot deserialize stored response", e);
        }
    }

    static String canonicalCreate(String name, long openingPaise, String accountType) {
        return name + "|" + openingPaise + "|" + (accountType == null ? "" : accountType);
    }

    static String canonicalDeposit(String accountId, long amountPaise) {
        return accountId + "|" + amountPaise;
    }

    static String hash(String canonical) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            return Integer.toHexString(canonical.hashCode());
        }
    }
}
