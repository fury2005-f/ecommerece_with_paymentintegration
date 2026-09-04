-- V2 — account-management support.
--
-- Additive, and (like V1) touches ONLY this service's own tables. The legacy
-- `customer` / `account` tables created by bank-management-system/sql/database_setup.sql
-- are still never ALTERed — the Swing app keeps working unchanged.
--
-- Two changes to the ledger:
--   1. Deposits and account-opening credits are not tied to an order, so `order_id`
--      must allow NULL. Every existing row is a checkout payment and keeps its value.
--   2. `channel` makes each ledger row self-describing:
--        PAYMENT  — a checkout debit or its decline row (the pre-existing behaviour)
--        OPENING  — the initial balance booked when an account is created
--        DEPOSIT  — a top-up via the bank console / REST
--        REFUND   — a compensating credit for a successful debit
--      Pre-existing rows default to PAYMENT.

ALTER TABLE payment_transaction MODIFY COLUMN order_id VARCHAR(64) NULL;

ALTER TABLE payment_transaction
    ADD COLUMN channel VARCHAR(16) NOT NULL DEFAULT 'PAYMENT' AFTER direction;
