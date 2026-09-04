-- V2 — end-user accounts + order ownership + refund bookkeeping.
--
-- Additive. Existing rows are untouched: orders.user_id is NULL for every order placed
-- before this (and for guest checkouts after it), and refunded_paise defaults to 0.

CREATE TABLE app_user (
    id                       UUID PRIMARY KEY,
    email                    VARCHAR(255) NOT NULL UNIQUE,   -- stored lower-cased
    password_hash            VARCHAR(100) NOT NULL,          -- bcrypt
    display_name             VARCHAR(120) NOT NULL,
    default_bank_account_id  VARCHAR(64),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE orders ADD COLUMN user_id UUID REFERENCES app_user(id);
ALTER TABLE orders ADD COLUMN refunded_paise BIGINT NOT NULL DEFAULT 0 CHECK (refunded_paise >= 0);
CREATE INDEX idx_orders_user ON orders(user_id, created_at DESC);
