package com.bulkorder.api;

import com.bulkorder.api.domain.ExecutionServerRepository;
import com.bulkorder.api.domain.OrderJobRepository;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.tenancy.TenantContext;
import com.bulkorder.api.wire.HmacTokens;
import com.bulkorder.api.wire.Wire;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.task.scheduling.enabled=false",
        "bulkorder.google.client-id=",
        "bulkorder.google.client-secret="
})
@AutoConfigureMockMvc
class DeskFlowTest {
    private String tenantId;

    @BeforeEach
    void isolateTenant() throws Exception {
        tenantId = ensureTenant();
        TenantContext.use(tenantId);
        try {
            jobs.cancelQueued();
        } finally {
            TenantContext.clear();
        }
        servers.markOffline(tenantId, Instant.now().minus(1, ChronoUnit.HOURS));
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    OrderJobRepository jobs;
    @Autowired
    ExecutionServerRepository servers;
    @Autowired
    PlatformStore store;

    @Test
    void prometheusIsExposed() throws Exception {
        mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_")));
    }

    @Test
    void oneAccountCannotBeClaimedByTwoServers() throws Exception {
        String token = token("flow@example.com", "flow1234");
        String account = mvc.perform(post("/api/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "label", "Desk",
                                "marketplace", "FLIPKART",
                                "loginMethod", "EMAIL",
                                "loginId", "buyer-" + UUID.randomUUID() + "@example.com"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String accountId = json.readTree(account).get("id").asText();
        mvc.perform(post("/api/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "marketplace", "FLIPKART",
                                "productUrl", "https://www.flipkart.com/item",
                                "quantity", 1,
                                "placeOrder", false,
                                "validation", false,
                                "accountIds", List.of(accountId, accountId)))))
                .andExpect(status().isOk());

        int claimed = jobs(register(UUID.randomUUID(), "http://127.0.0.1:9"))
                + jobs(register(UUID.randomUUID(), "http://127.0.0.1:9"));
        assertEquals(1, claimed);
    }

    @Test
    void googleAuthorizeSaysWhenTheServerIsNotConfigured() throws Exception {
        String token = token("flow@example.com", "flow1234");
        mvc.perform(get("/api/flipkart/google/authorize")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void googleCallbackIsReachableWithoutAJwt() throws Exception {
        mvc.perform(get("/api/flipkart/google/callback"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/tenant/google?google=error")));
    }

    @Test
    void localGoogleSyncNeedsTheBootstrapSecret() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(post("/internal/google/sync/" + id))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/google/sync/" + id)
                        .header("X-Bootstrap-Secret", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/google/sync/" + id)
                        .header("X-Bootstrap-Secret", "local-dev-secret"))
                .andExpect(status().isNotFound());
    }

    @Test
    void workerLongPollReadsAnIngestedFlipkartCode() throws Exception {
        String token = token("flow@example.com", "flow1234");
        String account = mvc.perform(post("/api/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "label", "Otp",
                                "marketplace", "FLIPKART",
                                "loginMethod", "EMAIL",
                                "loginId", "otp-" + UUID.randomUUID() + "@example.com"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        UUID accountId = UUID.fromString(json.readTree(account).get("id").asText());
        store.insertOtp(tenantId, accountId, "otp@example.com", "482193");
        UUID serverId = UUID.randomUUID();
        register(serverId, "http://127.0.0.1:9");
        long requestedAt = Instant.now().minusSeconds(5).toEpochMilli();
        String query = "accountId=" + accountId + "&requestedAt=" + requestedAt;
        mvc.perform(get("/internal/otp?" + query)
                        .header("X-Server-Id", serverId.toString())
                        .header("X-Signature", HmacTokens.sign("local-dev-secret", query.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("482193"));
    }

    private String ensureTenant() throws Exception {
        String admin = token("admin", "admin123");
        String listed = mvc.perform(get("/api/admin/tenants")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var rows = json.readTree(listed);
        String id = null;
        for (var row : rows) {
            if ("Flow Check".equals(row.path("name").asText())) {
                id = row.path("id").asText();
            }
        }
        if (id == null) {
            id = createFlowTenant(admin);
        }
        enable(admin, id, "FLIPKART", "https://www.flipkart.com");
        enable(admin, id, "AMAZON", "https://www.amazon.in");
        return id;
    }

    private String createFlowTenant(String admin) throws Exception {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("name", "Flow Check");
        payload.put("email", "flow@example.com");
        payload.put("mailDirectoryId", "directory");
        payload.put("mailClientId", "client");
        payload.put("mailClientSecret", "secret");
        payload.put("username", "flow");
        payload.put("password", "flow1234");
        payload.put("monthlyFee", "0");
        payload.put("monthlyOrderQuota", 10000);
        payload.put("currency", "INR");
        payload.put("rates", List.of());
        payload.put("marketplaces", List.of());
        payload.put("mailbox", Map.of(
                "host", "imap.example.com",
                "port", "993",
                "username", "flow@example.com",
                "password", "secret",
                "folder", "INBOX"));
        String created = mvc.perform(post("/api/admin/tenants")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).path("id").asText();
    }

    private void enable(String admin, String id, String marketplace, String baseUrl) throws Exception {
        mvc.perform(put("/api/admin/tenants/" + id + "/marketplaces/" + marketplace)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("enabled", "true", "baseUrl", baseUrl))))
                .andExpect(status().isOk());
    }

    private String token(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private String register(UUID serverId, String baseUrl) throws Exception {
        byte[] body = json.writeValueAsBytes(new Wire.RegisterRequest(
                serverId, tenantId,
                5, "test", true, baseUrl, "local-dev-secret"));
        return mvc.perform(post("/internal/servers/register")
                        .header("X-Server-Id", serverId.toString())
                        .header("X-Signature", HmacTokens.sign("local-dev-secret", body))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chromeProfiles").value(5))
                .andReturn().getResponse().getContentAsString();
    }

    private int jobs(String body) throws Exception {
        return json.readTree(body).get("nextJobs").size();
    }
}
