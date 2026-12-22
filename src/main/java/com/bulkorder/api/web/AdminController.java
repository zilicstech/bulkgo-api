package com.bulkorder.api.web;

import com.bulkorder.api.mail.TenantMailboxCheck;
import com.bulkorder.api.security.JwtService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.store.PlatformStore.Rate;
import com.bulkorder.api.vault.SecretVault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class AdminController {
    private final PlatformStore store;
    private final TenantModuleStore modules;
    private final PasswordEncoder passwords;
    private final SecretVault vault;
    private final TenantMailboxCheck mailboxCheck;

    public AdminController(PlatformStore store, TenantModuleStore modules, PasswordEncoder passwords, SecretVault vault, TenantMailboxCheck mailboxCheck) {
        this.store = store;
        this.modules = modules;
        this.passwords = passwords;
        this.vault = vault;
        this.mailboxCheck = mailboxCheck;
    }

    @GetMapping("/api/admin/overview")
    public Map<String, Object> overview() {
        Map<String, long[]> usage = new LinkedHashMap<>();
        for (Map<String, Object> row : store.monthUsage()) {
            usage.put(String.valueOf(row.get("tenant_id")), new long[]{longOf(row.get("placed")), longOf(row.get("failed"))});
        }
        Map<String, Map<String, Long>> completed = new LinkedHashMap<>();
        for (Map<String, Object> row : store.completedThisMonth()) {
            completed.computeIfAbsent(String.valueOf(row.get("tenant_id")), key -> new LinkedHashMap<>())
                    .put(String.valueOf(row.get("marketplace")), longOf(row.get("completed")));
        }
        Map<String, Map<String, BigDecimal>> rates = new LinkedHashMap<>();
        for (Map<String, Object> row : store.allRates()) {
            rates.computeIfAbsent(String.valueOf(row.get("tenant_id")), key -> new LinkedHashMap<>())
                    .put(String.valueOf(row.get("marketplace")), money(row.get("price_per_order")));
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal revenue = BigDecimal.ZERO;
        long placed = 0;
        long done = 0;
        long active = 0;
        for (Map<String, Object> tenant : store.commercialTenants()) {
            String id = String.valueOf(tenant.get("id"));
            long[] counts = usage.getOrDefault(id, new long[]{0, 0});
            Map<String, Long> byMarket = completed.getOrDefault(id, Map.of());
            long completedCount = byMarket.values().stream().mapToLong(Long::longValue).sum();
            BigDecimal fee = "ACTIVE".equals(tenant.get("status")) ? money(tenant.get("monthly_fee")) : BigDecimal.ZERO;
            BigDecimal usageRevenue = usageRevenue(byMarket, rates.getOrDefault(id, Map.of()));
            BigDecimal line = fee.add(usageRevenue);
            revenue = revenue.add(line);
            placed += counts[0];
            done += completedCount;
            if ("ACTIVE".equals(tenant.get("status"))) {
                active++;
            }
            Map<String, Object> lineRow = new LinkedHashMap<>();
            lineRow.put("id", id);
            lineRow.put("name", tenant.get("name"));
            lineRow.put("status", tenant.get("status"));
            lineRow.put("currency", String.valueOf(tenant.get("currency")).trim());
            lineRow.put("monthlyFee", money(tenant.get("monthly_fee")));
            lineRow.put("quota", tenant.get("monthly_order_quota"));
            lineRow.put("placed", counts[0]);
            lineRow.put("failed", counts[1]);
            lineRow.put("completed", completedCount);
            lineRow.put("usage", usageRevenue);
            lineRow.put("revenue", line);
            lineRow.put("is_active", tenant.get("is_active"));
            lineRow.put("created_at", tenant.get("created_at"));
            lineRow.put("created_by", tenant.get("created_by"));
            lineRow.put("created_by_email", tenant.get("created_by_email"));
            rows.add(lineRow);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenants", rows.size());
        body.put("activeTenants", active);
        body.put("placed", placed);
        body.put("completed", done);
        body.put("revenue", revenue);
        body.put("currency", "INR");
        body.put("rows", rows);
        return body;
    }

    @GetMapping("/api/admin/tenants")
    public List<Map<String, Object>> tenants() {
        return store.commercialTenants();
    }

    @GetMapping("/api/admin/tenants/{id}")
    public Map<String, Object> tenant(@PathVariable String id) {
        Map<String, Object> match = store.commercialTenants().stream()
                .filter(row -> id.equals(row.get("id")))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown tenant."));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenant", match);
        body.put("rates", store.rates(id));
        body.put("marketplaces", store.tenantMarketplaces(id));
        body.put("users", store.tenantUsers(id));
        body.put("servers", store.serversFor(id));
        body.put("server", Map.of("base_url", store.configuredRunnerUrl(id).orElse("")));
        body.put("mailbox", store.mailboxes(id).stream().findFirst().orElse(null));
        return body;
    }

    @PutMapping("/api/admin/tenants/{id}/server")
    public void server(@PathVariable String id, @RequestBody Map<String, String> body) {
        store.saveServerBaseUrl(id, body.get("baseUrl"));
        store.audit(id, actor(), "SERVER_CONFIGURED", store.runnerBaseUrl(id));
    }

    @PostMapping("/api/admin/tenants")
    public Map<String, String> create(@RequestBody Map<String, Object> body) {
        String name = text(body.get("name"));
        String email = text(body.get("email")).toLowerCase();
        String password = text(body.get("password"));
        if (name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the tenant name.");
        }
        if (!email.matches("(?i)^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email.");
        }
        if (password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a password for the tenant admin.");
        }
        if (store.userExists(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email is already used to sign in.");
        }
        String id = store.insertTenant(name, actor());
        store.insertPlan(id, number(body.get("monthlyOrderQuota"), 1000), number(body.get("defaultChromeProfiles"), 5));
        store.insertUser(actor(), id, email, passwords.encode(password), "TENANT_ADMIN");
        if (body.get("rates") != null) {
            store.replaceRates(id, rates(body.get("rates")));
        }
        for (Map<String, Object> market : maps(body.get("marketplaces"))) {
            store.upsertMarketplace(UUID.randomUUID(), id, code(market.get("code")), text(market.get("baseUrl")), Boolean.TRUE.equals(market.get("enabled")) || "true".equals(String.valueOf(market.get("enabled"))));
        }
        store.audit(id, actor(), "TENANT_CREATED", name);
        return Map.of("id", id);
    }

    @PostMapping("/api/admin/tenants/{id}/users")
    public Map<String, String> addUser(@PathVariable String id, @RequestBody Map<String, Object> body) {
        requireTenant(id);
        String email = text(body.get("email")).toLowerCase();
        String password = text(body.get("password"));
        if (!email.matches("(?i)^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email.");
        }
        if (password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a password for the admin.");
        }
        if (store.userExists(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email is already used to sign in.");
        }
        String userId = store.insertUser(actor(), id, email, passwords.encode(password), "TENANT_ADMIN");
        store.audit(id, actor(), "TENANT_ADMIN_ADDED", email);
        return Map.of("user_id", userId);
    }

    @GetMapping("/api/admin/tenants/{id}/accounts")
    public List<Map<String, Object>> accounts(@PathVariable String id, @RequestParam String marketplace) {
        requireTenant(id);
        String code = code(marketplace);
        if (!code.equals("AMAZON") && !code.equals("FLIPKART")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose Amazon or Flipkart.");
        }
        return modules.accounts(id, code);
    }

    @PutMapping("/api/admin/tenants/{id}/mailbox")
    public void mailbox(@PathVariable String id, @RequestBody Map<String, Object> body) {
        saveMailbox(id, body);
        store.audit(id, actor(), "MAILBOX_SET", text(body.get("username")));
    }

    @PutMapping("/api/admin/tenants/{id}/status")
    public void status(@PathVariable String id, @RequestBody Map<String, String> body) {
        String status = body.getOrDefault("status", "");
        if (!status.equals("ACTIVE") && !status.equals("SUSPENDED")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status must be ACTIVE or SUSPENDED.");
        }
        store.setTenantActive(id, "ACTIVE".equals(status));
        store.audit(id, actor(), "TENANT_" + status, status);
    }

    @PutMapping("/api/admin/tenants/{id}/plan")
    public void plan(@PathVariable String id, @RequestBody Map<String, Object> body) {
        Map<String, Object> current = store.commercialTenants().stream()
                .filter(row -> id.equals(row.get("id")))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown tenant."));
        store.updateCommercial(id,
                number(body.getOrDefault("monthlyOrderQuota", current.get("monthly_order_quota")), 1000),
                number(body.getOrDefault("defaultChromeProfiles", current.get("default_chrome_profiles")), 5),
                number(body.getOrDefault("maxAttempts", current.get("max_attempts")), 3),
                body.containsKey("monthlyFee") ? money(body.get("monthlyFee")) : money(current.get("monthly_fee")),
                body.containsKey("currency") ? currency(body.get("currency")) : currency(current.get("currency")));
        store.audit(id, actor(), "PLAN_UPDATED", "subscription updated");
    }

    @PutMapping("/api/admin/tenants/{id}/rates")
    @Transactional
    public void rates(@PathVariable String id, @RequestBody Map<String, Object> body) {
        store.replaceRates(id, rates(body.get("rates")));
        store.audit(id, actor(), "RATES_UPDATED", "price matrix updated");
    }

    @PutMapping("/api/admin/tenants/{id}/marketplaces/{marketplace}")
    public void marketplace(@PathVariable String id, @PathVariable String marketplace, @RequestBody Map<String, String> body) {
        boolean enabled = Boolean.parseBoolean(body.getOrDefault("enabled", "true"));
        store.upsertMarketplace(UUID.randomUUID(), id, code(marketplace), body.getOrDefault("baseUrl", ""), enabled);
        store.audit(id, actor(), enabled ? "MARKETPLACE_ENABLED" : "MARKETPLACE_DISABLED", marketplace);
    }

    @GetMapping("/api/admin/orders")
    public List<Map<String, Object>> orders(@RequestParam(required = false) String tenantId, @RequestParam(required = false) String status) {
        return store.adminJobs(tenantId, status == null ? "" : status);
    }

    @GetMapping("/api/admin/audit")
    public Map<String, Object> audit(@RequestParam(required = false) String tenantId) {
        return Map.of("issues", store.issues(), "log", store.auditLog(tenantId));
    }

    @GetMapping("/api/admin/marketplaces")
    public List<Map<String, Object>> marketplaces() {
        return store.catalog();
    }

    @PostMapping("/api/admin/marketplaces")
    public void addMarketplace(@RequestBody Map<String, String> body) {
        String marketplace = code(body.get("code"));
        store.insertCatalog(marketplace, text(body.get("name")), text(body.get("baseUrl")));
        store.audit(null, actor(), "MARKETPLACE_ADDED", marketplace);
    }

    @PutMapping("/api/admin/marketplaces/{code}")
    public void catalog(@PathVariable String code, @RequestBody Map<String, String> body) {
        boolean active = Boolean.parseBoolean(body.getOrDefault("active", "true"));
        store.updateCatalog(code(code), text(body.get("name")), text(body.get("baseUrl")), active);
        store.audit(null, actor(), active ? "CATALOG_ACTIVATED" : "CATALOG_DEACTIVATED", code);
    }

    @GetMapping("/api/admin/servers")
    public Object servers() {
        return store.servers();
    }

    @PutMapping("/api/admin/servers/{id}/profiles")
    public void profiles(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        String raw = body.get("chromeProfiles");
        store.setServerProfiles(id, raw == null || raw.isBlank() ? null : Integer.parseInt(raw));
        store.audit(null, actor(), "SERVER_PROFILES", id + " " + raw);
    }

    private static BigDecimal usageRevenue(Map<String, Long> completed, Map<String, BigDecimal> rates) {
        BigDecimal fallback = rates.getOrDefault("*", BigDecimal.ZERO);
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<String, Long> entry : completed.entrySet()) {
            BigDecimal price = rates.getOrDefault(entry.getKey(), fallback);
            total = total.add(price.multiply(BigDecimal.valueOf(entry.getValue())));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private static List<Rate> rates(Object raw) {
        List<Rate> rates = new ArrayList<>();
        for (Map<String, Object> row : maps(raw)) {
            String marketplace = "*".equals(String.valueOf(row.get("marketplace"))) ? "*" : code(row.get("marketplace"));
            rates.add(new Rate(marketplace, money(row.get("pricePerOrder"))));
        }
        return rates;
    }

    private void saveMailbox(String tenantId, Map<String, Object> body) {
        String host = text(body.get("host"));
        if (host.isBlank()) {
            return;
        }
        String username = text(body.get("username"));
        String password = text(body.get("password"));
        if (username.isBlank() || password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mailbox needs a username and password.");
        }
        String folder = text(body.get("folder"));
        store.insertMailbox(tenantId, host, number(body.get("port"), 993), username, vault.encrypt(password), folder.isBlank() ? "INBOX" : folder);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object raw) {
        if (raw instanceof Map<?, ?> value) {
            return (Map<String, Object>) value;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> maps(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                rows.add((Map<String, Object>) map);
            }
        }
        return rows;
    }

    private void requireTenant(String id) {
        if (store.tenantName(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown tenant.");
        }
    }

    private static String currency(Object raw) {
        String value = raw == null ? "INR" : String.valueOf(raw).trim().toUpperCase();
        if (!value.matches("[A-Z]{3}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currency must be a 3 letter code.");
        }
        return value;
    }

    private static String code(Object raw) {
        String value = raw == null ? "" : String.valueOf(raw).trim().toUpperCase();
        if (!value.matches("[A-Z0-9_]{2,20}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marketplace code must be 2 to 20 letters.");
        }
        return value;
    }

    private static String text(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    private static int number(Object raw, int fallback) {
        if (raw == null || String.valueOf(raw).isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static long longOf(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        return 0;
    }

    private static BigDecimal money(Object raw) {
        if (raw == null || String.valueOf(raw).isBlank()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        try {
            return new BigDecimal(String.valueOf(raw)).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be a number.");
        }
    }

    private static String actor() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return principal instanceof JwtService.Caller caller ? caller.userId() : "admin";
    }
}
