-- Platform control plane. Tenant ids are 6-character codes, and that code
-- is also the Postgres schema name. Accounts, orders, cards, and mail live
-- in the tenant schema, applied when a tenant is onboarded.

CREATE TABLE tenant (
    id varchar(6) PRIMARY KEY,
    name varchar(160) NOT NULL,
    created_at timestamptz NOT NULL,
    created_by varchar(6),
    is_active boolean NOT NULL DEFAULT true
);

-- Everyone signs in from this table. A tenant admin belongs to one tenant.
-- The super admin has no tenant. user_id is the 6-character id shown in the app.
CREATE TABLE app_users (
    user_id varchar(6) PRIMARY KEY,
    email varchar(160) NOT NULL,
    password_hash varchar(120) NOT NULL,
    created_at timestamptz NOT NULL,
    created_by varchar(6),
    is_active boolean NOT NULL DEFAULT true,
    user_type varchar(20) NOT NULL,
    tenant_id varchar(6) REFERENCES tenant(id),
    CONSTRAINT app_users_type CHECK (user_type IN ('SUPER_ADMIN', 'TENANT_ADMIN')),
    CONSTRAINT app_users_tenant CHECK (
        (user_type = 'SUPER_ADMIN' AND tenant_id IS NULL)
        OR (user_type = 'TENANT_ADMIN' AND tenant_id IS NOT NULL)
    )
);

CREATE UNIQUE INDEX app_users_email ON app_users (lower(email));

ALTER TABLE tenant
    ADD CONSTRAINT tenant_created_by_fkey FOREIGN KEY (created_by) REFERENCES app_users(user_id);

ALTER TABLE app_users
    ADD CONSTRAINT app_users_created_by_fkey FOREIGN KEY (created_by) REFERENCES app_users(user_id);

CREATE TABLE tenant_plan (
    tenant_id varchar(6) PRIMARY KEY REFERENCES tenant(id),
    monthly_order_quota int NOT NULL,
    default_chrome_profiles int NOT NULL DEFAULT 5,
    max_attempts int NOT NULL DEFAULT 3,
    monthly_fee numeric(12, 2) NOT NULL DEFAULT 0,
    currency char(3) NOT NULL DEFAULT 'INR'
);

CREATE TABLE tenant_rate (
    tenant_id varchar(6) NOT NULL REFERENCES tenant(id),
    marketplace varchar(20) NOT NULL,
    price_per_order numeric(12, 2) NOT NULL,
    PRIMARY KEY (tenant_id, marketplace)
);

CREATE TABLE tenant_marketplace_config (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES tenant(id),
    marketplace varchar(20) NOT NULL,
    base_url varchar(300) NOT NULL,
    enabled boolean NOT NULL,
    UNIQUE (tenant_id, marketplace)
);

CREATE TABLE marketplace (
    code varchar(20) PRIMARY KEY,
    name varchar(80) NOT NULL,
    base_url varchar(300) NOT NULL,
    active boolean NOT NULL DEFAULT true
);

INSERT INTO marketplace (code, name, base_url, active) VALUES
    ('FLIPKART', 'Flipkart', 'https://www.flipkart.com', true),
    ('AMAZON', 'Amazon', 'https://www.amazon.in', true);

CREATE TABLE execution_server (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES tenant(id),
    base_url varchar(300) NOT NULL,
    chrome_profiles int,
    total_slots int NOT NULL,
    status varchar(20) NOT NULL,
    hmac_secret varchar(200) NOT NULL,
    version varchar(40),
    chrome_healthy boolean NOT NULL DEFAULT true,
    last_seen_at timestamptz,
    idle_poll_at timestamptz
);

CREATE TABLE audit_log (
    id bigserial PRIMARY KEY,
    tenant_id varchar(6),
    actor varchar(120) NOT NULL,
    action varchar(80) NOT NULL,
    detail varchar(1000) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE INDEX audit_log_tenant_created ON audit_log (tenant_id, created_at DESC);

CREATE TABLE outbox_event (
    id bigserial PRIMARY KEY,
    batch_id uuid,
    event_type varchar(80) NOT NULL,
    payload varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL,
    published_at timestamptz
);

CREATE INDEX outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;

-- Public lookup tables for Gmail OAuth. A Pub/Sub push carries only the
-- inbox address, so the registry maps that address to a tenant without
-- scanning every tenant schema. One Google account per tenant.
CREATE TABLE google_oauth_state (
    state varchar(64) PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES tenant(id),
    actor varchar(80) NOT NULL,
    code_verifier varchar(128) NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz
);

CREATE INDEX google_oauth_state_expiry ON google_oauth_state (expires_at);

CREATE TABLE google_inbox_registry (
    email varchar(200) PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES tenant(id),
    connection_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (tenant_id)
);
