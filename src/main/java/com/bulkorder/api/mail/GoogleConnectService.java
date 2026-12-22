package com.bulkorder.api.mail;

import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.vault.SecretVault;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Runs the Sign in with Google flow for a tenant's one Flipkart inbox:
 * authorize, code exchange, watch, recheck, and disconnect.
 */
@Service
public class GoogleConnectService {
    private static final Logger log = LoggerFactory.getLogger(GoogleConnectService.class);

    private final GoogleSettings settings;
    private final GoogleOAuthClient oauth;
    private final TenantModuleStore modules;
    private final PlatformStore store;
    private final SecretVault vault;
    private final GmailIngestService ingest;

    public GoogleConnectService(
            GoogleSettings settings,
            GoogleOAuthClient oauth,
            TenantModuleStore modules,
            PlatformStore store,
            SecretVault vault,
            GmailIngestService ingest) {
        this.settings = settings;
        this.oauth = oauth;
        this.modules = modules;
        this.store = store;
        this.vault = vault;
        this.ingest = ingest;
    }

    public String authorizeUrl(String tenantId, String actor) {
        requireConfigured();
        if (modules.googleOccupied(tenantId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This tenant already has a Google account connected.");
        }
        GoogleOAuthClient.Pkce pkce = oauth.pkce();
        String state = oauth.state();
        store.saveOAuthState(state, tenantId, actor, pkce.verifier(), Instant.now().plus(Duration.ofMinutes(10)));
        return oauth.authorizeUrl(state, pkce.challenge());
    }

    public String complete(String code, String state, String error) {
        if (error != null && !error.isBlank()) {
            return ui("error", "Google sign in was cancelled.");
        }
        if (code == null || code.isBlank() || state == null || state.isBlank()) {
            return ui("error", "Google sign in did not finish.");
        }
        PlatformStore.OAuthState pending = store.consumeOAuthState(state).orElse(null);
        if (pending == null) {
            return ui("error", "This Google sign in expired. Try again from the Flipkart page.");
        }
        try {
            GoogleOAuthClient.TokenSet tokens = oauth.exchange(code, pending.codeVerifier());
            GoogleOAuthClient.Profile profile = oauth.profile(tokens.accessToken());
            PlatformStore.InboxBinding taken = store.inboxFor(profile.email()).orElse(null);
            if (taken != null && !pending.tenantId().equals(taken.tenantId())) {
                return ui("error", "That Google account is already connected to another tenant.");
            }
            UUID connectionId = modules.saveOAuthConnection(pending.tenantId(), new TenantModuleStore.OAuthGrant(
                    profile.email(),
                    profile.sub(),
                    vault.encrypt(tokens.accessToken()),
                    vault.encrypt(tokens.refreshToken()),
                    tokens.expiresAt(),
                    tokens.scope()));
            if (store.bindInbox(profile.email(), pending.tenantId(), connectionId).isEmpty()) {
                return ui("error", "That Google account is already connected to another tenant.");
            }
            armWatch(pending.tenantId(), connectionId);
            ingest.ingest(pending.tenantId(), connectionId);
            store.audit(pending.tenantId(), pending.actor(), "GOOGLE_CONNECTED", profile.email());
            return ui("connected", null);
        } catch (GoogleOAuthClient.GoogleAuthException ex) {
            log.info("Google OAuth failed for tenant {}: {}", pending.tenantId(), ex.getMessage());
            return ui("error", ex.getMessage());
        } catch (Exception ex) {
            log.warn("Google OAuth failed for tenant {}: {}", pending.tenantId(), ex.getMessage());
            return ui("error", "Could not finish Google sign in.");
        }
    }

    public void recheck(String tenantId, UUID connectionId) {
        if (modules.googleTokens(tenantId, connectionId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown connection.");
        }
        modules.finishGoogle(tenantId, connectionId, "CHECKING", "Refreshing this Google account.");
        armWatch(tenantId, connectionId);
        ingest.ingest(tenantId, connectionId);
    }

    public void disconnect(String tenantId, UUID connectionId, String actor) {
        TenantModuleStore.GoogleTokensRow tokens = modules.googleTokens(tenantId, connectionId).orElse(null);
        if (tokens == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown connection.");
        }
        ingest.stopWatch(tenantId, connectionId);
        if (tokens.refreshCipher() != null && !tokens.refreshCipher().isBlank()) {
            oauth.revoke(vault.decrypt(tokens.refreshCipher()));
        }
        store.unbindInbox(tenantId, connectionId);
        if (!modules.deleteGoogle(tenantId, connectionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown connection.");
        }
        if (tokens.email() != null && !tokens.email().isBlank()) {
            store.removeMailbox(tenantId, tokens.email());
        }
        store.audit(tenantId, actor == null || actor.isBlank() ? "tenant" : actor, "GOOGLE_DISCONNECTED", tokens.email() == null ? connectionId.toString() : tokens.email());
    }

    public void armWatch(String tenantId, UUID connectionId) {
        try {
            GmailClient.WatchResult watch = ingest.startWatch(tenantId, connectionId);
            modules.saveWatch(tenantId, connectionId, watch.historyId(), watch.expiresAt(),
                    "Connected. Flipkart codes are read from this inbox.");
        } catch (GoogleOAuthClient.GoogleAuthException ex) {
            if (ex.invalidGrant()) {
                modules.markGoogleReauth(tenantId, connectionId, ex.getMessage());
            } else {
                modules.finishGoogle(tenantId, connectionId, "FAILED", ex.getMessage());
            }
        } catch (Exception ex) {
            modules.finishGoogle(tenantId, connectionId, "FAILED", "Could not start reading this inbox.");
            log.warn("Gmail watch failed for tenant {}: {}", tenantId, ex.getMessage());
        }
    }

    public String uiRedirect(String status, String reason) {
        return ui(status, reason);
    }

    private void requireConfigured() {
        if (!settings.configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign in is not configured on this server.");
        }
    }

    private String ui(String status, String reason) {
        String origin = settings.getUiOrigin();
        if (origin.isBlank()) {
            origin = "http://localhost:3001";
        }
        String url = origin + "/tenant/google?google=" + status;
        if (reason != null && !reason.isBlank()) {
            url += "&reason=" + java.net.URLEncoder.encode(reason, java.nio.charset.StandardCharsets.UTF_8);
        }
        return url;
    }
}
