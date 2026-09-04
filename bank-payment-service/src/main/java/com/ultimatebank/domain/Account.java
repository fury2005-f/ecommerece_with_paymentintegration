package com.ultimatebank.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Maps the pre-existing {@code account} table from the bank Swing app's schema
 * ({@code bank-management-system/sql/database_setup.sql}). We only read it and mutate
 * {@code balance} — the legacy table is never ALTERed, this service only ADDs its own
 * tables.
 *
 * <p>{@code balance} is {@code DECIMAL(15,2)} in whole currency units (rupees). The wire
 * protocol is integer paise, so we convert at the boundary ({@code paise / 100}) and keep
 * the ledger itself in paise. Concurrent debits are serialised with a
 * {@code SELECT ... FOR UPDATE} row lock (see {@code AccountRepository}).
 */
@Entity
@Table(name = "account")
@Getter
@Setter
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "account_id")
    private String accountId;

    @Column(name = "customer_id")
    private String customerId;

    private BigDecimal balance;

    @Column(name = "account_type")
    private String accountType;

    public long balancePaise() {
        return balance == null ? 0L : balance.movePointRight(2).longValueExact();
    }
}
