package com.bulkorder.api.tenancy;

import org.flywaydb.core.Flyway;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.regex.Pattern;

/**
 * Applies the tenant Flyway scripts to one schema. Platform scripts never
 * create these tables, so each tenant's orders stay in their own schema.
 */
@Component
public class TenantSchemas {
    private static final Pattern NAME = Pattern.compile("[A-Z][A-Z0-9]{5}");

    private final DataSource dataSource;

    public TenantSchemas(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void migrate(String schema) {
        if (schema == null || !NAME.matcher(schema).matches()) {
            throw new IllegalArgumentException("Refusing to migrate schema " + schema);
        }
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .createSchemas(true)
                .locations("classpath:db/tenant")
                .table("flyway_schema_history")
                .load()
                .migrate();
    }
}
