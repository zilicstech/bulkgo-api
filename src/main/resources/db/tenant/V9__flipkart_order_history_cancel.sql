ALTER TABLE flipkart_order_history
    ADD COLUMN order_name varchar(120),
    ADD COLUMN username varchar(200),
    ADD COLUMN cancel_job_id uuid,
    ADD COLUMN status_before varchar(40);

UPDATE flipkart_order_history
   SET username = account_email
 WHERE username IS NULL
   AND account_email IS NOT NULL;

UPDATE flipkart_order_history h
   SET order_name = o.order_name
  FROM flipkart_orders_run r
  JOIN flipkart_orders o ON o.id = r.order_id
 WHERE r.external_order_id = h.flipkart_order_id
   AND h.order_name IS NULL
   AND o.order_name IS NOT NULL;
