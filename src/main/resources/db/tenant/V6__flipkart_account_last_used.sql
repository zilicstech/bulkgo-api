UPDATE marketplace_account AS account
SET last_used_at = latest.used_at
FROM (
    SELECT account_id, MAX(COALESCE(started_at, created_at)) AS used_at
    FROM flipkart_orders_run
    GROUP BY account_id
) AS latest
WHERE account.id = latest.account_id
  AND latest.used_at IS NOT NULL
  AND (account.last_used_at IS NULL OR account.last_used_at < latest.used_at);
