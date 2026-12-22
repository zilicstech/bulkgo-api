package com.bulkorder.api.mail;

import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.vault.SecretVault;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hands out a live Gmail access token for one connection. The hourly token is
 * refreshed when it is inside two minutes of expiry, and two concurrent
 * refreshes for the same connection wait on the same lock.
 */
@Component
public class GoogleTokens {
    private final TenantModuleStore modules;
    private final GoogleOAuthClient oauth;
    private final SecretVault vault;
    private final Map<UUID, Object> locks = new ConcurrentHashMap<>();

    public GoogleTokens(TenantModuleStore modules, GoogleOAuthClient oauth, SecretVault vault) {
        this.modules = modules;
        this.oauth = oauth;
        this.vault = vault;
    }

    public String accessToken(String tenantId, UUID connectionId) throws GoogleOAuthClient.GoogleAuthException {
        Object lock = locks.computeIfAbsent(connectionId, id -> new Object());
        synchronized (lock) {
            TenantModuleStore.GoogleTokensRow row = modules.googleTokens(tenantId, connectionId)
                    .orElseThrow(() -> new GoogleOAuthClient.GoogleAuthException("This Google account is no longer connected.", true));
            if (row.refreshCipher() == null || row.refreshCipher().isBlank()) {
                modules.markGoogleReauth(tenantId, connectionId, "This Google account needs to be connected again.");
                throw new GoogleOAuthClient.GoogleAuthException("This Google account needs to be connected again.", true);
            }
            Instant cutoff = Instant.now().plusSeconds(120);
            if (row.accessCipher() != null && !row.accessCipher().isBlank()
                    && row.expiresAt() != null && row.expiresAt().isAfter(cutoff)) {
                return vault.decrypt(row.accessCipher());
            }
            try {
                GoogleOAuthClient.TokenSet fresh = oauth.refresh(vault.decrypt(row.refreshCipher()));
                String refreshCipher = fresh.refreshToken() == null || fresh.refreshToken().isBlank()
                        ? row.refreshCipher()
                        : vault.encrypt(fresh.refreshToken());
                modules.saveGoogleTokens(
                        tenantId,
                        connectionId,
                        vault.encrypt(fresh.accessToken()),
                        refreshCipher,
                        fresh.expiresAt(),
                        fresh.scope());
                return fresh.accessToken();
            } catch (GoogleOAuthClient.GoogleAuthException ex) {
                if (ex.invalidGrant()) {
                    modules.markGoogleReauth(tenantId, connectionId, ex.getMessage());
                }
                throw ex;
            } catch (Exception ex) {
                throw new GoogleOAuthClient.GoogleAuthException("Could not refresh the Google sign in.", false);
            }
        }
    }
}
