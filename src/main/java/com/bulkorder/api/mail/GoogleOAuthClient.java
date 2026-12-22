package com.bulkorder.api.mail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Talks to Google's OAuth endpoints with PKCE. The authorization URL is built
 * here; the code exchange, refresh, and revoke live here too so the rest of
 * the mail stack never sees a raw HTTP form.
 */
@Component
public class GoogleOAuthClient {
    static final String SCOPE = "openid email https://www.googleapis.com/auth/gmail.readonly";
    private static final String AUTH = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN = "https://oauth2.googleapis.com/token";
    private static final String REVOKE = "https://oauth2.googleapis.com/revoke";
    private static final String USERINFO = "https://openidconnect.googleapis.com/v1/userinfo";

    private final GoogleSettings settings;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final SecureRandom random = new SecureRandom();

    public GoogleOAuthClient(GoogleSettings settings, ObjectMapper json) {
        this.settings = settings;
        this.json = json;
    }

    public Pkce pkce() {
        byte[] verifierBytes = new byte[32];
        random.nextBytes(verifierBytes);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes);
        return new Pkce(verifier, challenge(verifier));
    }

    public String state() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String authorizeUrl(String state, String challenge) {
        return AUTH
                + "?client_id=" + enc(settings.getClientId())
                + "&redirect_uri=" + enc(settings.getRedirectUri())
                + "&response_type=code"
                + "&scope=" + enc(SCOPE)
                + "&access_type=offline"
                + "&prompt=consent"
                + "&include_granted_scopes=false"
                + "&state=" + enc(state)
                + "&code_challenge=" + enc(challenge)
                + "&code_challenge_method=S256";
    }

    public TokenSet exchange(String code, String verifier) throws Exception {
        String body = "grant_type=authorization_code"
                + "&code=" + enc(code)
                + "&client_id=" + enc(settings.getClientId())
                + "&client_secret=" + enc(settings.getClientSecret())
                + "&redirect_uri=" + enc(settings.getRedirectUri())
                + "&code_verifier=" + enc(verifier);
        return tokens(postForm(TOKEN, body), true);
    }

    public TokenSet refresh(String refreshToken) throws Exception {
        String body = "grant_type=refresh_token"
                + "&refresh_token=" + enc(refreshToken)
                + "&client_id=" + enc(settings.getClientId())
                + "&client_secret=" + enc(settings.getClientSecret());
        return tokens(postForm(TOKEN, body), false);
    }

    public Profile profile(String accessToken) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(USERINFO))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new GoogleAuthException("Could not read the Google account that just signed in.", false);
        }
        JsonNode node = json.readTree(response.body());
        String email = node.path("email").asText("").trim().toLowerCase();
        if (email.isBlank()) {
            throw new GoogleAuthException("Google did not return an email address for this sign in.", false);
        }
        return new Profile(email, node.path("sub").asText(""));
    }

    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            postForm(REVOKE, "token=" + enc(token));
        } catch (Exception ignored) {
            // The grant may already be gone.
        }
    }

    private TokenSet tokens(JsonNode node, boolean requireRefresh) throws Exception {
        String access = node.path("access_token").asText("");
        if (access.isBlank()) {
            throw new GoogleAuthException("Google did not return an access token.", false);
        }
        String refresh = node.path("refresh_token").asText("");
        if (requireRefresh && refresh.isBlank()) {
            throw new GoogleAuthException("Google did not return a refresh token. Sign in again and accept the permission screen.", false);
        }
        int seconds = node.path("expires_in").asInt(3600);
        Instant expires = Instant.now().plusSeconds(Math.max(60, seconds));
        return new TokenSet(access, refresh, expires, node.path("scope").asText(SCOPE));
    }

    private JsonNode postForm(String url, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode node = response.body() == null || response.body().isBlank()
                ? json.createObjectNode()
                : json.readTree(response.body());
        if (response.statusCode() >= 400) {
            String error = node.path("error").asText("");
            boolean invalidGrant = "invalid_grant".equals(error);
            throw new GoogleAuthException(
                    invalidGrant
                            ? "Google no longer accepts this sign in. The tenant needs to connect the Google account again."
                            : "Google refused this sign in.",
                    invalidGrant);
        }
        return node;
    }

    static String challenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not build the Google sign-in challenge.", ex);
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    public record Pkce(String verifier, String challenge) {
    }

    public record TokenSet(String accessToken, String refreshToken, Instant expiresAt, String scope) {
    }

    public record Profile(String email, String sub) {
    }

    public static final class GoogleAuthException extends Exception {
        private final boolean invalidGrant;

        public GoogleAuthException(String message, boolean invalidGrant) {
            super(message);
            this.invalidGrant = invalidGrant;
        }

        public boolean invalidGrant() {
            return invalidGrant;
        }
    }
}
