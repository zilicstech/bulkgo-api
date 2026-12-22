ALTER TABLE flipkart_orders ADD COLUMN deleted_at timestamptz;
ALTER TABLE flipkart_orders_run ADD COLUMN deleted_at timestamptz;

CREATE INDEX flipkart_orders_active ON flipkart_orders (created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX flipkart_orders_run_active ON flipkart_orders_run (order_id) WHERE deleted_at IS NULL;
