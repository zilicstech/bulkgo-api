package com.bulkorder.api.web;

import com.bulkorder.api.domain.AppUserEntity;
import com.bulkorder.api.security.JwtService;
import com.bulkorder.api.store.PlatformStore;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class AuthController {
    private final PlatformStore store;
    private final PasswordEncoder passwords;
    private final JwtService jwt;

    public AuthController(PlatformStore store, PasswordEncoder passwords, JwtService jwt) {
        this.store = store;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @PostMapping("/api/auth/login")
    public Map<String, String> login(@RequestBody Map<String, String> body) {
        String email = text(body.get("email"));
        if (email.isBlank()) {
            email = text(body.get("username"));
        }
        String password = text(body.get("password"));
        AppUserEntity user = store.userByEmail(email)
                .filter(row -> row.isActive() && passwords.matches(password, row.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown email or password."));
        if (user.getTenantId() != null && !store.tenantActive(user.getTenantId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account is suspended.");
        }
        String token = jwt.issue(user.getUserId(), user.getUserType(), user.getTenantId());
        return Map.of("token", token, "role", user.getUserType());
    }

    @GetMapping("/api/auth/me")
    public Map<String, Object> me() {
        JwtService.Caller caller = (JwtService.Caller) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        AppUserEntity user = store.userById(caller.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This sign-in is no longer valid."));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", user.getUserId());
        row.put("email", user.getEmail());
        row.put("role", user.getUserType());
        row.put("is_active", user.isActive());
        row.put("tenant_id", user.getTenantId());
        row.put("tenant_name", user.getTenantId() == null ? null : store.tenantName(user.getTenantId()).orElse(null));
        row.put("amazon", user.getTenantId() != null && store.moduleEnabled(user.getTenantId(), "AMAZON"));
        row.put("flipkart", user.getTenantId() != null && store.moduleEnabled(user.getTenantId(), "FLIPKART"));
        return row;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }
}
