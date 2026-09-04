package com.ultimatebank.web;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ultimatebank.domain.PaymentTransaction;

import java.util.List;

/** Request/response shapes for the account-management REST surface + bank console. */
public final class AccountDtos {
    private AccountDtos() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateAccountRequest(
            String customerName,
            String phone,
            String city,
            String branch,
            String accountType,
            Long openingBalancePaise
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DepositRequest(
            long amountPaise,
            String note
    ) {}

    public record LedgerEntry(
            String id,
            String direction,
            String channel,
            long amountPaise,
            String status,
            String reasonCode,
            String orderId,
            String note,
            String createdAt
    ) {
        public static LedgerEntry of(PaymentTransaction t) {
            return new LedgerEntry(
                    t.getId(),
                    t.getDirection() == null ? null : t.getDirection().name(),
                    t.getChannel(),
                    t.getAmountPaise(),
                    t.getStatus() == null ? null : t.getStatus().name(),
                    t.getReasonCode(),
                    t.getOrderId(),
                    t.getNote(),
                    t.getCreatedAt() == null ? null : t.getCreatedAt().toString());
        }
    }

    /**
     * Account view returned by create + lookup. {@code balancePaise} and {@code recentLedger}
     * field names are part of the contract the QA harness and the storefront preview read.
     */
    public record AccountView(
            String accountId,
            String customerId,
            String holderName,
            long balancePaise,
            String accountType,
            boolean replayed,
            List<LedgerEntry> recentLedger
    ) {
        public AccountView withReplayed(boolean r) {
            return new AccountView(accountId, customerId, holderName, balancePaise, accountType, r, recentLedger);
        }
    }

    public record DepositResult(
            String accountId,
            long balancePaise,
            String transactionId,
            boolean replayed
    ) {
        public DepositResult withReplayed(boolean r) {
            return new DepositResult(accountId, balancePaise, transactionId, r);
        }
    }
}
