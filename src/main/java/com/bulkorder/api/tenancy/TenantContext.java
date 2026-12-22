package com.bulkorder.api.tenancy;

/**
 * Schema chosen for the current thread. Hibernate reads it when a transaction
 * takes a connection, and the connection search path becomes that schema.
 * The schema name is the tenant id.
 */
public final class TenantContext {
    public static final String PUBLIC = "public";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static String schema(String tenantId) {
        return TenantIds.require(tenantId);
    }

    public static void use(String tenantId) {
        CURRENT.set(schema(tenantId));
    }

    public static String get() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static boolean active(String tenantId) {
        return schema(tenantId).equals(CURRENT.get());
    }
}
