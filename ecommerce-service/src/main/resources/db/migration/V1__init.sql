-- Ultimate E-commerce — ecommerce-service schema.
-- All monetary amounts are BIGINT paise. Timestamps are TIMESTAMPTZ.

CREATE TABLE category (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug        VARCHAR(64)  NOT NULL UNIQUE,
    name        VARCHAR(128) NOT NULL,
    description TEXT
);

CREATE TABLE product (
    sku               VARCHAR(64) PRIMARY KEY,
    name              VARCHAR(200) NOT NULL,
    description       TEXT,
    price_paise       BIGINT NOT NULL CHECK (price_paise >= 0),
    category_id       BIGINT REFERENCES category(id),
    image_url         VARCHAR(512),
    three_d_model_url VARCHAR(256),
    active            BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_product_category ON product(category_id);
CREATE INDEX idx_product_active ON product(active);

CREATE TABLE inventory (
    sku       VARCHAR(64) PRIMARY KEY REFERENCES product(sku),
    available INT NOT NULL DEFAULT 0 CHECK (available >= 0),
    reserved  INT NOT NULL DEFAULT 0 CHECK (reserved  >= 0)
);

CREATE TABLE inventory_reservation (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id   VARCHAR(64) NOT NULL,
    sku        VARCHAR(64) NOT NULL REFERENCES product(sku),
    qty        INT NOT NULL CHECK (qty > 0),
    status     VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','RELEASED','COMMITTED')),
    attempt    INT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_reservation_order ON inventory_reservation(order_id);
CREATE INDEX idx_reservation_status ON inventory_reservation(status);

CREATE TABLE orders (
    id              VARCHAR(64) PRIMARY KEY,
    customer_id     VARCHAR(64) NOT NULL,
    bank_account_id VARCHAR(64),
    status          VARCHAR(24) NOT NULL,
    total_paise     BIGINT NOT NULL CHECK (total_paise >= 0),
    currency        VARCHAR(3) NOT NULL DEFAULT 'INR',
    trace_id        VARCHAR(64),
    current_attempt INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_orders_customer ON orders(customer_id);
CREATE INDEX idx_orders_status ON orders(status);

CREATE TABLE order_item (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id   VARCHAR(64) NOT NULL REFERENCES orders(id),
    sku        VARCHAR(64) NOT NULL,
    qty        INT NOT NULL CHECK (qty > 0),
    unit_paise BIGINT NOT NULL CHECK (unit_paise >= 0)
);
CREATE INDEX idx_order_item_order ON order_item(order_id);

CREATE TABLE order_saga (
    order_id        VARCHAR(64) PRIMARY KEY REFERENCES orders(id),
    state           VARCHAR(24) NOT NULL,
    last_event      VARCHAR(48),
    payment_attempt INT NOT NULL DEFAULT 0,
    recovering_since TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    context         JSONB NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX idx_saga_state ON order_saga(state);

CREATE TABLE outbox (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    aggregate_type VARCHAR(32) NOT NULL,
    aggregate_id   VARCHAR(64) NOT NULL,
    topic          VARCHAR(64) NOT NULL,
    event_type     VARCHAR(48) NOT NULL,
    msg_key        VARCHAR(64) NOT NULL,
    payload        JSONB NOT NULL,
    headers        JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ
);
CREATE INDEX idx_outbox_unsent ON outbox(id) WHERE sent_at IS NULL;

CREATE TABLE processed_event (
    event_id     VARCHAR(64) NOT NULL,
    consumer     VARCHAR(48) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, consumer)
);

CREATE TABLE idempotency_key (
    k             VARCHAR(128) PRIMARY KEY,
    request_hash  VARCHAR(64) NOT NULL,
    response_json JSONB,
    status        VARCHAR(16) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE order_event_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id        VARCHAR(64) NOT NULL,
    direction       VARCHAR(3) NOT NULL CHECK (direction IN ('IN','OUT')),
    lane            VARCHAR(16) NOT NULL,
    event_type      VARCHAR(48) NOT NULL,
    trace_id        VARCHAR(64),
    payload_summary TEXT,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_event_log_order ON order_event_log(order_id, at);
