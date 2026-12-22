package com.bulkorder.api.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Refuses to start when a required secret is missing. The production profile
 * also rejects the local development values and a localhost database or origin.
 */
@Component
public class SecretGuard {
    private static final String LOCAL_JWT = "bulk-order-local-jwt-secret-change-me-0123456789";
    private static final String LOCAL_BOOTSTRAP = "local-dev-secret";
    private static final String LOCAL_ADMIN = "admin123";
    private static final String LOCAL_VAULT = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    public SecretGuard(
            @Value("${portal.jwt.secret:}") String jwtSecret,
            @Value("${portal.admin.password:}") String adminPassword,
            @Value("${internal.bootstrap-secret:}") String bootstrapSecret,
            @Value("${card.vault-key:}") String vaultKey,
            @Value("${bulkorder.cors.origins:}") String corsOrigins,
            @Value("${spring.datasource.url:}") String datasourceUrl,
            @Value("${spring.datasource.password:}") String datasourcePassword,
            @Value("${bulkorder.google.client-id:}") String googleClientId,
            @Value("${bulkorder.google.redirect-uri:}") String googleRedirect,
            @Value("${bulkorder.google.ui-origin:}") String googleUiOrigin,
            @Value("${bulkorder.require-strong-secrets:false}") boolean requireStrong) {
        require(jwtSecret, "PORTAL_JWT_SECRET");
        require(adminPassword, "PORTAL_ADMIN_PASSWORD");
        require(bootstrapSecret, "INTERNAL_BOOTSTRAP_SECRET");
        require(vaultKey, "CARD_VAULT_KEY");
        require(corsOrigins, "BULKORDER_CORS_ORIGINS");
        if (jwtSecret.length() < 32) {
            throw new IllegalStateException("PORTAL_JWT_SECRET must be at least 32 characters.");
        }
        if (!requireStrong) {
            return;
        }
        rejectKnown(jwtSecret, LOCAL_JWT, "PORTAL_JWT_SECRET");
        rejectKnown(bootstrapSecret, LOCAL_BOOTSTRAP, "INTERNAL_BOOTSTRAP_SECRET");
        rejectKnown(adminPassword, LOCAL_ADMIN, "PORTAL_ADMIN_PASSWORD");
        rejectKnown(vaultKey, LOCAL_VAULT, "CARD_VAULT_KEY");
        if (adminPassword.length() < 12) {
            throw new IllegalStateException("PORTAL_ADMIN_PASSWORD must be at least 12 characters in production.");
        }
        if (bootstrapSecret.length() < 24) {
            throw new IllegalStateException("INTERNAL_BOOTSTRAP_SECRET must be at least 24 characters in production.");
        }
        rejectLocal(datasourceUrl, "SPRING_DATASOURCE_URL");
        require(datasourcePassword, "SPRING_DATASOURCE_PASSWORD");
        if (!datasourceUrl.toLowerCase().contains("sslmode=require")) {
            throw new IllegalStateException("SPRING_DATASOURCE_URL must include sslmode=require in production.");
        }
        rejectLocal(corsOrigins, "BULKORDER_CORS_ORIGINS");
        if (!googleClientId.isBlank()) {
            rejectLocal(googleRedirect, "BULKORDER_GOOGLE_REDIRECT_URI");
            rejectLocal(googleUiOrigin, "BULKORDER_GOOGLE_UI_ORIGIN");
            if (!googleRedirect.startsWith("https://")) {
                throw new IllegalStateException("BULKORDER_GOOGLE_REDIRECT_URI must be an https address in production.");
            }
        }
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be set.");
        }
    }

    private static void rejectKnown(String value, String known, String name) {
        if (known.equals(value)) {
            throw new IllegalStateException(name + " is still the local development value.");
        }
    }

    private static void rejectLocal(String value, String name) {
        String lower = value.toLowerCase();
        if (lower.contains("localhost") || lower.contains("127.0.0.1")) {
            throw new IllegalStateException(name + " must not use localhost in production.");
        }
    }
}
