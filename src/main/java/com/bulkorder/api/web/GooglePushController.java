package com.bulkorder.api.web;

import com.bulkorder.api.mail.GmailIngestService;
import com.bulkorder.api.mail.GoogleOidc;
import com.bulkorder.api.store.PlatformStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Receives Gmail push notifications and the local sync trigger. The push
 * path returns 204 as soon as ingest is queued so Pub/Sub does not retry a
 * slow Gmail read.
 */
@RestController
public class GooglePushController {
    private static final Logger log = LoggerFactory.getLogger(GooglePushController.class);

    private final GoogleOidc oidc;
    private final PlatformStore store;
    private final GmailIngestService ingest;
    private final ObjectMapper json;
    private final Executor executor;
    private final String bootstrapSecret;

    public GooglePushController(
            GoogleOidc oidc,
            PlatformStore store,
            GmailIngestService ingest,
            ObjectMapper json,
            @Qualifier("googleIngestExecutor") Executor executor,
            @Value("${internal.bootstrap-secret}") String bootstrapSecret) {
        this.oidc = oidc;
        this.store = store;
        this.ingest = ingest;
        this.json = json;
        this.executor = executor;
        this.bootstrapSecret = bootstrapSecret;
    }

    @PostMapping("/internal/google/push")
    public ResponseEntity<Void> push(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) String body) {
        if (!oidc.accepts(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            JsonNode envelope = body == null || body.isBlank() ? json.createObjectNode() : json.readTree(body);
            String data = envelope.path("message").path("data").asText("");
            if (data.isBlank()) {
                return ResponseEntity.noContent().build();
            }
            JsonNode payload = json.readTree(new String(Base64.getDecoder().decode(data), StandardCharsets.UTF_8));
            String email = payload.path("emailAddress").asText("").trim().toLowerCase();
            PlatformStore.InboxBinding binding = store.inboxFor(email).orElse(null);
            if (binding == null) {
                log.info("Gmail push for unknown inbox {}", email);
                return ResponseEntity.noContent().build();
            }
            executor.execute(() -> ingest.ingest(binding.tenantId(), binding.connectionId()));
            return ResponseEntity.noContent().build();
        } catch (RejectedExecutionException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        } catch (IllegalArgumentException ex) {
            log.info("Gmail push payload was not readable");
            return ResponseEntity.noContent().build();
        } catch (Exception ex) {
            log.warn("Gmail push failed: {}", ex.getMessage());
            return ResponseEntity.noContent().build();
        }
    }

    @PostMapping("/internal/google/sync/{connectionId}")
    public ResponseEntity<Void> sync(
            @PathVariable UUID connectionId,
            @RequestHeader(value = "X-Bootstrap-Secret", required = false) String secret) {
        if (secret == null || !secret.equals(bootstrapSecret)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        for (String tenantId : store.tenantIds()) {
            if (store.inboxForTenant(tenantId).map(row -> connectionId.equals(row.connectionId())).orElse(false)) {
                ingest.ingest(tenantId, connectionId);
                return ResponseEntity.noContent().build();
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown connection.");
    }
}
