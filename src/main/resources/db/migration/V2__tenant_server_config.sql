-- One bulk-order runner per tenant. The API calls this base URL for that tenant's runs.
CREATE TABLE tenant_server_config (
    tenant_id varchar(6) PRIMARY KEY REFERENCES tenant(id),
    base_url varchar(300) NOT NULL,
    updated_at timestamptz NOT NULL
);

INSERT INTO tenant_server_config (tenant_id, base_url, updated_at)
SELECT id, 'http://localhost:8090', now()
FROM tenant;
