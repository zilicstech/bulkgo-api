ALTER TABLE flipkart_orders
    ADD COLUMN payment_mode varchar(16) NOT NULL DEFAULT 'CARD',
    ADD COLUMN price_min numeric(12, 2),
    ADD COLUMN price_max numeric(12, 2);

ALTER TABLE flipkart_orders_run ALTER COLUMN amount DROP NOT NULL;
