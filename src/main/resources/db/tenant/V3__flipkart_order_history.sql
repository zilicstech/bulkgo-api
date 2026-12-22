CREATE TABLE flipkart_order_history (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL,
    flipkart_order_id varchar(80) NOT NULL,
    account_id uuid,
    account_email varchar(200),
    status varchar(40) NOT NULL,
    delivery_code varchar(12),
    placed_at timestamptz NOT NULL,
    last_checked_at timestamptz,
    status_updated_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (flipkart_order_id)
);

CREATE INDEX flipkart_order_history_placed ON flipkart_order_history (placed_at DESC);
CREATE INDEX flipkart_order_history_account ON flipkart_order_history (account_id);
