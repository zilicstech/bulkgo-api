package com.bulkorder.api.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtService {
    private final SecretKey key;
    private final long ttlHours;

    public JwtService(
            @Value("${portal.jwt.secret}") String secret,
            @Value("${portal.jwt.ttl-hours:12}") long ttlHours) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("portal.jwt.secret must be at least 32 characters.");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.ttlHours = ttlHours;
    }

    public String issue(String userId, String role, String tenantId) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(userId)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlHours * 3600)));
        if (tenantId != null) {
            builder.claim("tenantId", tenantId);
        }
        return builder.signWith(key).compact();
    }

    public Caller parse(String token) {
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        return new Caller(
                claims.getSubject(),
                claims.get("role", String.class),
                claims.get("tenantId", String.class));
    }

    public record Caller(String userId, String role, String tenantId) {
        public boolean admin() {
            return "SUPER_ADMIN".equals(role);
        }
    }
}
