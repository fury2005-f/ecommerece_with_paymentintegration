-- Additive only. This service NEVER alters the legacy `customer` / `account` tables
-- created by bank-management-system/sql/database_setup.sql — it only adds its own.
-- Flyway is configured with baseline-on-migrate + baseline-version=0, so it baselines
-- the pre-existing legacy schema at 0 and applies this as version 1.

CREATE TABLE IF NOT EXISTS payment_transaction (
    id              VARCHAR(40)  NOT NULL PRIMARY KEY,
    account_id      VARCHAR(25),
    order_id        VARCHAR(64)  NOT NULL,
    direction       ENUM('DEBIT','CREDIT')       NOT NULL,
    amount_paise    BIGINT       NOT NULL,
    status          ENUM('SUCCESS','FAILED')     NOT NULL,
    reason_code     VARCHAR(40),
    idempotency_key VARCHAR(90)  NOT NULL,
    note            VARCHAR(255) NOT NULL DEFAULT '',
    created_at      DATETIME(3)  NOT NULL,
    KEY idx_txn_order (order_id),
    KEY idx_txn_account (account_id),
    KEY idx_txn_idem (idempotency_key)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS payment_idempotency (
    id_key        VARCHAR(90)   NOT NULL PRIMARY KEY,
    request_hash  VARCHAR(64)   NOT NULL,
    outcome       ENUM('SUCCESS','FAILED') NOT NULL,
    response_json VARCHAR(4000) NOT NULL,
    created_at    DATETIME(3)   NOT NULL
) ENGINE=InnoDB;
