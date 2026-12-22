package com.bulkorder.api.web;

import com.bulkorder.api.mail.GoogleConnectCheck;
import com.bulkorder.api.mail.GoogleConnectService;
import com.bulkorder.api.mail.GoogleSettings;
import com.bulkorder.api.security.JwtService;
import com.bulkorder.api.dispatch.DispatchService;
import com.bulkorder.api.dispatch.OrderRunnerClient;
import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.vault.SecretVault;
import com.bulkorder.api.vault.Totp;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The tenant Amazon and Flipkart modules. Amazon accounts sign in with a mobile
 * number, a password, and an authenticator code this app builds. Flipkart
 * accounts take their codes from the connected Google inbox.
 */
@RestController
public class TenantModuleController {
    private static final List<String> BILL_CATEGORIES =
            List.of("ELECTRICITY", "GAS", "WATER", "BROADBAND", "MOBILE", "DTH", "INSURANCE", "CREDIT_CARD");

    private final TenantModuleStore modules;
    private final PlatformStore store;
    private final SecretVault vault;
    private final GoogleConnectCheck googleCheck;
    private final GoogleConnectService googleConnect;
    private final GoogleSettings googleSettings;
    private final FlipkartOrderService flipkartOrders;
    private final DispatchService dispatch;
    private final OrderRunnerClient runner;

    public TenantModuleController(
            TenantModuleStore modules,
            PlatformStore store,
            SecretVault vault,
            GoogleConnectCheck googleCheck,
            GoogleConnectService googleConnect,
            GoogleSettings googleSettings,
            FlipkartOrderService flipkartOrders,
            DispatchService dispatch,
            OrderRunnerClient runner) {
        this.modules = modules;
        this.store = store;
        this.vault = vault;
        this.googleCheck = googleCheck;
        this.googleConnect = googleConnect;
        this.googleSettings = googleSettings;
        this.flipkartOrders = flipkartOrders;
        this.dispatch = dispatch;
        this.runner = runner;
    }

    // ---- Amazon accounts -------------------------------------------------

    @GetMapping("/api/amazon/accounts")
    public Object amazonAccounts() {
        return modules.accounts(tenant(), "AMAZON");
    }

    @GetMapping("/api/amazon/summary")
    public Object amazonSummary() {
        return modules.amazonSummary(tenant());
    }

    @PostMapping("/api/amazon/accounts")
    public Map<String, Object> addAmazonAccount(@RequestBody Map<String, String> body) {
        return Map.of("id", saveAmazonAccount(body));
    }

    @PostMapping("/api/amazon/accounts/bulk")
    public Map<String, Object> addAmazonAccounts(@RequestBody List<Map<String, String>> rows) {
        List<String> ids = new ArrayList<>();
        for (Map<String, String> row : rows) {
            ids.add(saveAmazonAccount(row));
        }
        return Map.of("ids", ids);
    }

    @PutMapping("/api/amazon/accounts/{id}")
    public void editAmazonAccount(@PathVariable String id, @RequestBody Map<String, String> body) {
        UUID accountId = accountKey(id);
        String password = text(body.get("password"));
        String totp = text(body.get("totpSecret"));
        String totpCipher = null;
        if (!totp.isBlank()) {
            if (!Totp.valid(totp)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That authenticator key is not a valid setup key.");
            }
            totpCipher = vault.encrypt(Totp.clean(totp));
        }
        boolean saved = modules.updateAccount(tenant(), accountId, null,
                password.isBlank() ? null : vault.encrypt(password), totpCipher);
        if (!saved) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account.");
        }
        store.audit(tenant(), actor(), "AMAZON_ACCOUNT_UPDATED", id);
    }

    @DeleteMapping("/api/amazon/accounts/{id}")
    public void removeAmazonAccount(@PathVariable String id) {
        UUID accountId = accountKey(id);
        if (store.accountHasOrders(tenant(), accountId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This account has orders, so it stays on the list.");
        }
        if (!modules.deleteAccount(tenant(), accountId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account.");
        }
        store.audit(tenant(), actor(), "AMAZON_ACCOUNT_REMOVED", id);
    }

    /** The authenticator code for this account right now. */
    @GetMapping("/api/amazon/accounts/{id}/totp")
    public Map<String, Object> totp(@PathVariable String id) {
        UUID accountId = accountKey(id);
        String cipher = modules.totpCipher(tenant(), accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "This account has no authenticator key yet."));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", Totp.code(vault.decrypt(cipher)));
        row.put("seconds_left", Totp.secondsLeft());
        return row;
    }

    private String saveAmazonAccount(Map<String, String> body) {
        String mobile = phone(text(body.get("mobile")).isBlank() ? text(body.get("loginId")) : text(body.get("mobile")));
        if (mobile == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a 10-digit mobile number.");
        }
        String password = text(body.get("password"));
        if (password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the Amazon password.");
        }
        String totp = text(body.get("totpSecret"));
        if (!totp.isBlank() && !Totp.valid(totp)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That authenticator key is not a valid setup key.");
        }
        if (modules.accountTaken(tenant(), "AMAZON", mobile)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This mobile number is already on Amazon.");
        }
        String code = modules.insertAccount(tenant(), new TenantModuleStore.NewAccount(
                "AMAZON",
                mobile,
                "PHONE",
                mobile,
                mobile,
                vault.encrypt(password),
                totp.isBlank() ? null : vault.encrypt(Totp.clean(totp)),
                null,
                null));
        store.audit(tenant(), actor(), "AMAZON_ACCOUNT_ADDED", code);
        return code;
    }

    private UUID accountKey(String id) {
        return store.accountKey(tenant(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account."));
    }

    // ---- gift vouchers ---------------------------------------------------

    @GetMapping("/api/amazon/vouchers")
    public Object vouchers() {
        return modules.vouchers(tenant());
    }

    @PostMapping("/api/amazon/vouchers")
    public Map<String, Object> addVouchers(@RequestBody List<Map<String, String>> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one voucher.");
        }
        List<String> ids = new ArrayList<>();
        int skipped = 0;
        for (Map<String, String> row : rows) {
            String code = text(row.get("code")).replaceAll("\\s", "").toUpperCase(Locale.ROOT);
            if (code.length() < 8) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A gift voucher code is at least 8 characters.");
            }
            BigDecimal value = money(row.get("value"));
            if (value.signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the balance on voucher " + tail(code) + ".");
            }
            if (modules.voucherTaken(tenant(), tail(code), value)) {
                skipped++;
                continue;
            }
            ids.add(modules.insertVoucher(tenant(), "AMAZON", vault.encrypt(code), tail(code), value).toString());
        }
        store.audit(tenant(), actor(), "VOUCHERS_ADDED", ids.size() + " vouchers");
        return Map.of("ids", ids, "skipped", skipped);
    }

    @DeleteMapping("/api/amazon/vouchers/{id}")
    public void removeVoucher(@PathVariable UUID id) {
        if (!modules.deleteVoucher(tenant(), id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a voucher that is still available can be removed.");
        }
        store.audit(tenant(), actor(), "VOUCHER_REMOVED", id.toString());
    }

    @PostMapping("/api/amazon/vouchers/load")
    public Map<String, Object> loadVouchers(@RequestBody LoadRequest request) {
        UUID accountId = store.accountKey(tenant(), text(request.accountId())).orElse(null);
        if (accountId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose the Amazon account to load.");
        }
        List<UUID> ids = request.voucherIds() == null ? List.of() : request.voucherIds();
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose at least one voucher.");
        }
        TenantModuleStore.LoadResult result = modules.loadVouchers(tenant(), accountId, ids);
        if (result.error() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, result.error());
        }
        store.audit(tenant(), actor(), "VOUCHERS_LOADED", result.loaded() + " vouchers worth " + result.added());
        return Map.of("loaded", result.loaded(), "added", result.added());
    }

    // ---- bill payments ---------------------------------------------------

    @GetMapping("/api/amazon/bills")
    public Object bills() {
        return modules.bills(tenant());
    }

    @GetMapping("/api/amazon/bill-categories")
    public Object billCategories() {
        return BILL_CATEGORIES;
    }

    @PostMapping("/api/amazon/bills")
    public Map<String, Object> addBills(@RequestBody List<Map<String, String>> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one bill.");
        }
        String batchRef = "BP-" + Long.toString(System.currentTimeMillis(), 36).toUpperCase(Locale.ROOT);
        List<String> ids = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String category = text(row.get("category")).toUpperCase(Locale.ROOT);
            if (!BILL_CATEGORIES.contains(category)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a bill category.");
            }
            String biller = text(row.get("biller"));
            if (biller.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the biller name.");
            }
            String consumer = text(row.get("consumerNumber"));
            if (consumer.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the consumer number for " + biller + ".");
            }
            BigDecimal amount = money(row.get("amount"));
            if (amount.signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the amount for " + consumer + ".");
            }
            UUID accountId = store.accountKey(tenant(), text(row.get("accountId"))).orElse(null);
            if (accountId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose the Amazon account that pays " + consumer + ".");
            }
            ids.add(modules.insertBill(tenant(), batchRef, new TenantModuleStore.NewBill(
                    category, biller, consumer, text(row.get("customerName")), amount, accountId)).toString());
        }
        store.audit(tenant(), actor(), "BILLS_QUEUED", batchRef + " with " + ids.size() + " bills");
        return Map.of("batchRef", batchRef, "ids", ids);
    }

    @DeleteMapping("/api/amazon/bills/{id}")
    public void removeBill(@PathVariable UUID id) {
        if (!modules.deleteBill(tenant(), id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a bill that has not been funded can be removed.");
        }
        store.audit(tenant(), actor(), "BILL_REMOVED", id.toString());
    }

    @PostMapping("/api/amazon/bills/run")
    public Map<String, Object> runBills(@RequestBody(required = false) Map<String, String> body) {
        String batchRef = body == null ? "" : text(body.get("batchRef"));
        TenantModuleStore.RunResult result = modules.runBills(tenant(), batchRef);
        store.audit(tenant(), actor(), "BILLS_RUN", result.ready() + " ready, " + result.blocked() + " blocked");
        return Map.of("ready", result.ready(), "blocked", result.blocked(), "held", result.held());
    }

    // ---- Flipkart accounts ------------------------------------------------

    @GetMapping("/api/flipkart/accounts")
    public List<Map<String, Object>> flipkartAccounts() {
        Map<String, Long> uses = flipkartOrders.usesToday(tenant());
        List<Map<String, Object>> rows = modules.accounts(tenant(), "FLIPKART");
        for (Map<String, Object> row : rows) {
            row.put("used_today", uses.getOrDefault(String.valueOf(row.get("id")), 0L));
        }
        return rows;
    }

    @GetMapping("/api/flipkart/accounts/{id}")
    public Map<String, Object> flipkartAccount(@PathVariable String id) {
        UUID accountId = accountKey(id);
        Map<String, Object> row = modules.accountRow(tenant(), accountId)
                .filter(found -> "FLIPKART".equals(found.get("marketplace")))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account."));
        row.put("used_today", flipkartOrders.usesToday(tenant()).getOrDefault(String.valueOf(row.get("id")), 0L));
        return row;
    }

    @GetMapping("/api/flipkart/accounts/{id}/orders")
    public Object flipkartAccountOrders(@PathVariable String id) {
        UUID accountId = accountKey(id);
        modules.accountRow(tenant(), accountId)
                .filter(row -> "FLIPKART".equals(row.get("marketplace")))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account."));
        return flipkartOrders.runsForAccount(tenant(), accountId);
    }

    @PostMapping("/api/flipkart/accounts")
    public Map<String, Object> addFlipkartAccount(@RequestBody Map<String, String> body) {
        String loginId = text(body.get("loginId")).toLowerCase(Locale.ROOT);
        if (!loginId.matches("(?i)^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email.");
        }
        if (modules.accountTaken(tenant(), "FLIPKART", loginId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This login is already on Flipkart.");
        }
        UUID connectionId = modules.googleConnectionId(tenant())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Connect a Google account first."));
        String alias = text(body.get("mailboxAlias"));
        if (alias.contains("@")) {
            alias = alias.toLowerCase(Locale.ROOT);
        }
        String forward = text(body.get("forwardAddress"));
        if (forward.contains("@")) {
            forward = forward.toLowerCase(Locale.ROOT);
        }
        String label = text(body.get("label"));
        String code = modules.insertAccount(tenant(), new TenantModuleStore.NewAccount(
                "FLIPKART",
                label.isBlank() ? loginId : label,
                "EMAIL",
                loginId,
                alias.isBlank() ? loginId : alias,
                null,
                null,
                connectionId,
                forward.isBlank() ? (alias.isBlank() ? loginId : alias) : forward));
        store.audit(tenant(), actor(), "FLIPKART_ACCOUNT_ADDED", loginId);
        return Map.of("id", code);
    }

    @PostMapping("/api/flipkart/accounts/bulk")
    public Map<String, Object> addFlipkartAccounts(@RequestBody Map<String, String> body) {
        UUID connectionId = modules.googleConnectionId(tenant())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Connect a Google account first."));
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String part : text(body.get("emails")).split("[,;\\s]+")) {
            if (!part.isBlank()) {
                seen.add(part);
            }
        }
        if (seen.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paste at least one email address.");
        }
        List<String> skipped = new ArrayList<>();
        List<String> invalid = new ArrayList<>();
        int added = 0;
        for (String raw : seen) {
            if (!raw.matches("(?i)^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                invalid.add(raw);
                continue;
            }
            String loginId = raw.toLowerCase(Locale.ROOT);
            if (modules.accountTaken(tenant(), "FLIPKART", loginId)) {
                skipped.add(loginId);
                continue;
            }
            modules.insertAccount(tenant(), new TenantModuleStore.NewAccount(
                    "FLIPKART",
                    loginId,
                    "EMAIL",
                    loginId,
                    loginId,
                    null,
                    null,
                    connectionId,
                    loginId));
            store.audit(tenant(), actor(), "FLIPKART_ACCOUNT_ADDED", loginId);
            added++;
        }
        if (added == 0 && invalid.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Those email addresses are already on Flipkart.");
        }
        if (added == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "None of those are valid email addresses.");
        }
        return Map.of("added", added, "skipped", skipped, "invalid", invalid);
    }

    @DeleteMapping("/api/flipkart/accounts/{id}")
    public void removeFlipkartAccount(@PathVariable String id) {
        UUID accountId = accountKey(id);
        if (store.accountHasOrders(tenant(), accountId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This account has orders, so it stays on the list.");
        }
        if (!modules.deleteAccount(tenant(), accountId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account.");
        }
        store.audit(tenant(), actor(), "FLIPKART_ACCOUNT_REMOVED", id);
    }

    @GetMapping("/api/flipkart/track")
    public Object flipkartTrack(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String user,
            @RequestParam(required = false) String orderName,
            @RequestParam(required = false) String status) {
        return flipkartOrders.track(tenant(), from, to, user, orderName, status);
    }

    @PostMapping("/api/flipkart/track/{id}/cancel")
    public Map<String, Object> cancelFlipkartOrder(@PathVariable UUID id) {
        String tenantId = tenant();
        store.runnerBaseUrl(tenantId);
        UUID jobId = flipkartOrders.requestCancel(tenantId, id);
        try {
            runner.runOne(tenantId, id, id, dispatch.specs(tenantId, List.of(jobId)).get(0));
        } catch (RuntimeException ex) {
            flipkartOrders.abandonCancel(tenantId, jobId);
            throw ex;
        }
        store.audit(tenantId, actor(), "FLIPKART_ORDER_CANCEL", id.toString());
        return Map.of("jobId", jobId);
    }

    @GetMapping("/api/flipkart/orders")
    public Object flipkartOrders() {
        return flipkartOrders.list(tenant());
    }

    @PostMapping("/api/flipkart/orders")
    public Map<String, Object> addFlipkartOrder(@RequestBody FlipkartOrderRequest request) {
        String tenantId = tenant();
        if (!store.moduleEnabled(tenantId, "FLIPKART")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This module is not enabled.");
        }
        UUID id = flipkartOrders.create(tenantId, actor(), request.orderName(), request.productUrl(), request.orderCount(),
                request.paymentMode(), request.priceMin(), request.priceMax(),
                request.cards() == null ? List.of() : request.cards());
        store.audit(tenantId, actor(), "FLIPKART_ORDER_CREATED", id + " runs " + request.orderCount());
        return Map.of("id", id);
    }

    @GetMapping("/api/flipkart/orders/{id}")
    public Map<String, Object> flipkartOrder(@PathVariable UUID id) {
        return flipkartOrders.get(tenant(), id);
    }

    @DeleteMapping("/api/flipkart/orders/{id}")
    public void deleteFlipkartOrder(@PathVariable UUID id) {
        String tenantId = tenant();
        flipkartOrders.delete(tenantId, id);
        store.audit(tenantId, actor(), "FLIPKART_ORDER_DELETED", id.toString());
    }

    @PostMapping("/api/flipkart/orders/{id}/run")
    public Map<String, Object> runFlipkartOrder(@PathVariable UUID id) {
        String tenantId = tenant();
        store.runnerBaseUrl(tenantId);
        List<UUID> jobIds = flipkartOrders.runAll(tenantId, id);
        try {
            runner.runAll(tenantId, id, dispatch.specs(tenantId, jobIds));
        } catch (RuntimeException ex) {
            flipkartOrders.release(tenantId, jobIds);
            throw ex;
        }
        store.audit(tenantId, actor(), "FLIPKART_ORDER_RUN", id + " runs " + jobIds.size());
        return Map.of("released", jobIds.size());
    }

    @PostMapping("/api/flipkart/orders/{id}/runs/{runId}/run")
    public Map<String, Object> runFlipkartOrderRow(@PathVariable UUID id, @PathVariable UUID runId) {
        String tenantId = tenant();
        store.runnerBaseUrl(tenantId);
        UUID jobId = flipkartOrders.runOne(tenantId, id, runId);
        try {
            runner.runOne(tenantId, id, runId, dispatch.specs(tenantId, List.of(jobId)).get(0));
        } catch (RuntimeException ex) {
            flipkartOrders.release(tenantId, List.of(jobId));
            throw ex;
        }
        store.audit(tenantId, actor(), "FLIPKART_ORDER_RUN_ONE", id + " row " + runId);
        return Map.of("released", 1);
    }

    // ---- Google connect ---------------------------------------------------

    @GetMapping("/api/flipkart/google")
    public Object googleConnections() {
        return modules.googleConnection(tenant()).orElse(Map.of());
    }

    @GetMapping("/api/flipkart/google/authorize")
    public Map<String, Object> authorizeGoogle() {
        return Map.of("url", googleConnect.authorizeUrl(tenant(), actor()));
    }

    @GetMapping("/api/flipkart/google/callback")
    public void googleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletResponse response) throws java.io.IOException {
        response.sendRedirect(googleConnect.complete(code, state, error));
    }

    @PostMapping("/api/flipkart/google")
    public Map<String, Object> connectGoogle(@RequestBody Map<String, String> body) {
        if (!googleSettings.isAppPasswordEnabled()) {
            throw new ResponseStatusException(HttpStatus.GONE, "Connect Google by signing in. App passwords are no longer used.");
        }
        if (modules.googleOccupied(tenant())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This tenant already has a Google account connected.");
        }
        String email = text(body.get("email")).toLowerCase(Locale.ROOT);
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the Google address.");
        }
        String appPassword = text(body.get("appPassword")).replaceAll("\\s", "");
        if (appPassword.length() < 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the 16-character app password from your Google account.");
        }
        String tenantId = tenant();
        modules.saveGoogle(tenantId, email, vault.encrypt(appPassword), "CHECKING", "Signing in to this Google account.");
        UUID id = modules.googleIdFor(tenantId, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the connection."));
        store.audit(tenantId, actor(), "GOOGLE_CONNECTED", email);
        googleCheck.check(tenantId, id);
        return Map.of("id", id.toString());
    }

    @PostMapping("/api/flipkart/google/{id}/recheck")
    public void recheckGoogle(@PathVariable UUID id) {
        googleConnect.recheck(tenant(), id);
    }

    @DeleteMapping("/api/flipkart/google/{id}")
    public void removeGoogle(@PathVariable UUID id) {
        googleConnect.disconnect(tenant(), id, actor());
    }

    // ---- helpers ----------------------------------------------------------

    @GetMapping("/api/tenant/accounts")
    public Object accountsFor(@RequestParam(required = false) String marketplace) {
        return modules.accounts(tenant(), marketplace == null || marketplace.isBlank()
                ? null
                : marketplace.toUpperCase(Locale.ROOT));
    }

    private static String tail(String code) {
        return code.length() <= 4 ? code : code.substring(code.length() - 4);
    }

    private static String text(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    private static BigDecimal money(Object raw) {
        String value = text(raw).replaceAll("[,₹\\s]", "");
        if (value.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter an amount such as 500 or 500.50.");
        }
    }

    private static UUID uuid(Object raw) {
        String value = text(raw);
        if (value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String phone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        }
        if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (digits.length() != 10 || digits.charAt(0) < '6') {
            return null;
        }
        return digits;
    }

    private static String tenant() {
        JwtService.Caller caller = (JwtService.Caller) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (caller.tenantId() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Choose a tenant user.");
        }
        return caller.tenantId();
    }

    private static String actor() {
        return ((JwtService.Caller) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
    }

    public record LoadRequest(String accountId, List<UUID> voucherIds) {
    }

    public record FlipkartOrderRequest(String orderName, String productUrl, int orderCount, String paymentMode,
                                       BigDecimal priceMin, BigDecimal priceMax, List<FlipkartOrderService.CardLine> cards) {
    }
}
