package com.ultimatebank.web;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Demo/QA fixture helper — <b>additive</b>, not the primary path. Real accounts are created
 * via {@code POST /accounts} (or the bank console at {@code /console}); checkout takes a real
 * account number. This just guarantees two deterministic accounts the QA harness and the
 * "force a failure" walkthrough rely on, regardless of what {@code sample_data.sql} loaded:
 *
 * <ul>
 *   <li>{@code A0001} = ₹50,000 — funded, the happy-path account</li>
 *   <li>{@code A0002} = ₹150 — deliberately under-funded, the failure→recovery account</li>
 * </ul>
 */
@RestController
@RequestMapping("/dev")
@RequiredArgsConstructor
@Slf4j
public class DevController {

    private final JdbcTemplate jdbc;

    private record DemoAccount(String customerId, String name, String accountId, String balanceRupees) {}

    private static final List<DemoAccount> DEMO = List.of(
            new DemoAccount("C001", "Demo One", "A0001", "50000.00"),
            new DemoAccount("C002", "Demo Two", "A0002", "150.00")
    );

    @PostMapping("/seed")
    @Transactional
    public Map<String, Object> seed() {
        for (DemoAccount d : DEMO) {
            jdbc.update("""
                    INSERT INTO customer (customer_id, customer_name, branch, city, phone)
                    VALUES (?, ?, 'Demo Branch', 'Demo City', '000')
                    ON DUPLICATE KEY UPDATE customer_name = VALUES(customer_name)
                    """, d.customerId(), d.name());
            jdbc.update("""
                    INSERT INTO account (account_id, customer_id, balance, account_type)
                    VALUES (?, ?, ?, 'Current')
                    ON DUPLICATE KEY UPDATE balance = VALUES(balance), customer_id = VALUES(customer_id)
                    """, d.accountId(), d.customerId(), d.balanceRupees());
            log.info("seeded account {} = ₹{}", d.accountId(), d.balanceRupees());
        }
        return Map.of("status", "ok", "accounts", DEMO.stream()
                .map(d -> Map.of("accountId", d.accountId(), "balanceRupees", d.balanceRupees())).toList());
    }

    /** Top an account up to at least {@code minRupees} — used by tests that need a funded state. */
    @PostMapping("/accounts/fund")
    @Transactional
    public Map<String, Object> fund(@org.springframework.web.bind.annotation.RequestParam String accountId,
                                    @org.springframework.web.bind.annotation.RequestParam(defaultValue = "50000") String minRupees) {
        int rows = jdbc.update(
                "UPDATE account SET balance = GREATEST(balance, ?) WHERE account_id = ?", minRupees, accountId);
        return Map.of("status", rows > 0 ? "ok" : "not_found", "accountId", accountId, "minRupees", minRupees);
    }
}
