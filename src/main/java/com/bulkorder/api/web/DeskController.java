package com.bulkorder.api.web;

import com.bulkorder.api.dispatch.DispatchService;
import com.bulkorder.api.progress.BatchStreams;
import com.bulkorder.api.security.JwtService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.vault.SecretVault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class DeskController {
    private final PlatformStore store;
    private final DispatchService dispatch;
    private final SecretVault vault;
    private final BatchStreams streams;

    public DeskController(PlatformStore store, DispatchService dispatch, SecretVault vault, BatchStreams streams) {
        this.store = store;
        this.dispatch = dispatch;
        this.vault = vault;
        this.streams = streams;
    }

    @GetMapping("/api/accounts")
    public Object accounts() {
        return store.accounts(tenant());
    }

    @PostMapping("/api/accounts")
    public Map<String, Object> addAccount(@RequestBody Map<String, String> body) {
        return Map.of("id", createAccount(body).toString());
    }

    @PutMapping("/api/accounts/{id}/active")
    public void active(@PathVariable String id, @RequestBody Map<String, Object> body) {
        UUID accountId = store.accountKey(tenant(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account."));
        boolean active = Boolean.TRUE.equals(body.get("active")) || "true".equals(String.valueOf(body.get("active")));
        if (!store.setAccountActive(tenant(), accountId, active)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account.");
        }
        store.audit(tenant(), actor(), active ? "ACCOUNT_ACTIVATED" : "ACCOUNT_DEACTIVATED", id);
    }

    @PostMapping("/api/accounts/bulk")
    public Map<String, Object> bulk(@RequestBody List<Map<String, String>> rows) {
        List<String> ids = new ArrayList<>();
        for (Map<String, String> row : rows) {
            ids.add(createAccount(row).toString());
        }
        return Map.of("ids", ids);
    }

    @PostMapping("/api/accounts/{id}/addresses")
    public Map<String, String> address(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        UUID addressId = store.insertAddress(tenant(), id, body.get("recipientName"), body.get("addressLine"), body.get("pincode"));
        return Map.of("id", addressId.toString());
    }

    @GetMapping("/api/accounts/{id}/addresses")
    public Object addresses(@PathVariable UUID id) {
        return store.addresses(tenant(), id);
    }

    @GetMapping("/api/marketplaces")
    public Object marketplaces() {
        return store.marketplaces(tenant());
    }

    @PostMapping("/api/batches")
    public Map<String, Object> batch(@RequestBody BatchRequest request) {
        String tenantId = tenant();
        if (!store.moduleEnabled(tenantId, request.marketplace())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This module is not enabled.");
        }
        int incoming = request.accountIds() == null ? 0 : request.accountIds().size();
        if (store.ordersThisMonth(tenantId) + incoming > store.quota(tenantId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This batch would pass the monthly order quota.");
        }
        List<String> keys = request.accountIds() == null ? List.of() : request.accountIds();
        List<UUID> accountIds = new ArrayList<>();
        for (String key : keys) {
            UUID accountId = store.accountKey(tenantId, key)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Choose an active account."));
            if (!store.accountActive(tenantId, accountId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Choose an active account.");
            }
            accountIds.add(accountId);
        }
        if (accountIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose at least one account for this order.");
        }
        List<UUID> cardIds = request.placeOrder() ? cardsFor(tenantId, request.cards(), accountIds.size()) : List.of();
        UUID batchId = store.insertBatch(tenantId, request.marketplace(), request.productUrl(), request.quantity(),
                request.placeOrder(), request.draft() ? "DRAFT" : "OPEN");
        List<String> jobs = new ArrayList<>();
        int index = 0;
        for (UUID accountId : accountIds) {
            UUID jobId = UUID.randomUUID();
            UUID cardId = cardIds.isEmpty() ? null : cardIds.get(Math.min(index, cardIds.size() - 1));
            store.insertJob(jobId, batchId, tenantId, accountId, request.addressId(), cardId,
                    batchId + ":" + index, request.validation(), request.draft() ? "HELD" : "QUEUED");
            jobs.add(jobId.toString());
            index++;
        }
        store.audit(tenantId, actor(), "BATCH_CREATED", batchId + " jobs " + jobs.size());
        if (!request.draft()) {
            dispatch.pushTenant(tenantId);
        }
        return Map.of("batchId", batchId.toString(), "jobs", jobs);
    }

    @PostMapping("/api/batches/{id}/run")
    public Map<String, Object> run(@PathVariable UUID id) {
        String tenantId = tenant();
        int released = store.releaseBatch(tenantId, id);
        if (released == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This order has already been run.");
        }
        store.audit(tenantId, actor(), "BATCH_RUN", id + " jobs " + released);
        dispatch.pushTenant(tenantId);
        return Map.of("released", released);
    }

    @DeleteMapping("/api/batches/{id}")
    public void drop(@PathVariable UUID id) {
        String tenantId = tenant();
        if (!store.deleteDraftBatch(tenantId, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an order that has not run yet can be removed.");
        }
        store.audit(tenantId, actor(), "BATCH_REMOVED", id.toString());
    }

    @GetMapping("/api/batches")
    public Object batches() {
        return store.batches(tenant());
    }

    @GetMapping("/api/batches/{id}")
    public Map<String, Object> batch(@PathVariable UUID id) {
        String tenantId = tenant();
        return Map.of("batch", store.batch(tenantId, id), "counts", store.batchCounts(tenantId, id), "jobs", store.jobs(tenantId, id));
    }

    @GetMapping("/api/batches/{id}/stream")
    public SseEmitter stream(@PathVariable UUID id) {
        String tenantId = tenant();
        SseEmitter emitter = streams.subscribe(id);
        var counts = store.batchCounts(tenantId, id);
        streams.emit(id, String.valueOf(store.batch(tenantId, id).get("status")),
                ((Number) counts.get("total")).longValue(),
                ((Number) counts.get("terminal")).longValue());
        return emitter;
    }

    @GetMapping("/api/jobs/{id}/steps")
    public Object steps(@PathVariable UUID id) {
        return store.steps(tenant(), id);
    }

    @GetMapping("/api/tracking")
    public Object tracking(String externalOrderId) {
        return store.tracking(tenant(), externalOrderId == null ? "" : externalOrderId);
    }

    private UUID createAccount(Map<String, String> body) {
        String method = body.getOrDefault("loginMethod", "EMAIL").toUpperCase();
        String loginId = body.get("loginId");
        if ("PHONE".equals(method)) {
            String digits = phone(loginId);
            if (digits == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a 10-digit mobile number.");
            }
            loginId = digits;
        }
        String marketplace = body.getOrDefault("marketplace", "FLIPKART").toUpperCase();
        if ("FLIPKART".equals(marketplace) && "PHONE".equals(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Flipkart accounts sign in with an email.");
        }
        if (!store.moduleEnabled(tenant(), marketplace)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This module is not enabled.");
        }
        if (store.accountTaken(tenant(), marketplace, loginId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This login is already on " + marketplace + ".");
        }
        String label = body.get("label");
        if (label == null || label.isBlank()) {
            label = loginId;
        }
        UUID id = store.insertAccount(tenant(), marketplace, label, method, loginId, body.getOrDefault("mailboxAlias", loginId));
        store.audit(tenant(), actor(), "ACCOUNT_ADDED", loginId);
        return id;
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

    private List<UUID> cardsFor(String tenantId, List<CardInput> cards, int accounts) {
        List<CardInput> provided = cards == null ? List.of() : cards;
        if (provided.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add the cards for this order.");
        }
        if (provided.size() != 1 && provided.size() != accounts) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide one card for the order, or one card for each account.");
        }
        List<UUID> ids = new ArrayList<>();
        for (CardInput card : provided) {
            String pan = card.pan() == null ? "" : card.pan().replaceAll("\\D", "");
            if (pan.length() < 12 || pan.length() > 19) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a full card number.");
            }
            if (card.expiry() == null || card.expiry().isBlank() || card.cvv() == null || card.cvv().isBlank()
                    || card.pin() == null || card.pin().isBlank() || card.cardholder() == null || card.cardholder().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each card needs an expiry, CVV, PIN, and name.");
            }
            ids.add(store.insertCard(tenantId, "Order", SecretVault.last4(pan), card.expiry().trim(), card.cardholder().trim(),
                    vault.encrypt(pan), vault.encrypt(card.cvv().trim()), vault.encrypt(card.pin().trim())));
        }
        return ids;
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

    public record CardInput(String pan, String expiry, String cvv, String pin, String cardholder) {
    }

    public record BatchRequest(
            String marketplace,
            String productUrl,
            int quantity,
            boolean placeOrder,
            boolean validation,
            boolean draft,
            UUID addressId,
            List<String> accountIds,
            List<CardInput> cards) {
    }
}
