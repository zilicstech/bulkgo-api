CREATE TABLE flipkart_orders (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL,
    product_url varchar(2000) NOT NULL,
    order_count int NOT NULL,
    status varchar(40) NOT NULL,
    batch_id uuid NOT NULL REFERENCES order_batch(id),
    created_by varchar(6),
    created_at timestamptz NOT NULL
);

CREATE INDEX flipkart_orders_created ON flipkart_orders (created_at DESC);
CREATE INDEX flipkart_orders_batch ON flipkart_orders (batch_id);

CREATE TABLE flipkart_orders_run (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES flipkart_orders(id),
    tenant_id varchar(6) NOT NULL,
    account_id uuid NOT NULL,
    account_email varchar(200) NOT NULL,
    card_id uuid REFERENCES virtual_card(id),
    card_last4 varchar(4) NOT NULL,
    expiry varchar(5) NOT NULL,
    amount numeric(12, 2) NOT NULL,
    status varchar(40) NOT NULL,
    otp varchar(12),
    job_id uuid REFERENCES order_job(id),
    failure_code varchar(500),
    external_order_id varchar(80),
    started_at timestamptz,
    finished_at timestamptz,
    duration_seconds bigint,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (order_id, account_id)
);

CREATE INDEX flipkart_orders_run_order ON flipkart_orders_run (order_id);
CREATE INDEX flipkart_orders_run_job ON flipkart_orders_run (job_id);
CREATE INDEX flipkart_orders_run_account ON flipkart_orders_run (account_id);
