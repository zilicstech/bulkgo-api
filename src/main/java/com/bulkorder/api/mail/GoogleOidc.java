package com.bulkorder.api.mail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Checks the OIDC bearer that Cloud Pub/Sub attaches to a push. Local
 * development leaves the audience blank and skips this check; production
 * must set {@code bulkorder.google.push-audience}.
 */
@Component
public class GoogleOidc {
    private static final Logger log = LoggerFactory.getLogger(GoogleOidc.class);
    private static final String JWKS = "https://www.googleapis.com/oauth2/v3/certs";
    private static final String ISSUER = "https://accounts.google.com";

    private final GoogleSettings settings;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final Map<String, PublicKey> keys = new ConcurrentHashMap<>();
    private volatile Instant keysExpireAt = Instant.EPOCH;

    public GoogleOidc(GoogleSettings settings, ObjectMapper json) {
        this.settings = settings;
        this.json = json;
    }

    public boolean accepts(String authorization) {
        if (!settings.pushConfigured()) {
            return true;
        }
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return false;
        }
        String token = authorization.substring(7).trim();
        try {
            refreshKeys();
            Claims claims = Jwts.parser()
                    .keyLocator(header -> keys.get(String.valueOf(header.get("kid"))))
                    .requireIssuer(ISSUER)
                    .requireAudience(settings.getPushAudience())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String email = claims.get("email", String.class);
            if (!settings.getPushServiceAccount().isBlank()
                    && (email == null || !settings.getPushServiceAccount().equalsIgnoreCase(email))) {
                log.info("Pub/Sub push signed by unexpected service account");
                return false;
            }
            return true;
        } catch (Exception ex) {
            log.info("Pub/Sub push OIDC rejected: {}", ex.getMessage());
            return false;
        }
    }

    private void refreshKeys() throws Exception {
        if (Instant.now().isBefore(keysExpireAt) && !keys.isEmpty()) {
            return;
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(JWKS))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Could not load Google signing keys.");
        }
        JsonNode certs = json.readTree(response.body()).path("keys");
        Map<String, PublicKey> next = new ConcurrentHashMap<>();
        KeyFactory factory = KeyFactory.getInstance("RSA");
        for (JsonNode key : certs) {
            byte[] modulus = Base64.getUrlDecoder().decode(key.path("n").asText());
            byte[] exponent = Base64.getUrlDecoder().decode(key.path("e").asText());
            PublicKey publicKey = factory.generatePublic(new RSAPublicKeySpec(
                    new BigInteger(1, modulus), new BigInteger(1, exponent)));
            next.put(key.path("kid").asText(), publicKey);
        }
        keys.clear();
        keys.putAll(next);
        keysExpireAt = Instant.now().plus(Duration.ofHours(1));
    }
}
