# Database migrations

A new database starts empty. Flyway applies every script in order. Hibernate does not create tables.

## Public schema

Spring Boot runs these on startup, from `db/migration`:

1. `V1__platform.sql` creates the control-plane tables and the Flipkart and Amazon marketplace rows.
2. `V2__tenant_server_config.sql` creates `tenant_server_config`.

## Tenant schema

Each tenant id is also a Postgres schema. `TenantSchemas` applies `db/tenant` when the tenant is created, and again on API startup for tenants that already exist:

1. `V1__tenant.sql`
2. `V2__flipkart_orders.sql`
3. `V3__flipkart_order_history.sql`
4. `V4__flipkart_order_name.sql`
5. `V5__flipkart_charged_amount.sql`
6. `V6__flipkart_account_last_used.sql`
7. `V7__flipkart_order_soft_delete.sql`
8. `V8__flipkart_order_payment.sql`
9. `V9__flipkart_order_history_cancel.sql`

Do not edit a script that has already been applied. Add the next version instead.
