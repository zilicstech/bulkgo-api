-- One tenant schema. Flipkart and Amazon accounts are stored in their own
-- tables. marketplace_account is a view over both, so order and mail reads
-- can still address an account by its id. The 6-character account code is
-- unique across both tables.

CREATE TABLE account_code (
    code varchar(6) PRIMARY KEY,
    account_id uuid NOT NULL UNIQUE
);

CREATE TABLE google_connection (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    email varchar(200) NOT NULL,
    secret_cipher varchar(2000),
    google_sub varchar(64),
    access_token_cipher varchar(2000),
    refresh_token_cipher varchar(2000),
    token_expires_at timestamptz,
    granted_scope varchar(400),
    history_id bigint,
    watch_expires_at timestamptz,
    last_sync_at timestamptz,
    status varchar(20) NOT NULL,
    detail varchar(400),
    created_at timestamptz NOT NULL,
    checked_at timestamptz,
    UNIQUE (email)
);

CREATE UNIQUE INDEX google_connection_one_per_tenant ON google_connection (tenant_id);

CREATE TABLE google_message_seen (
    connection_id uuid NOT NULL REFERENCES google_connection(id) ON DELETE CASCADE,
    message_id varchar(64) NOT NULL,
    seen_at timestamptz NOT NULL,
    PRIMARY KEY (connection_id, message_id)
);

CREATE TABLE flipkart_account (
    id uuid PRIMARY KEY,
    account_code varchar(6) NOT NULL UNIQUE,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    label varchar(120) NOT NULL,
    login_method varchar(10) NOT NULL,
    login_id varchar(160) NOT NULL,
    mailbox_alias varchar(160),
    connection_id uuid REFERENCES google_connection(id) ON DELETE SET NULL,
    forward_address varchar(200),
    profile_key varchar(80) NOT NULL,
    health varchar(20) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    is_verified boolean NOT NULL DEFAULT false,
    last_used_at timestamptz,
    created_at timestamptz NOT NULL
);

CREATE UNIQUE INDEX flipkart_account_login ON flipkart_account (lower(login_id));

CREATE TABLE amazon_account (
    id uuid PRIMARY KEY,
    account_code varchar(6) NOT NULL UNIQUE,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    label varchar(120) NOT NULL,
    login_method varchar(10) NOT NULL,
    login_id varchar(160) NOT NULL,
    profile_key varchar(80) NOT NULL,
    health varchar(20) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    is_verified boolean NOT NULL DEFAULT false,
    secret_cipher varchar(2000),
    totp_cipher varchar(2000),
    customer_id varchar(80),
    wallet_balance numeric(12, 2) NOT NULL DEFAULT 0,
    last_used_at timestamptz,
    created_at timestamptz NOT NULL
);

CREATE INDEX amazon_account_login ON amazon_account (login_id);

CREATE VIEW marketplace_account AS
    SELECT id, account_code, tenant_id, 'FLIPKART'::varchar(20) AS marketplace,
           label, login_method, login_id, mailbox_alias, connection_id, forward_address,
           profile_key, health, active, is_verified,
           NULL::varchar(2000) AS secret_cipher, NULL::varchar(2000) AS totp_cipher,
           NULL::varchar(80) AS customer_id, 0::numeric(12, 2) AS wallet_balance,
           last_used_at, created_at
      FROM flipkart_account
    UNION ALL
    SELECT id, account_code, tenant_id, 'AMAZON'::varchar(20),
           label, login_method, login_id, NULL::varchar(160), NULL::uuid, NULL::varchar(200),
           profile_key, health, active, is_verified,
           secret_cipher, totp_cipher, customer_id, wallet_balance,
           last_used_at, created_at
      FROM amazon_account;

CREATE FUNCTION marketplace_account_write() RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        INSERT INTO account_code (code, account_id) VALUES (NEW.account_code, NEW.id);
        IF NEW.marketplace = 'FLIPKART' THEN
            INSERT INTO flipkart_account (
                id, account_code, tenant_id, label, login_method, login_id, mailbox_alias,
                connection_id, forward_address, profile_key, health, active, is_verified,
                last_used_at, created_at
            ) VALUES (
                NEW.id, NEW.account_code, NEW.tenant_id, NEW.label, NEW.login_method, NEW.login_id,
                NEW.mailbox_alias, NEW.connection_id, NEW.forward_address, NEW.profile_key,
                COALESCE(NEW.health, 'READY'), COALESCE(NEW.active, true), COALESCE(NEW.is_verified, false),
                NEW.last_used_at, COALESCE(NEW.created_at, now())
            );
        ELSIF NEW.marketplace = 'AMAZON' THEN
            INSERT INTO amazon_account (
                id, account_code, tenant_id, label, login_method, login_id, profile_key, health,
                active, is_verified, secret_cipher, totp_cipher, customer_id, wallet_balance,
                last_used_at, created_at
            ) VALUES (
                NEW.id, NEW.account_code, NEW.tenant_id, NEW.label, NEW.login_method, NEW.login_id,
                NEW.profile_key, COALESCE(NEW.health, 'READY'), COALESCE(NEW.active, true),
                COALESCE(NEW.is_verified, false), NEW.secret_cipher, NEW.totp_cipher, NEW.customer_id,
                COALESCE(NEW.wallet_balance, 0), NEW.last_used_at, COALESCE(NEW.created_at, now())
            );
        ELSE
            RAISE EXCEPTION 'Unknown marketplace %', NEW.marketplace;
        END IF;
        RETURN NEW;
    ELSIF TG_OP = 'UPDATE' THEN
        IF EXISTS (SELECT 1 FROM flipkart_account WHERE id = OLD.id) THEN
            UPDATE flipkart_account
               SET label = NEW.label,
                   login_method = NEW.login_method,
                   login_id = NEW.login_id,
                   mailbox_alias = NEW.mailbox_alias,
                   connection_id = NEW.connection_id,
                   forward_address = NEW.forward_address,
                   profile_key = NEW.profile_key,
                   health = NEW.health,
                   active = COALESCE(NEW.active, active),
                   is_verified = COALESCE(NEW.is_verified, is_verified),
                   last_used_at = NEW.last_used_at
             WHERE id = OLD.id;
        ELSE
            UPDATE amazon_account
               SET label = NEW.label,
                   login_method = NEW.login_method,
                   login_id = NEW.login_id,
                   profile_key = NEW.profile_key,
                   health = NEW.health,
                   active = COALESCE(NEW.active, active),
                   is_verified = COALESCE(NEW.is_verified, is_verified),
                   secret_cipher = NEW.secret_cipher,
                   totp_cipher = NEW.totp_cipher,
                   customer_id = NEW.customer_id,
                   wallet_balance = COALESCE(NEW.wallet_balance, wallet_balance),
                   last_used_at = NEW.last_used_at
             WHERE id = OLD.id;
        END IF;
        RETURN NEW;
    ELSIF TG_OP = 'DELETE' THEN
        IF EXISTS (SELECT 1 FROM order_job WHERE account_id = OLD.id) THEN
            RAISE EXCEPTION 'This account has orders and cannot be removed.';
        END IF;
        DELETE FROM account_address WHERE account_id = OLD.id;
        DELETE FROM flipkart_account WHERE id = OLD.id;
        DELETE FROM amazon_account WHERE id = OLD.id;
        DELETE FROM account_code WHERE account_id = OLD.id;
        RETURN OLD;
    END IF;
    RETURN NULL;
END;
$$;

CREATE TRIGGER marketplace_account_write
    INSTEAD OF INSERT OR UPDATE OR DELETE ON marketplace_account
    FOR EACH ROW EXECUTE FUNCTION marketplace_account_write();

CREATE TABLE account_address (
    id uuid PRIMARY KEY,
    account_id uuid NOT NULL,
    tenant_id varchar(6) NOT NULL,
    recipient_name varchar(120) NOT NULL,
    address_line varchar(1000) NOT NULL,
    pincode varchar(6),
    selected_on_site boolean NOT NULL DEFAULT false
);

CREATE INDEX account_address_account ON account_address (account_id);

CREATE TABLE tenant_mailbox (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    host varchar(200) NOT NULL,
    port int NOT NULL,
    username varchar(200) NOT NULL,
    secret_cipher varchar(2000) NOT NULL,
    folder varchar(80) NOT NULL,
    enabled boolean NOT NULL DEFAULT true
);

CREATE TABLE virtual_card (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    label varchar(120) NOT NULL,
    last4 varchar(4) NOT NULL,
    expiry varchar(5) NOT NULL,
    cardholder varchar(120) NOT NULL,
    pan_cipher varchar(2000) NOT NULL,
    cvv_cipher varchar(500) NOT NULL,
    pin_cipher varchar(500) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL
);

CREATE INDEX virtual_card_created ON virtual_card (created_at DESC);

CREATE TABLE order_batch (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    marketplace varchar(20) NOT NULL,
    product_url varchar(2000) NOT NULL,
    quantity int NOT NULL,
    place_order boolean NOT NULL DEFAULT false,
    status varchar(40) NOT NULL,
    created_at timestamptz NOT NULL,
    closed_at timestamptz
);

CREATE INDEX order_batch_created ON order_batch (created_at DESC);

CREATE TABLE order_job (
    id uuid PRIMARY KEY,
    batch_id uuid NOT NULL REFERENCES order_batch(id),
    tenant_id varchar(6) NOT NULL,
    account_id uuid NOT NULL,
    address_id uuid REFERENCES account_address(id),
    card_id uuid REFERENCES virtual_card(id),
    idempotency_key varchar(80) NOT NULL,
    status varchar(20) NOT NULL,
    priority int NOT NULL DEFAULT 0,
    scheduled_at timestamptz NOT NULL,
    assigned_server_id uuid,
    assigned_at timestamptz,
    lease_expires_at timestamptz,
    attempt int NOT NULL DEFAULT 0,
    external_order_id varchar(80),
    card_last4 varchar(4),
    failure_code varchar(500),
    reported_via varchar(20),
    validation boolean NOT NULL DEFAULT false,
    deadline_at timestamptz,
    finished_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (tenant_id, idempotency_key)
);

CREATE UNIQUE INDEX one_active_job_per_account ON order_job (account_id)
    WHERE status IN ('ASSIGNED', 'RUNNING');

CREATE INDEX order_job_queue ON order_job (status, priority, created_at);
CREATE INDEX order_job_batch ON order_job (batch_id);
CREATE INDEX order_job_account ON order_job (account_id, created_at DESC);
CREATE INDEX order_job_created ON order_job (created_at DESC);

CREATE TABLE order_job_step (
    id bigserial PRIMARY KEY,
    job_id uuid NOT NULL REFERENCES order_job(id),
    sequence int NOT NULL,
    outcome varchar(20) NOT NULL,
    message varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (job_id, sequence)
);

CREATE TABLE otp_message (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL,
    account_id uuid REFERENCES flipkart_account(id) ON DELETE SET NULL,
    alias varchar(160),
    code varchar(12) NOT NULL,
    received_at timestamptz NOT NULL,
    consumed_at timestamptz
);

CREATE INDEX otp_waiting ON otp_message (alias, received_at DESC) WHERE consumed_at IS NULL;

CREATE TABLE order_tracking_event (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL,
    job_id uuid,
    external_order_id varchar(80),
    event_type varchar(40) NOT NULL,
    summary varchar(500) NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX order_tracking_external ON order_tracking_event (external_order_id, occurred_at DESC);

CREATE TABLE gift_voucher (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    marketplace varchar(20) NOT NULL,
    code_cipher varchar(2000) NOT NULL,
    code_last4 varchar(4) NOT NULL,
    face_value numeric(12, 2) NOT NULL,
    remaining numeric(12, 2) NOT NULL,
    status varchar(20) NOT NULL,
    account_id uuid REFERENCES amazon_account(id) ON DELETE SET NULL,
    detail varchar(400),
    created_at timestamptz NOT NULL,
    loaded_at timestamptz
);

CREATE INDEX gift_voucher_status ON gift_voucher (status, created_at DESC);

CREATE TABLE bill_payment (
    id uuid PRIMARY KEY,
    tenant_id varchar(6) NOT NULL REFERENCES public.tenant(id),
    batch_ref varchar(40) NOT NULL,
    biller_category varchar(40) NOT NULL,
    biller_name varchar(120) NOT NULL,
    consumer_number varchar(80) NOT NULL,
    customer_name varchar(120),
    amount numeric(12, 2) NOT NULL,
    account_id uuid REFERENCES amazon_account(id) ON DELETE SET NULL,
    status varchar(20) NOT NULL,
    reference varchar(80),
    detail varchar(400),
    created_at timestamptz NOT NULL,
    run_at timestamptz,
    paid_at timestamptz
);

CREATE INDEX bill_payment_created ON bill_payment (created_at DESC);
CREATE INDEX bill_payment_batch ON bill_payment (batch_ref);
CREATE INDEX bill_payment_status ON bill_payment (status, created_at);

DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bulkorder_worker') THEN
        EXECUTE format('GRANT USAGE ON SCHEMA %I TO bulkorder_worker', current_schema());
        EXECUTE format($g$
            GRANT UPDATE (status, external_order_id, card_last4, failure_code, reported_via, finished_at, updated_at)
                ON %I.order_job TO bulkorder_worker$g$, current_schema());
        EXECUTE format('GRANT INSERT ON %I.order_job_step TO bulkorder_worker', current_schema());
        EXECUTE format('GRANT USAGE, SELECT ON SEQUENCE %I.order_job_step_id_seq TO bulkorder_worker', current_schema());
    END IF;
END;
$grants$;
