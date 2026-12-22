package com.bulkorder.api.store;

import com.bulkorder.api.domain.BillPaymentEntity;
import com.bulkorder.api.domain.BillPaymentRepository;
import com.bulkorder.api.domain.GiftVoucherEntity;
import com.bulkorder.api.domain.GiftVoucherRepository;
import com.bulkorder.api.domain.GoogleConnectionEntity;
import com.bulkorder.api.domain.GoogleConnectionRepository;
import com.bulkorder.api.domain.GoogleMessageSeenEntity;
import com.bulkorder.api.domain.GoogleMessageSeenRepository;
import com.bulkorder.api.domain.MarketplaceAccountEntity;
import com.bulkorder.api.domain.MarketplaceAccountRepository;
import com.bulkorder.api.tenancy.AccountCodes;
import com.bulkorder.api.tenancy.TenantScope;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Everything the Amazon and Flipkart modules keep inside one tenant schema:
 * account credentials, gift vouchers, bill payment runs, and the Google
 * connection that supplies Flipkart codes.
 */
@Repository
public class TenantModuleStore {
    /** A bill in one of these states has not taken money from a wallet yet. */
    private static final List<String> WAITING = List.of("QUEUED", "BLOCKED", "FAILED");

    private final TenantScope scope;
    private final MarketplaceAccountRepository accounts;
    private final GiftVoucherRepository vouchers;
    private final BillPaymentRepository bills;
    private final GoogleConnectionRepository google;
    private final GoogleMessageSeenRepository seen;

    public TenantModuleStore(
            TenantScope scope,
            MarketplaceAccountRepository accounts,
            GiftVoucherRepository vouchers,
            BillPaymentRepository bills,
            GoogleConnectionRepository google,
            GoogleMessageSeenRepository seen) {
        this.scope = scope;
        this.accounts = accounts;
        this.vouchers = vouchers;
        this.bills = bills;
        this.google = google;
        this.seen = seen;
    }

    // ---- accounts -------------------------------------------------------

    /** Saves the account and returns its 6-character account id. */
    public String insertAccount(String tenantId, NewAccount input) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            String code = AccountCodes.next(accounts::existsByAccountCode);
            MarketplaceAccountEntity account = new MarketplaceAccountEntity();
            account.setId(id);
            account.setAccountCode(code);
            account.setTenantId(tenantId);
            account.setMarketplace(input.marketplace());
            account.setLabel(input.label());
            account.setLoginMethod(input.loginMethod());
            account.setLoginId(input.loginId());
            account.setMailboxAlias(input.alias());
            account.setConnectionId(input.connectionId());
            account.setForwardAddress(input.forwardAddress());
            account.setProfileKey(id.toString());
            account.setHealth("READY");
            account.setActive(true);
            account.setVerified(false);
            account.setSecretCipher(input.secretCipher());
            account.setTotpCipher(input.totpCipher());
            account.setWalletBalance(BigDecimal.ZERO);
            account.setCreatedAt(Instant.now());
            accounts.save(account);
            return code;
        });
    }

    /** The row key for an account id. A stored UUID is still accepted. */
    public Optional<UUID> accountKey(String tenantId, String key) {
        return scope.call(tenantId, () -> resolveKey(key));
    }

    private Optional<UUID> resolveKey(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        String trimmed = key.trim();
        Optional<MarketplaceAccountEntity> byCode = accounts.findByAccountCodeIgnoreCase(trimmed);
        if (byCode.isPresent()) {
            return Optional.of(byCode.get().getId());
        }
        try {
            return accounts.findById(UUID.fromString(trimmed)).map(MarketplaceAccountEntity::getId);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public boolean updateAccount(String tenantId, UUID id, String label, String secretCipher, String totpCipher) {
        return scope.call(tenantId, () -> {
            MarketplaceAccountEntity account = accounts.findById(id).orElse(null);
            if (account == null) {
                return false;
            }
            if (label != null && !label.isBlank()) {
                account.setLabel(label);
            }
            if (secretCipher != null && !secretCipher.isBlank()) {
                account.setSecretCipher(secretCipher);
            }
            if (totpCipher != null) {
                account.setTotpCipher(totpCipher.isBlank() ? null : totpCipher);
            }
            accounts.save(account);
            return true;
        });
    }

    public boolean deleteAccount(String tenantId, UUID id) {
        return scope.call(tenantId, () -> {
            if (!accounts.existsById(id)) {
                return false;
            }
            vouchers.clearAccount(id);
            bills.clearAccount(id);
            accounts.deleteById(id);
            return true;
        });
    }

    public List<Map<String, Object>> accounts(String tenantId, String marketplace) {
        return scope.call(tenantId, () -> accounts.findAllByOrderByCreatedAtDesc().stream()
                .filter(account -> marketplace == null || marketplace.equalsIgnoreCase(account.getMarketplace()))
                .map(TenantModuleStore::accountRow)
                .toList());
    }

    public Optional<Map<String, Object>> accountRow(String tenantId, UUID id) {
        return scope.call(tenantId, () -> accounts.findById(id).map(TenantModuleStore::accountRow));
    }

    /** The stored login, password, and authenticator key for one account. */
    public Optional<AccountSecrets> accountSecrets(String tenantId, UUID id) {
        return scope.call(tenantId, () -> accounts.findById(id).map(account -> new AccountSecrets(
                account.getId(),
                account.getLoginMethod(),
                account.getLoginId(),
                account.getProfileKey(),
                account.getSecretCipher(),
                account.getTotpCipher())));
    }

    public void touchAccount(String tenantId, UUID id) {
        scope.run(tenantId, () -> accounts.findById(id).ifPresent(account -> {
            account.setLastUsedAt(Instant.now());
            accounts.save(account);
        }));
    }

    public Optional<String> totpCipher(String tenantId, UUID id) {
        return scope.call(tenantId, () -> accounts.findById(id)
                .map(MarketplaceAccountEntity::getTotpCipher)
                .filter(cipher -> cipher != null && !cipher.isBlank()));
    }

    public boolean accountTaken(String tenantId, String marketplace, String loginId) {
        return scope.call(tenantId, () -> accounts.existsByMarketplaceAndLoginId(marketplace, loginId));
    }

    private static Map<String, Object> accountRow(MarketplaceAccountEntity account) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", account.getAccountCode() == null ? account.getId().toString() : account.getAccountCode());
        row.put("account_code", account.getAccountCode());
        row.put("marketplace", account.getMarketplace());
        row.put("label", account.getLabel());
        row.put("login_method", account.getLoginMethod());
        row.put("login_id", account.getLoginId());
        row.put("mailbox_alias", account.getMailboxAlias());
        row.put("forward_address", account.getForwardAddress());
        row.put("connection_id", account.getConnectionId());
        row.put("customer_id", account.getCustomerId());
        row.put("wallet_balance", account.getWalletBalance());
        row.put("health", account.getHealth());
        row.put("active", account.isActive());
        row.put("verified", account.isVerified());
        row.put("has_password", account.getSecretCipher() != null && !account.getSecretCipher().isBlank());
        row.put("has_totp", account.getTotpCipher() != null && !account.getTotpCipher().isBlank());
        row.put("last_used_at", account.getLastUsedAt());
        row.put("created_at", account.getCreatedAt());
        return row;
    }

    // ---- gift vouchers --------------------------------------------------

    public UUID insertVoucher(String tenantId, String marketplace, String codeCipher, String last4, BigDecimal value) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            GiftVoucherEntity voucher = new GiftVoucherEntity();
            voucher.setId(id);
            voucher.setTenantId(tenantId);
            voucher.setMarketplace(marketplace);
            voucher.setCodeCipher(codeCipher);
            voucher.setCodeLast4(last4);
            voucher.setFaceValue(value);
            voucher.setRemaining(value);
            voucher.setStatus("AVAILABLE");
            voucher.setCreatedAt(Instant.now());
            vouchers.save(voucher);
            return id;
        });
    }

    public boolean voucherTaken(String tenantId, String last4, BigDecimal value) {
        return scope.call(tenantId, () -> vouchers.existsByCodeLast4AndFaceValue(last4, value));
    }

    public List<Map<String, Object>> vouchers(String tenantId) {
        return scope.call(tenantId, () -> {
            Map<UUID, String> labels = accountLabels();
            return vouchers.findAllByOrderByCreatedAtDesc().stream().map(voucher -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", voucher.getId());
                row.put("marketplace", voucher.getMarketplace());
                row.put("code_last4", voucher.getCodeLast4());
                row.put("face_value", voucher.getFaceValue());
                row.put("remaining", voucher.getRemaining());
                row.put("status", voucher.getStatus());
                row.put("account_id", voucher.getAccountId());
                row.put("account_label", voucher.getAccountId() == null ? null : labels.get(voucher.getAccountId()));
                row.put("detail", voucher.getDetail());
                row.put("created_at", voucher.getCreatedAt());
                row.put("loaded_at", voucher.getLoadedAt());
                return row;
            }).toList();
        });
    }

    public boolean deleteVoucher(String tenantId, UUID id) {
        return scope.call(tenantId, () -> {
            GiftVoucherEntity voucher = vouchers.findById(id).orElse(null);
            if (voucher == null || !"AVAILABLE".equals(voucher.getStatus())) {
                return false;
            }
            vouchers.deleteById(id);
            return true;
        });
    }

    /** Loads every available voucher into one account wallet. */
    public LoadResult loadVouchers(String tenantId, UUID accountId, List<UUID> voucherIds) {
        return scope.call(tenantId, () -> {
            MarketplaceAccountEntity account = accounts.findById(accountId).orElse(null);
            if (account == null) {
                return new LoadResult(0, BigDecimal.ZERO, "Unknown account.");
            }
            List<GiftVoucherEntity> chosen = new ArrayList<>();
            for (UUID voucherId : voucherIds) {
                GiftVoucherEntity voucher = vouchers.findById(voucherId).orElse(null);
                if (voucher != null && "AVAILABLE".equals(voucher.getStatus())) {
                    chosen.add(voucher);
                }
            }
            if (chosen.isEmpty()) {
                return new LoadResult(0, BigDecimal.ZERO, "Choose at least one available voucher.");
            }
            BigDecimal added = BigDecimal.ZERO;
            Instant now = Instant.now();
            for (GiftVoucherEntity voucher : chosen) {
                voucher.setStatus("LOADED");
                voucher.setAccountId(accountId);
                voucher.setLoadedAt(now);
                voucher.setDetail("Loaded into " + account.getLoginId() + ".");
                vouchers.save(voucher);
                added = added.add(voucher.getRemaining());
            }
            account.setWalletBalance(account.getWalletBalance().add(added));
            account.setLastUsedAt(now);
            accounts.save(account);
            return new LoadResult(chosen.size(), added, null);
        });
    }

    // ---- bill payments --------------------------------------------------

    public UUID insertBill(String tenantId, String batchRef, NewBill input) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            BillPaymentEntity bill = new BillPaymentEntity();
            bill.setId(id);
            bill.setTenantId(tenantId);
            bill.setBatchRef(batchRef);
            bill.setBillerCategory(input.category());
            bill.setBillerName(input.biller());
            bill.setConsumerNumber(input.consumerNumber());
            bill.setCustomerName(input.customerName());
            bill.setAmount(input.amount());
            bill.setAccountId(input.accountId());
            bill.setStatus("QUEUED");
            bill.setCreatedAt(Instant.now());
            bills.save(bill);
            return id;
        });
    }

    public List<Map<String, Object>> bills(String tenantId) {
        return scope.call(tenantId, () -> {
            Map<UUID, String> labels = accountLabels();
            return bills.findAllByOrderByCreatedAtDesc().stream().map(bill -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", bill.getId());
                row.put("batch_ref", bill.getBatchRef());
                row.put("biller_category", bill.getBillerCategory());
                row.put("biller_name", bill.getBillerName());
                row.put("consumer_number", bill.getConsumerNumber());
                row.put("customer_name", bill.getCustomerName());
                row.put("amount", bill.getAmount());
                row.put("account_id", bill.getAccountId());
                row.put("account_label", bill.getAccountId() == null ? null : labels.get(bill.getAccountId()));
                row.put("status", bill.getStatus());
                row.put("reference", bill.getReference());
                row.put("detail", bill.getDetail());
                row.put("created_at", bill.getCreatedAt());
                row.put("paid_at", bill.getPaidAt());
                return row;
            }).toList();
        });
    }

    public boolean deleteBill(String tenantId, UUID id) {
        return scope.call(tenantId, () -> {
            BillPaymentEntity bill = bills.findById(id).orElse(null);
            if (bill == null || !WAITING.contains(bill.getStatus())) {
                return false;
            }
            bills.deleteById(id);
            return true;
        });
    }

    /**
     * Marks a waiting bill ready to pay once its account wallet covers the
     * amount, and holds the money against that wallet. A bill left short of
     * funds is picked up again on the next run, so loading more vouchers and
     * running the batch again clears it.
     */
    public RunResult runBills(String tenantId, String batchRef) {
        return scope.call(tenantId, () -> {
            List<BillPaymentEntity> queue = batchRef == null || batchRef.isBlank()
                    ? bills.findAllByOrderByCreatedAtDesc()
                    : bills.findByBatchRefOrderByCreatedAtAsc(batchRef);
            int ready = 0;
            int short_ = 0;
            BigDecimal held = BigDecimal.ZERO;
            Instant now = Instant.now();
            for (BillPaymentEntity bill : queue) {
                if (!WAITING.contains(bill.getStatus())) {
                    continue;
                }
                MarketplaceAccountEntity account = bill.getAccountId() == null
                        ? null
                        : accounts.findById(bill.getAccountId()).orElse(null);
                if (account == null) {
                    bill.setStatus("BLOCKED");
                    bill.setDetail("This bill has no Amazon account.");
                    bills.save(bill);
                    short_++;
                    continue;
                }
                if (account.getWalletBalance().compareTo(bill.getAmount()) < 0) {
                    bill.setStatus("BLOCKED");
                    bill.setDetail("The wallet on " + account.getLoginId() + " does not cover this bill. Load more vouchers.");
                    bills.save(bill);
                    short_++;
                    continue;
                }
                account.setWalletBalance(account.getWalletBalance().subtract(bill.getAmount()));
                account.setLastUsedAt(now);
                accounts.save(account);
                bill.setStatus("READY");
                bill.setDetail("Funded from the wallet. A worker picks this up to pay it on Amazon Pay.");
                bills.save(bill);
                held = held.add(bill.getAmount());
                ready++;
            }
            return new RunResult(ready, short_, held);
        });
    }

    /**
     * Hands the oldest funded bills to one worker and marks them paying, so two
     * workers never open Amazon Pay for the same bill.
     */
    public List<BillClaim> claimBills(String tenantId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return scope.call(tenantId, () -> {
            List<BillPaymentEntity> ready = bills.findAllByOrderByCreatedAtDesc().stream()
                    .filter(bill -> "READY".equals(bill.getStatus()))
                    .sorted(java.util.Comparator.comparing(BillPaymentEntity::getCreatedAt))
                    .limit(limit)
                    .toList();
            List<BillClaim> claims = new ArrayList<>();
            Instant now = Instant.now();
            for (BillPaymentEntity bill : ready) {
                MarketplaceAccountEntity account = bill.getAccountId() == null
                        ? null
                        : accounts.findById(bill.getAccountId()).orElse(null);
                if (account == null) {
                    bill.setStatus("FAILED");
                    bill.setDetail("The Amazon account for this bill is gone.");
                    bills.save(bill);
                    continue;
                }
                bill.setStatus("PAYING");
                bill.setRunAt(now);
                bill.setDetail("Paying on Amazon Pay from " + account.getLoginId() + ".");
                bills.save(bill);
                claims.add(new BillClaim(
                        bill.getId(),
                        bill.getBatchRef(),
                        bill.getBillerCategory(),
                        bill.getBillerName(),
                        bill.getConsumerNumber(),
                        bill.getCustomerName(),
                        bill.getAmount(),
                        account.getId(),
                        account.getLoginMethod(),
                        account.getLoginId(),
                        account.getProfileKey()));
            }
            return claims;
        });
    }

    /**
     * Records what Amazon Pay did with one bill. A payment that did not go
     * through puts the held money back on the wallet, so running the batch
     * again tries the bill with the balance intact.
     */
    public boolean finishBill(String tenantId, UUID billId, String status, String reference, String detail) {
        return scope.call(tenantId, () -> {
            BillPaymentEntity bill = bills.findById(billId).orElse(null);
            if (bill == null || !"PAYING".equals(bill.getStatus())) {
                return false;
            }
            Instant now = Instant.now();
            if ("PAID".equals(status)) {
                bill.setStatus("PAID");
                bill.setReference(reference);
                bill.setPaidAt(now);
                bill.setDetail(detail == null || detail.isBlank() ? "Paid on Amazon Pay." : trim(detail));
            } else {
                bill.setStatus("FAILED");
                bill.setDetail(detail == null || detail.isBlank() ? "Amazon Pay stopped before this bill was paid." : trim(detail));
                if (bill.getAccountId() != null) {
                    accounts.findById(bill.getAccountId()).ifPresent(account -> {
                        account.setWalletBalance(account.getWalletBalance().add(bill.getAmount()));
                        accounts.save(account);
                    });
                }
            }
            bills.save(bill);
            return true;
        });
    }

    /** Puts a bill back in the queue when the worker holding it went away. */
    public int releaseStuckBills(String tenantId, Instant before) {
        return scope.call(tenantId, () -> {
            int released = 0;
            for (BillPaymentEntity bill : bills.findAll()) {
                if (!"PAYING".equals(bill.getStatus())) {
                    continue;
                }
                if (bill.getRunAt() != null && bill.getRunAt().isAfter(before)) {
                    continue;
                }
                bill.setStatus("READY");
                bill.setDetail("The run stopped before Amazon Pay answered. This bill is funded and waiting again.");
                bills.save(bill);
                released++;
            }
            return released;
        });
    }

    private static String trim(String value) {
        return value.length() <= 400 ? value : value.substring(0, 400);
    }

    public Map<String, Object> amazonSummary(String tenantId) {
        return scope.call(tenantId, () -> {
            List<MarketplaceAccountEntity> all = accounts.findAllByOrderByCreatedAtDesc().stream()
                    .filter(account -> "AMAZON".equalsIgnoreCase(account.getMarketplace()))
                    .toList();
            BigDecimal wallet = all.stream()
                    .map(MarketplaceAccountEntity::getWalletBalance)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            List<GiftVoucherEntity> allVouchers = vouchers.findAll();
            BigDecimal available = allVouchers.stream()
                    .filter(voucher -> "AVAILABLE".equals(voucher.getStatus()))
                    .map(GiftVoucherEntity::getRemaining)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            List<BillPaymentEntity> allBills = bills.findAll();
            BigDecimal queued = allBills.stream()
                    .filter(bill -> "QUEUED".equals(bill.getStatus()))
                    .map(BillPaymentEntity::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("accounts", all.size());
            row.put("active_accounts", all.stream().filter(MarketplaceAccountEntity::isActive).count());
            row.put("wallet_total", wallet);
            row.put("vouchers_available", allVouchers.stream().filter(v -> "AVAILABLE".equals(v.getStatus())).count());
            row.put("voucher_value_available", available);
            row.put("bills_queued", allBills.stream().filter(b -> "QUEUED".equals(b.getStatus())).count());
            row.put("bill_value_queued", queued);
            row.put("bills_ready", allBills.stream().filter(b -> "READY".equals(b.getStatus())).count());
            row.put("bills_paying", allBills.stream().filter(b -> "PAYING".equals(b.getStatus())).count());
            row.put("bills_paid", allBills.stream().filter(b -> "PAID".equals(b.getStatus())).count());
            row.put("bills_failed", allBills.stream().filter(b -> "FAILED".equals(b.getStatus())).count());
            row.put("bills_blocked", allBills.stream().filter(b -> "BLOCKED".equals(b.getStatus())).count());
            return row;
        });
    }

    // ---- google connection ----------------------------------------------

    public void saveGoogle(String tenantId, String email, String secretCipher, String status, String detail) {
        scope.run(tenantId, () -> {
            GoogleConnectionEntity row = existingConnection().orElseGet(() -> {
                GoogleConnectionEntity fresh = new GoogleConnectionEntity();
                fresh.setId(UUID.randomUUID());
                fresh.setTenantId(tenantId);
                fresh.setCreatedAt(Instant.now());
                return fresh;
            });
            row.setEmail(email);
            if (secretCipher != null && !secretCipher.isBlank()) {
                row.setSecretCipher(secretCipher);
            }
            row.setStatus(status);
            row.setDetail(clip(detail));
            row.setCheckedAt(Instant.now());
            google.save(row);
        });
    }

    public void finishGoogle(String tenantId, UUID id, String status, String detail) {
        scope.run(tenantId, () -> google.findById(id).ifPresent(row -> {
            row.setStatus(status);
            row.setDetail(clip(detail));
            row.setCheckedAt(Instant.now());
            google.save(row);
        }));
    }

    public Optional<Map<String, Object>> googleConnection(String tenantId) {
        return scope.call(tenantId, () -> existingConnection().map(this::googleRow));
    }

    public List<Map<String, Object>> googleConnections(String tenantId) {
        return scope.call(tenantId, () -> google.findAllByOrderByCreatedAtDesc().stream()
                .map(this::googleRow)
                .toList());
    }

    public boolean googleOccupied(String tenantId) {
        return scope.call(tenantId, () -> existingConnection()
                .map(row -> "CONNECTED".equals(row.getStatus()) || "CHECKING".equals(row.getStatus()))
                .orElse(false));
    }

    public Optional<GoogleCredentials> googleCredentials(String tenantId, UUID id) {
        return scope.call(tenantId, () -> google.findById(id)
                .map(row -> new GoogleCredentials(row.getId(), row.getEmail(), row.getSecretCipher())));
    }

    public Optional<GoogleTokensRow> googleTokens(String tenantId, UUID id) {
        return scope.call(tenantId, () -> google.findById(id).map(row -> new GoogleTokensRow(
                row.getId(),
                row.getEmail(),
                row.getAccessTokenCipher(),
                row.getRefreshTokenCipher(),
                row.getTokenExpiresAt(),
                row.getHistoryId(),
                row.getWatchExpiresAt())));
    }

    public Optional<UUID> googleIdFor(String tenantId, String email) {
        return scope.call(tenantId, () -> google.findByEmail(email).map(GoogleConnectionEntity::getId));
    }

    public Optional<UUID> googleConnectionId(String tenantId) {
        return scope.call(tenantId, () -> existingConnection().map(GoogleConnectionEntity::getId));
    }

    public UUID saveOAuthConnection(String tenantId, OAuthGrant grant) {
        return scope.call(tenantId, () -> {
            GoogleConnectionEntity row = existingConnection().orElseGet(() -> {
                GoogleConnectionEntity fresh = new GoogleConnectionEntity();
                fresh.setId(UUID.randomUUID());
                fresh.setTenantId(tenantId);
                fresh.setCreatedAt(Instant.now());
                return fresh;
            });
            row.setEmail(grant.email());
            row.setGoogleSub(grant.sub());
            row.setAccessTokenCipher(grant.accessCipher());
            row.setRefreshTokenCipher(grant.refreshCipher());
            row.setTokenExpiresAt(grant.expiresAt());
            row.setGrantedScope(grant.scope());
            row.setSecretCipher(null);
            row.setStatus("CHECKING");
            row.setDetail("Signing in to this Google account.");
            row.setCheckedAt(Instant.now());
            google.save(row);
            attachFlipkartAccounts(row.getId());
            return row.getId();
        });
    }

    public void saveGoogleTokens(
            String tenantId,
            UUID id,
            String accessCipher,
            String refreshCipher,
            Instant expiresAt,
            String grantedScope) {
        this.scope.run(tenantId, () -> google.findById(id).ifPresent(row -> {
            row.setAccessTokenCipher(accessCipher);
            if (refreshCipher != null && !refreshCipher.isBlank()) {
                row.setRefreshTokenCipher(refreshCipher);
            }
            row.setTokenExpiresAt(expiresAt);
            if (grantedScope != null && !grantedScope.isBlank()) {
                row.setGrantedScope(grantedScope);
            }
            google.save(row);
        }));
    }

    public void markGoogleReauth(String tenantId, UUID id, String detail) {
        finishGoogle(tenantId, id, "REAUTH_NEEDED", detail);
    }

    public void saveWatch(String tenantId, UUID id, long historyId, Instant watchExpiresAt, String detail) {
        scope.run(tenantId, () -> google.findById(id).ifPresent(row -> {
            row.setHistoryId(historyId);
            row.setWatchExpiresAt(watchExpiresAt);
            row.setLastSyncAt(Instant.now());
            row.setStatus("CONNECTED");
            row.setDetail(clip(detail == null ? "Connected. Flipkart codes are read from this inbox." : detail));
            row.setCheckedAt(Instant.now());
            google.save(row);
        }));
    }

    public void touchSync(String tenantId, UUID id, Long historyId) {
        scope.run(tenantId, () -> google.findById(id).ifPresent(row -> {
            if (historyId != null) {
                row.setHistoryId(historyId);
            }
            row.setLastSyncAt(Instant.now());
            google.save(row);
        }));
    }

    public Optional<Long> historyId(String tenantId, UUID id) {
        return scope.call(tenantId, () -> google.findById(id).map(GoogleConnectionEntity::getHistoryId));
    }

    public boolean alreadySeen(String tenantId, UUID connectionId, String messageId) {
        return scope.call(tenantId, () -> seen.existsByConnectionIdAndMessageId(connectionId, messageId));
    }

    public void markSeen(String tenantId, UUID connectionId, String messageId) {
        scope.run(tenantId, () -> {
            if (seen.existsByConnectionIdAndMessageId(connectionId, messageId)) {
                return;
            }
            GoogleMessageSeenEntity row = new GoogleMessageSeenEntity();
            row.setConnectionId(connectionId);
            row.setMessageId(messageId);
            row.setSeenAt(Instant.now());
            seen.save(row);
        });
    }

    public List<FlipkartRecipient> flipkartRecipients(String tenantId) {
        return scope.call(tenantId, () -> accounts.findByMarketplaceIgnoreCaseOrderByCreatedAtDesc("FLIPKART").stream()
                .map(account -> new FlipkartRecipient(
                        account.getId(),
                        account.getLoginId(),
                        account.getMailboxAlias(),
                        account.getForwardAddress()))
                .toList());
    }

    public boolean deleteGoogle(String tenantId, UUID id) {
        return scope.call(tenantId, () -> {
            GoogleConnectionEntity row = google.findById(id).orElse(null);
            if (row == null) {
                return false;
            }
            accounts.clearConnection(id);
            google.delete(row);
            return true;
        });
    }

    public List<WatchDue> connectionsDueForWatch(String tenantId, Instant cutoff) {
        return scope.call(tenantId, () -> google.findAll().stream()
                .filter(row -> row.getRefreshTokenCipher() != null && !row.getRefreshTokenCipher().isBlank())
                .filter(row -> !"REAUTH_NEEDED".equals(row.getStatus()) && !"FAILED".equals(row.getStatus()))
                .filter(row -> row.getWatchExpiresAt() == null || !row.getWatchExpiresAt().isAfter(cutoff))
                .map(row -> new WatchDue(row.getId(), row.getEmail(), row.getWatchExpiresAt()))
                .toList());
    }

    private Optional<GoogleConnectionEntity> existingConnection() {
        return google.findFirstByOrderByCreatedAtDesc();
    }

    private void attachFlipkartAccounts(UUID connectionId) {
        accounts.attachOpenFlipkartAccounts(connectionId);
    }

    private Map<String, Object> googleRow(GoogleConnectionEntity row) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.getId());
        out.put("email", row.getEmail());
        out.put("status", row.getStatus());
        out.put("detail", row.getDetail());
        out.put("created_at", row.getCreatedAt());
        out.put("checked_at", row.getCheckedAt());
        out.put("last_sync_at", row.getLastSyncAt());
        out.put("watch_expires_at", row.getWatchExpiresAt());
        out.put("accounts", this.accounts.findByMarketplaceIgnoreCaseOrderByCreatedAtDesc("FLIPKART").size());
        return out;
    }

    private static String clip(String detail) {
        if (detail == null) {
            return null;
        }
        return detail.length() <= 400 ? detail : detail.substring(0, 400);
    }

    private Map<UUID, String> accountLabels() {
        Map<UUID, String> labels = new LinkedHashMap<>();
        for (MarketplaceAccountEntity account : accounts.findAll()) {
            labels.put(account.getId(), account.getLoginId());
        }
        return labels;
    }

    public record NewAccount(
            String marketplace,
            String label,
            String loginMethod,
            String loginId,
            String alias,
            String secretCipher,
            String totpCipher,
            UUID connectionId,
            String forwardAddress) {
    }

    public record NewBill(
            String category,
            String biller,
            String consumerNumber,
            String customerName,
            BigDecimal amount,
            UUID accountId) {
    }

    public record LoadResult(int loaded, BigDecimal added, String error) {
    }

    public record RunResult(int ready, int blocked, BigDecimal held) {
    }

    public record GoogleCredentials(UUID id, String email, String secretCipher) {
    }

    public record GoogleTokensRow(
            UUID id,
            String email,
            String accessCipher,
            String refreshCipher,
            Instant expiresAt,
            Long historyId,
            Instant watchExpiresAt) {
    }

    public record OAuthGrant(
            String email,
            String sub,
            String accessCipher,
            String refreshCipher,
            Instant expiresAt,
            String scope) {
    }

    public record FlipkartRecipient(UUID id, String loginId, String mailboxAlias, String forwardAddress) {
    }

    public record WatchDue(UUID id, String email, Instant watchExpiresAt) {
    }

    public record AccountSecrets(
            UUID id,
            String loginMethod,
            String loginId,
            String profileKey,
            String secretCipher,
            String totpCipher) {
    }

    public record BillClaim(
            UUID billId,
            String batchRef,
            String category,
            String biller,
            String consumerNumber,
            String customerName,
            BigDecimal amount,
            UUID accountId,
            String loginMethod,
            String loginId,
            String profileKey) {
    }
}
