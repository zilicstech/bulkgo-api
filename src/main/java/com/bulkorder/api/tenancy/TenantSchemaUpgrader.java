package com.bulkorder.api.tenancy;

import com.bulkorder.api.domain.TenantRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Tenant scripts run when a business is created. This applies any newer
 * scripts to businesses that already exist.
 */
@Component
public class TenantSchemaUpgrader implements ApplicationRunner {
    private final TenantRepository tenants;
    private final TenantSchemas schemas;

    public TenantSchemaUpgrader(TenantRepository tenants, TenantSchemas schemas) {
        this.tenants = tenants;
        this.schemas = schemas;
    }

    @Override
    public void run(ApplicationArguments args) {
        tenants.findAll().forEach(tenant -> schemas.migrate(tenant.getId()));
    }
}
