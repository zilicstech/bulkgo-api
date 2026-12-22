package com.bulkorder.api.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleOAuthClientTest {
    @Test
    void buildsAPkceAuthorizeUrl() {
        GoogleSettings settings = new GoogleSettings();
        settings.setClientId("client-1");
        settings.setClientSecret("secret");
        settings.setRedirectUri("http://localhost:8080/api/flipkart/google/callback");
        GoogleOAuthClient oauth = new GoogleOAuthClient(settings, new ObjectMapper());
        GoogleOAuthClient.Pkce pkce = oauth.pkce();
        String url = oauth.authorizeUrl("abc", pkce.challenge());
        assertTrue(url.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"));
        assertTrue(url.contains("access_type=offline"));
        assertTrue(url.contains("prompt=consent"));
        assertTrue(url.contains("code_challenge_method=S256"));
        assertEquals(pkce.challenge(), GoogleOAuthClient.challenge(pkce.verifier()));
    }
}
