package com.bulkorder.api.tenancy;

import org.hibernate.cfg.AvailableSettings;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TenantJpa {
    @Bean
    HibernatePropertiesCustomizer tenantSelection(SchemaTenantConnectionProvider connections, TenantIdentifierResolver tenants) {
        return properties -> {
            properties.put(AvailableSettings.MULTI_TENANT_CONNECTION_PROVIDER, connections);
            properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, tenants);
        };
    }
}
