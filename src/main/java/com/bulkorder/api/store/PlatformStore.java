package com.bulkorder.api.store;

import com.bulkorder.api.domain.AccountAddressEntity;
import com.bulkorder.api.domain.AccountAddressRepository;
import com.bulkorder.api.domain.AuditLogEntity;
import com.bulkorder.api.domain.AuditLogRepository;
import com.bulkorder.api.domain.GoogleInboxRegistryEntity;
import com.bulkorder.api.domain.GoogleInboxRegistryRepository;
import com.bulkorder.api.domain.GoogleOAuthStateEntity;
import com.bulkorder.api.domain.GoogleOAuthStateRepository;
import com.bulkorder.api.domain.ExecutionServerEntity;
import com.bulkorder.api.domain.ExecutionServerRepository;
import com.bulkorder.api.domain.MarketplaceAccountEntity;
import com.bulkorder.api.domain.MarketplaceAccountRepository;
import com.bulkorder.api.domain.MarketplaceEntity;
import com.bulkorder.api.domain.MarketplaceRepository;
import com.bulkorder.api.domain.OrderBatchEntity;
import com.bulkorder.api.domain.OrderBatchRepository;
import com.bulkorder.api.domain.OrderJobEntity;
import com.bulkorder.api.domain.OrderJobRepository;
import com.bulkorder.api.domain.OrderJobStepRepository;
import com.bulkorder.api.domain.OrderTrackingEventEntity;
import com.bulkorder.api.domain.OrderTrackingEventRepository;
import com.bulkorder.api.domain.OtpMessageEntity;
import com.bulkorder.api.domain.OtpMessageRepository;
import com.bulkorder.api.domain.OutboxEventEntity;
import com.bulkorder.api.domain.OutboxEventRepository;
import com.bulkorder.api.domain.AppUserEntity;
import com.bulkorder.api.domain.AppUserRepository;
import com.bulkorder.api.domain.TenantEntity;
import com.bulkorder.api.domain.TenantMailboxEntity;
import com.bulkorder.api.domain.TenantMailboxRepository;
import com.bulkorder.api.domain.TenantMarketplaceConfigEntity;
import com.bulkorder.api.domain.TenantMarketplaceConfigRepository;
import com.bulkorder.api.domain.TenantPlanEntity;
import com.bulkorder.api.domain.TenantPlanRepository;
import com.bulkorder.api.domain.TenantRateEntity;
import com.bulkorder.api.domain.TenantRateRepository;
import com.bulkorder.api.domain.TenantRepository;
import com.bulkorder.api.domain.TenantServerConfigEntity;
import com.bulkorder.api.domain.TenantServerConfigRepository;
import com.bulkorder.api.domain.TenantSql;
import com.bulkorder.api.domain.Views;
import com.bulkorder.api.mail.MailParser;
import com.bulkorder.api.domain.VirtualCardEntity;
import com.bulkorder.api.domain.VirtualCardRepository;
import com.bulkorder.api.tenancy.AccountCodes;
import com.bulkorder.api.tenancy.TenantContext;
import com.bulkorder.api.tenancy.TenantIds;
import com.bulkorder.api.tenancy.TenantSchemas;
import com.bulkorder.api.tenancy.TenantScope;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PlatformStore {
    private static final List<String> TERMINAL = List.of("COMPLETED", "FAILED", "CANCELLED", "ABANDONED");

    private final TenantScope scope;
    private final TenantSchemas schemas;
    private final TenantSql sql;
    private final TransactionTemplate newTransaction;
    private final TenantRepository tenants;
    private final TenantPlanRepository plans;
    private final TenantRateRepository rates;
    private final AppUserRepository users;
    private final MarketplaceRepository catalog;
    private final TenantMarketplaceConfigRepository marketConfig;
    private final ExecutionServerRepository servers;
    private final AuditLogRepository auditLog;
    private final MarketplaceAccountRepository accounts;
    private final AccountAddressRepository addresses;
    private final TenantMailboxRepository mailboxes;
    private final VirtualCardRepository cards;
    private final OrderBatchRepository batches;
    private final OrderJobRepository jobs;
    private final OrderJobStepRepository steps;
    private final OrderTrackingEventRepository tracking;
    private final OtpMessageRepository otpMessages;
    private final OutboxEventRepository outbox;
    private final GoogleOAuthStateRepository oauthStates;
    private final GoogleInboxRegistryRepository inboxes;
    private final TenantServerConfigRepository serverConfigs;

    public PlatformStore(
            TenantScope scope,
            TenantSchemas schemas,
            TenantSql sql,
            PlatformTransactionManager transactions,
            TenantRepository tenants,
            TenantPlanRepository plans,
            TenantRateRepository rates,
            AppUserRepository users,
            MarketplaceRepository catalog,
            TenantMarketplaceConfigRepository marketConfig,
            ExecutionServerRepository servers,
            AuditLogRepository auditLog,
            MarketplaceAccountRepository accounts,
            AccountAddressRepository addresses,
            TenantMailboxRepository mailboxes,
            VirtualCardRepository cards,
            OrderBatchRepository batches,
            OrderJobRepository jobs,
            OrderJobStepRepository steps,
            OrderTrackingEventRepository tracking,
            OtpMessageRepository otpMessages,
            OutboxEventRepository outbox,
            GoogleOAuthStateRepository oauthStates,
            GoogleInboxRegistryRepository inboxes,
            TenantServerConfigRepository serverConfigs) {
        this.scope = scope;
        this.schemas = schemas;
        this.sql = sql;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tenants = tenants;
        this.plans = plans;
        this.rates = rates;
        this.users = users;
        this.catalog = catalog;
        this.marketConfig = marketConfig;
        this.servers = servers;
        this.auditLog = auditLog;
        this.accounts = accounts;
        this.addresses = addresses;
        this.mailboxes = mailboxes;
        this.cards = cards;
        this.batches = batches;
        this.jobs = jobs;
        this.steps = steps;
        this.tracking = tracking;
        this.otpMessages = otpMessages;
        this.outbox = outbox;
        this.oauthStates = oauthStates;
        this.inboxes = inboxes;
        this.serverConfigs = serverConfigs;
    }

    public void audit(String tenantId, String actor, String action, String detail) {
        AuditLogEntity entry = new AuditLogEntity();
        entry.setTenantId(tenantId);
        entry.setActor(actor);
        entry.setAction(action);
        entry.setDetail(detail == null ? "" : detail);
        entry.setCreatedAt(Instant.now());
        auditLog.save(entry);
    }

    public Optional<AppUserEntity> userByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return users.findByEmailIgnoreCase(email.trim());
    }

    public Optional<AppUserEntity> userById(String userId) {
        return userId == null ? Optional.empty() : users.findById(userId);
    }

    public boolean userExists(String email) {
        return email != null && users.existsByEmailIgnoreCase(email.trim());
    }

    /** Creates a user and returns the 6-character user id. */
    public String insertUser(String createdBy, String tenantId, String email, String hash, String userType) {
        String id = allocateUserId();
        AppUserEntity user = new AppUserEntity();
        user.setUserId(id);
        user.setEmail(email.trim().toLowerCase(Locale.ROOT));
        user.setPasswordHash(hash);
        user.setCreatedAt(Instant.now());
        user.setCreatedBy(createdBy);
        user.setActive(true);
        user.setUserType(userType);
        user.setTenantId(tenantId);
        users.save(user);
        return id;
    }

    private String allocateUserId() {
        SecureRandom random = new SecureRandom();
        for (int attempt = 0; attempt < 32; attempt++) {
            String id = TenantIds.next(random);
            if (!users.existsById(id)) {
                return id;
            }
        }
        throw new IllegalStateException("Could not allocate a user id.");
    }

    public boolean tenantExists(String id) {
        return tenants.existsById(id);
    }

    public String insertTenant(String name, String createdBy) {
        String id = allocateTenantId();
        newTransaction.executeWithoutResult(status -> {
            TenantEntity tenant = new TenantEntity();
            tenant.setId(id);
            tenant.setName(name);
            tenant.setCreatedAt(Instant.now());
            tenant.setCreatedBy(createdBy);
            tenant.setActive(true);
            tenants.saveAndFlush(tenant);
        });
        schemas.migrate(id);
        return id;
    }

    /** The runner configured for this tenant. Empty when the Server tab has not been saved. */
    public Optional<String> configuredRunnerUrl(String tenantId) {
        return serverConfigs.findById(tenantId)
                .map(TenantServerConfigEntity::getBaseUrl)
                .filter(url -> url != null && !url.isBlank());
    }

    /** The runner this tenant's orders are sent to. A missing URL stops execution. */
    public String runnerBaseUrl(String tenantId) {
        return configuredRunnerUrl(tenantId).orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT,
                "Configure the bulk order service URL for this tenant."));
    }

    public void saveServerBaseUrl(String tenantId, String baseUrl) {
        if (!tenants.existsById(tenantId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Unknown tenant.");
        }
        String url = normalizeRunnerUrl(baseUrl);
        TenantServerConfigEntity row = serverConfigs.findById(tenantId).orElseGet(TenantServerConfigEntity::new);
        row.setTenantId(tenantId);
        row.setBaseUrl(url);
        row.setUpdatedAt(Instant.now());
        serverConfigs.save(row);
    }

    static String normalizeRunnerUrl(String baseUrl) {
        String url = baseUrl == null ? "" : baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.length() > 300 || !(url.startsWith("http://") || url.startsWith("https://")) || url.length() < 10) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Enter the bulk order service URL.");
        }
        return url;
    }

    public Optional<String> tenantName(String tenantId) {
        return tenants.findById(tenantId).map(TenantEntity::getName);
    }

    private String allocateTenantId() {
        SecureRandom random = new SecureRandom();
        for (int attempt = 0; attempt < 8; attempt++) {
            String id = TenantIds.next(random);
            if (!tenants.existsById(id)) {
                return id;
            }
        }
        throw new IllegalStateException("Could not allocate a tenant id.");
    }

    public void insertPlan(String tenantId, int quota, int profiles) {
        TenantPlanEntity plan = new TenantPlanEntity();
        plan.setTenantId(tenantId);
        plan.setMonthlyOrderQuota(quota);
        plan.setDefaultChromeProfiles(profiles);
        plan.setMaxAttempts(3);
        plan.setMonthlyFee(BigDecimal.ZERO.setScale(2));
        plan.setCurrency("INR");
        plans.save(plan);
    }

    public void updateCommercial(String tenantId, int quota, int profiles, int attempts, BigDecimal monthlyFee, String currency) {
        TenantPlanEntity plan = plans.findById(tenantId).orElseThrow();
        plan.setMonthlyOrderQuota(quota);
        plan.setDefaultChromeProfiles(profiles);
        plan.setMaxAttempts(attempts);
        plan.setMonthlyFee(monthlyFee);
        plan.setCurrency(currency);
        plans.save(plan);
    }

    public void finishMailboxCheck(String tenantId, String status, String detail) {
        // Mailbox status is no longer stored on the tenant row.
    }

    public MailTarget mailTarget(String tenantId) {
        TenantEntity tenant = tenants.findById(tenantId).orElseThrow();
        return new MailTarget(tenant.getName(), "", "", "", "", "");
    }

    public MailboxRow mailboxForCheck(String tenantId) {
        return scope.call(tenantId, () -> mailboxes.findAll().stream().findFirst()
                .map(mailbox -> new MailboxRow(
                        mailbox.getId(), mailbox.getTenantId(), mailbox.getHost(), mailbox.getPort(),
                        mailbox.getUsername(), mailbox.getSecretCipher(), mailbox.getFolder()))
                .orElse(null));
    }

    public void setTenantActive(String tenantId, boolean active) {
        TenantEntity tenant = tenants.findById(tenantId).orElseThrow();
        tenant.setActive(active);
        tenants.save(tenant);
    }

    public boolean tenantActive(String tenantId) {
        return tenants.findById(tenantId).map(TenantEntity::isActive).orElse(false);
    }

    @Transactional
    public void replaceRates(String tenantId, List<Rate> rows) {
        rates.deleteByTenantId(tenantId);
        rates.flush();
        for (Rate row : rows) {
            TenantRateEntity rate = new TenantRateEntity();
            rate.setTenantId(tenantId);
            rate.setMarketplace(row.marketplace());
            rate.setPricePerOrder(row.pricePerOrder());
            rates.save(rate);
        }
    }

    public List<Map<String, Object>> rates(String tenantId) {
        return rates.findByTenantIdOrderByMarketplaceAsc(tenantId).stream().map(rate -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("marketplace", rate.getMarketplace());
            row.put("price_per_order", rate.getPricePerOrder());
            return row;
        }).toList();
    }

    public List<Map<String, Object>> commercialTenants() {
        return tenants.findAllByOrderByNameAsc().stream().map(tenant -> {
            TenantPlanEntity plan = plans.findById(tenant.getId()).orElseThrow();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", tenant.getId());
            row.put("name", tenant.getName());
            row.put("status", tenant.isActive() ? "ACTIVE" : "SUSPENDED");
            row.put("is_active", tenant.isActive());
            row.put("created_at", tenant.getCreatedAt());
            row.put("created_by", tenant.getCreatedBy());
            row.put("created_by_email", tenant.getCreatedBy() == null ? null : users.findById(tenant.getCreatedBy()).map(AppUserEntity::getEmail).orElse(null));
            row.put("monthly_order_quota", plan.getMonthlyOrderQuota());
            row.put("default_chrome_profiles", plan.getDefaultChromeProfiles());
            row.put("max_attempts", plan.getMaxAttempts());
            row.put("monthly_fee", plan.getMonthlyFee());
            row.put("currency", plan.getCurrency() == null ? "INR" : plan.getCurrency().trim());
            return row;
        }).toList();
    }

    public List<Map<String, Object>> allRates() {
        return rates.findAll().stream().map(rate -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tenant_id", rate.getTenantId());
            row.put("marketplace", rate.getMarketplace());
            row.put("price_per_order", rate.getPricePerOrder());
            return row;
        }).toList();
    }

    public List<Map<String, Object>> catalog() {
        return catalog.findAllByOrderByNameAsc().stream().map(this::catalogRow).toList();
    }

    public void insertCatalog(String code, String name, String baseUrl) {
        MarketplaceEntity market = new MarketplaceEntity();
        market.setCode(code);
        market.setName(name);
        market.setBaseUrl(baseUrl);
        market.setActive(true);
        catalog.save(market);
    }

    public void updateCatalog(String code, String name, String baseUrl, boolean active) {
        MarketplaceEntity market = catalog.findById(code).orElseThrow();
        market.setName(name);
        market.setBaseUrl(baseUrl);
        market.setActive(active);
        catalog.save(market);
    }

    public List<Map<String, Object>> tenantMarketplaces(String tenantId) {
        return catalog.findAllByOrderByNameAsc().stream().map(market -> {
            Optional<TenantMarketplaceConfigEntity> config = marketConfig.findByTenantIdAndMarketplace(tenantId, market.getCode());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", market.getCode());
            row.put("name", market.getName());
            row.put("catalog_active", market.isActive());
            row.put("catalog_url", market.getBaseUrl());
            row.put("base_url", config.map(TenantMarketplaceConfigEntity::getBaseUrl).orElse(null));
            row.put("enabled", config.map(TenantMarketplaceConfigEntity::isEnabled).orElse(false));
            return row;
        }).toList();
    }

    public boolean moduleEnabled(String tenantId, String marketplace) {
        if (tenantId == null || marketplace == null) {
            return false;
        }
        return marketConfig.findByTenantIdAndMarketplace(tenantId, marketplace.trim().toUpperCase(Locale.ROOT))
                .map(TenantMarketplaceConfigEntity::isEnabled)
                .orElse(false);
    }

    public List<Map<String, Object>> tenantUsers(String tenantId) {
        return users.findByTenantIdOrderByEmailAsc(tenantId).stream().map(user -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("user_id", user.getUserId());
            row.put("email", user.getEmail());
            row.put("user_type", user.getUserType());
            row.put("is_active", user.isActive());
            row.put("created_at", user.getCreatedAt());
            row.put("created_by", user.getCreatedBy());
            row.put("created_by_email", user.getCreatedBy() == null ? null : users.findById(user.getCreatedBy()).map(AppUserEntity::getEmail).orElse(null));
            return row;
        }).toList();
    }

    public void upsertMarketplace(UUID id, String tenantId, String marketplace, String baseUrl, boolean enabled) {
        TenantMarketplaceConfigEntity config = marketConfig.findByTenantIdAndMarketplace(tenantId, marketplace)
                .orElseGet(TenantMarketplaceConfigEntity::new);
        if (config.getId() == null) {
            config.setId(id);
            config.setTenantId(tenantId);
            config.setMarketplace(marketplace);
        }
        config.setBaseUrl(baseUrl);
        config.setEnabled(enabled);
        marketConfig.save(config);
    }

    public List<Map<String, Object>> marketplaces(String tenantId) {
        return marketConfig.findByTenantIdAndEnabledTrue(tenantId).stream()
                .filter(config -> catalog.findById(config.getMarketplace()).map(MarketplaceEntity::isActive).orElse(false))
                .sorted(Comparator.comparing(TenantMarketplaceConfigEntity::getMarketplace))
                .map(config -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("marketplace", config.getMarketplace());
                    row.put("base_url", config.getBaseUrl());
                    row.put("enabled", config.isEnabled());
                    return row;
                }).toList();
    }

    public Optional<String> baseUrl(String tenantId, String marketplace) {
        return marketConfig.findByTenantIdAndMarketplace(tenantId, marketplace)
                .filter(TenantMarketplaceConfigEntity::isEnabled)
                .map(TenantMarketplaceConfigEntity::getBaseUrl);
    }

    public int quota(String tenantId) {
        return plans.findById(tenantId).map(TenantPlanEntity::getMonthlyOrderQuota).orElse(0);
    }

    public int defaultProfiles(String tenantId) {
        return plans.findById(tenantId).map(TenantPlanEntity::getDefaultChromeProfiles).orElse(5);
    }

    public int maxAttempts(String tenantId) {
        return plans.findById(tenantId).map(TenantPlanEntity::getMaxAttempts).orElse(3);
    }

    public void setServerProfiles(UUID serverId, Integer profiles) {
        ExecutionServerEntity server = servers.findById(serverId).orElseThrow();
        server.setChromeProfiles(profiles);
        servers.save(server);
    }

    public List<Map<String, Object>> servers() {
        return servers.findAllByOrderByTenantIdAscBaseUrlAsc().stream().map(server -> {
            Map<String, Object> row = serverRow(server);
            row.put("tenant_id", server.getTenantId());
            row.put("version", server.getVersion());
            row.put("chrome_healthy", server.isChromeHealthy());
            return row;
        }).toList();
    }

    public List<Map<String, Object>> serversFor(String tenantId) {
        return servers.findByTenantIdOrderByBaseUrlAsc(tenantId).stream().map(this::serverRow).toList();
    }

    public List<Map<String, Object>> auditLog(String tenantId) {
        Map<String, String> names = new LinkedHashMap<>();
        tenants.findAll().forEach(tenant -> names.put(tenant.getId(), tenant.getName()));
        List<AuditLogEntity> entries = tenantId == null
                ? auditLog.findTop200ByOrderByCreatedAtDesc()
                : auditLog.findTop200ByTenantIdOrderByCreatedAtDesc(tenantId);
        return entries.stream().map(entry -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", entry.getId());
            row.put("tenant_id", entry.getTenantId());
            row.put("tenant_name", names.get(entry.getTenantId()));
            row.put("actor", entry.getActor());
            row.put("action", entry.getAction());
            row.put("detail", entry.getDetail());
            row.put("created_at", entry.getCreatedAt());
            return row;
        }).toList();
    }

    public boolean accountTaken(String tenantId, String marketplace, String loginId) {
        return scope.call(tenantId, () -> accounts.existsByMarketplaceAndLoginId(marketplace, loginId));
    }

    public UUID insertAccount(String tenantId, String marketplace, String label, String method, String loginId, String alias) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            MarketplaceAccountEntity account = new MarketplaceAccountEntity();
            account.setId(id);
            account.setAccountCode(AccountCodes.next(accounts::existsByAccountCode));
            account.setTenantId(tenantId);
            account.setMarketplace(marketplace);
            account.setLabel(label);
            account.setLoginMethod(method);
            account.setLoginId(loginId);
            account.setMailboxAlias(alias);
            account.setProfileKey(id.toString());
            account.setHealth("READY");
            account.setActive(true);
            account.setVerified(false);
            account.setCreatedAt(Instant.now());
            accounts.save(account);
            return id;
        });
    }

    public List<Map<String, Object>> accounts(String tenantId) {
        return scope.call(tenantId, () -> accounts.findAllByOrderByCreatedAtDesc().stream().map(account -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", account.getId());
            row.put("marketplace", account.getMarketplace());
            row.put("label", account.getLabel());
            row.put("login_method", account.getLoginMethod());
            row.put("login_id", account.getLoginId());
            row.put("mailbox_alias", account.getMailboxAlias());
            row.put("health", account.getHealth());
            row.put("active", account.isActive());
            row.put("verified", account.isVerified());
            return row;
        }).toList());
    }

    /** The row key for an account id. A stored UUID is still accepted. */
    public Optional<UUID> accountKey(String tenantId, String key) {
        return scope.call(tenantId, () -> {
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
        });
    }

    public boolean accountActive(String tenantId, UUID accountId) {
        return scope.call(tenantId, () -> accounts.findById(accountId).map(MarketplaceAccountEntity::isActive).orElse(false));
    }

    public boolean accountHasOrders(String tenantId, UUID accountId) {
        return scope.call(tenantId, () -> jobs.existsByAccountId(accountId));
    }

    public List<Map<String, Object>> ordersForAccount(String tenantId, UUID accountId, String marketplace) {
        return scope.call(tenantId, () -> jobs.ordersForAccount(accountId, marketplace).stream().map(row -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", row.getId());
            out.put("batch_id", row.getBatchId());
            out.put("status", row.getStatus());
            out.put("external_order_id", row.getExternalOrderId());
            out.put("failure_code", row.getFailureCode());
            out.put("product_url", row.getProductUrl());
            out.put("quantity", row.getQuantity());
            out.put("place_order", row.getPlaceOrder());
            out.put("created_at", row.getCreatedAt());
            out.put("finished_at", row.getFinishedAt());
            return out;
        }).toList());
    }

    public boolean setAccountActive(String tenantId, UUID accountId, boolean active) {
        return scope.call(tenantId, () -> {
            MarketplaceAccountEntity account = accounts.findById(accountId).orElse(null);
            if (account == null) {
                return false;
            }
            account.setActive(active);
            accounts.save(account);
            return true;
        });
    }

    public Optional<AccountRef> account(String tenantId, UUID accountId) {
        return scope.call(tenantId, () -> accounts.findById(accountId).map(account -> new AccountRef(
                account.getId(), account.getMarketplace(), account.getLoginMethod(), account.getLoginId(),
                account.getProfileKey(), account.getTenantId())));
    }

    public Optional<UUID> accountForAlias(String tenantId, String alias) {
        return scope.call(tenantId, () -> accounts.idsForAlias(alias).stream().findFirst());
    }

    /** Matches a mail recipient to the account it was sent for. */
    public Optional<UUID> accountForRecipient(String tenantId, String to) {
        return scope.call(tenantId, () -> {
            for (String key : MailParser.recipientKeys(to)) {
                List<UUID> ids = accounts.idsForAlias(key);
                if (!ids.isEmpty()) {
                    return Optional.of(ids.get(0));
                }
            }
            return Optional.empty();
        });
    }

    public UUID insertAddress(String tenantId, UUID accountId, String name, String line, String pincode) {
        return scope.call(tenantId, () -> saveAddress(tenantId, accountId, name, line, pincode));
    }

    public List<Map<String, Object>> addresses(String tenantId, UUID accountId) {
        return scope.call(tenantId, () -> addresses.findByAccountIdOrderByRecipientNameAsc(accountId).stream().map(address -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", address.getId());
            row.put("recipient_name", address.getRecipientName());
            row.put("address_line", address.getAddressLine());
            row.put("pincode", address.getPincode());
            return row;
        }).toList());
    }

    public Optional<String> addressName(String tenantId, UUID addressId) {
        return scope.call(tenantId, () -> addresses.findById(addressId).map(AccountAddressEntity::getRecipientName));
    }

    public void replaceCaptured(String tenantId, UUID accountId, List<Captured> captured) {
        scope.run(tenantId, () -> {
            addresses.deleteByAccountId(accountId);
            addresses.flush();
            for (Captured row : captured) {
                saveAddress(tenantId, accountId, row.name(), row.line(), row.pincode());
            }
        });
    }

    /**
     * Keeps one watched inbox per address. A second Google account is added
     * beside the first, so every connected inbox is read for codes.
     */
    public UUID insertMailbox(String tenantId, String host, int port, String username, String cipher, String folder) {
        return scope.call(tenantId, () -> {
            String login = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
            TenantMailboxEntity mailbox = mailboxes.findAll().stream()
                    .filter(row -> login.equalsIgnoreCase(row.getUsername()))
                    .findFirst()
                    .orElseGet(TenantMailboxEntity::new);
            if (mailbox.getId() == null) {
                mailbox.setId(UUID.randomUUID());
                mailbox.setTenantId(tenantId);
            }
            mailbox.setHost(host);
            mailbox.setPort(port);
            mailbox.setUsername(login);
            mailbox.setSecretCipher(cipher);
            mailbox.setFolder(folder);
            mailbox.setEnabled(true);
            mailboxes.save(mailbox);
            return mailbox.getId();
        });
    }

    public void removeMailbox(String tenantId, String username) {
        scope.run(tenantId, () -> {
            String login = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
            mailboxes.findAll().stream()
                    .filter(row -> login.equalsIgnoreCase(row.getUsername()))
                    .forEach(mailboxes::delete);
        });
    }

    public List<Map<String, Object>> mailboxes(String tenantId) {
        return scope.call(tenantId, () -> mailboxes.findAll().stream().map(mailbox -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", mailbox.getId());
            row.put("host", mailbox.getHost());
            row.put("port", mailbox.getPort());
            row.put("username", mailbox.getUsername());
            row.put("folder", mailbox.getFolder());
            row.put("enabled", mailbox.isEnabled());
            return row;
        }).toList());
    }

    public List<MailboxRow> enabledMailboxes() {
        List<MailboxRow> rows = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            scope.call(tenant.getId(), () -> {
                mailboxes.findByEnabledTrue().forEach(mailbox -> rows.add(new MailboxRow(
                        mailbox.getId(), mailbox.getTenantId(), mailbox.getHost(), mailbox.getPort(),
                        mailbox.getUsername(), mailbox.getSecretCipher(), mailbox.getFolder())));
                return null;
            });
        }
        return rows;
    }

    public UUID insertCard(String tenantId, String label, String last4, String expiry, String holder, String pan, String cvv, String pin) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            VirtualCardEntity card = new VirtualCardEntity();
            card.setId(id);
            card.setTenantId(tenantId);
            card.setLabel(label);
            card.setLast4(last4);
            card.setExpiry(expiry);
            card.setCardholder(holder);
            card.setPanCipher(pan);
            card.setCvvCipher(cvv);
            card.setPinCipher(pin);
            card.setActive(true);
            card.setCreatedAt(Instant.now());
            cards.save(card);
            return id;
        });
    }

    public List<Map<String, Object>> cards(String tenantId) {
        return scope.call(tenantId, () -> cards.findAllByOrderByCreatedAtDesc().stream().map(card -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", card.getId());
            row.put("label", card.getLabel());
            row.put("last4", card.getLast4());
            row.put("expiry", card.getExpiry());
            row.put("cardholder", card.getCardholder());
            row.put("active", card.isActive());
            return row;
        }).toList());
    }

    public Optional<CardSecret> card(String tenantId, UUID id) {
        return scope.call(tenantId, () -> cards.findByIdAndActiveTrue(id).map(secret -> new CardSecret(
                secret.getPanCipher(), secret.getCvvCipher(), secret.getPinCipher(), secret.getExpiry(),
                secret.getCardholder(), secret.getLast4(), secret.getTenantId())));
    }

    public UUID insertBatch(String tenantId, String marketplace, String productUrl, int quantity, boolean placeOrder, String status) {
        return scope.call(tenantId, () -> {
            UUID id = UUID.randomUUID();
            OrderBatchEntity batch = new OrderBatchEntity();
            batch.setId(id);
            batch.setTenantId(tenantId);
            batch.setMarketplace(marketplace);
            batch.setProductUrl(productUrl);
            batch.setQuantity(quantity);
            batch.setPlaceOrder(placeOrder);
            batch.setStatus(status);
            batch.setCreatedAt(Instant.now());
            batches.save(batch);
            return id;
        });
    }

    public void insertJob(UUID id, UUID batchId, String tenantId, UUID accountId, UUID addressId, UUID cardId, String key,
                          boolean validation, String status) {
        scope.run(tenantId, () -> {
            OrderJobEntity job = new OrderJobEntity();
            job.setId(id);
            job.setBatchId(batchId);
            job.setTenantId(tenantId);
            job.setAccountId(accountId);
            job.setAddressId(addressId);
            job.setCardId(cardId);
            job.setIdempotencyKey(key);
            job.setStatus(status);
            job.setPriority(0);
            job.setScheduledAt(Instant.now());
            job.setAttempt(0);
            job.setValidation(validation);
            Instant now = Instant.now();
            job.setCreatedAt(now);
            job.setUpdatedAt(now);
            jobs.save(job);
        });
    }

    public Map<String, Object> batch(String tenantId, UUID id) {
        return scope.call(tenantId, () -> batches.findById(id).map(this::batchRow).orElseGet(Map::of));
    }

    public Map<String, Object> batchCounts(String tenantId, UUID batchId) {
        return scope.call(tenantId, () -> {
            long total = jobs.countByBatchId(batchId);
            long completed = jobs.countByBatchIdAndStatus(batchId, "COMPLETED");
            long terminal = jobs.countByBatchIdAndStatusIn(batchId, TERMINAL);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("total", total);
            row.put("terminal", terminal);
            row.put("completed", completed);
            row.put("failed", terminal - completed);
            return row;
        });
    }

    public List<Map<String, Object>> batches(String tenantId) {
        return scope.call(tenantId, () -> batches.findAllByOrderByCreatedAtDesc().stream().map(batch -> {
            Map<String, Object> row = batchRow(batch);
            row.put("jobs", jobs.countByBatchId(batch.getId()));
            row.put("held", jobs.countByBatchIdAndStatus(batch.getId(), "HELD"));
            row.put("completed", jobs.countByBatchIdAndStatus(batch.getId(), "COMPLETED"));
            row.put("terminal", jobs.countByBatchIdAndStatusIn(batch.getId(), TERMINAL));
            return row;
        }).toList());
    }

    /**
     * Lets a draft order go. Every held job joins the queue and the batch opens,
     * which is the point the workers can pick it up.
     */
    public int releaseBatch(String tenantId, UUID batchId) {
        return scope.call(tenantId, () -> {
            OrderBatchEntity batch = batches.findById(batchId).orElse(null);
            if (batch == null || !"DRAFT".equals(batch.getStatus())) {
                return 0;
            }
            Instant now = Instant.now();
            int released = 0;
            for (OrderJobEntity job : jobs.findByBatchId(batchId)) {
                if (!"HELD".equals(job.getStatus())) {
                    continue;
                }
                job.setStatus("QUEUED");
                job.setScheduledAt(now);
                job.setUpdatedAt(now);
                jobs.save(job);
                released++;
            }
            batch.setStatus("OPEN");
            batches.save(batch);
            return released;
        });
    }

    /** Removes a draft order and the jobs held under it. */
    public boolean deleteDraftBatch(String tenantId, UUID batchId) {
        return scope.call(tenantId, () -> {
            OrderBatchEntity batch = batches.findById(batchId).orElse(null);
            if (batch == null || !"DRAFT".equals(batch.getStatus())) {
                return false;
            }
            List<OrderJobEntity> held = jobs.findByBatchId(batchId);
            if (held.stream().anyMatch(job -> !"HELD".equals(job.getStatus()))) {
                return false;
            }
            jobs.deleteAll(held);
            batches.delete(batch);
            return true;
        });
    }

    public List<Map<String, Object>> steps(String tenantId, UUID jobId) {
        return scope.call(tenantId, () -> steps.findByJobIdOrderBySequenceAsc(jobId).stream().map(step -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sequence", step.getSequence());
            row.put("outcome", step.getOutcome());
            row.put("message", step.getMessage());
            row.put("created_at", step.getCreatedAt());
            return row;
        }).toList());
    }

    public List<Map<String, Object>> jobs(String tenantId, UUID batchId) {
        return scope.call(tenantId, () -> jobs.rowsForBatch(batchId).stream().map(job -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", job.getId());
            row.put("status", job.getStatus());
            row.put("attempt", job.getAttempt());
            row.put("external_order_id", job.getExternalOrderId());
            row.put("card_last4", job.getCardLast4());
            row.put("failure_code", job.getFailureCode());
            row.put("reported_via", job.getReportedVia());
            row.put("account_label", job.getAccountLabel());
            row.put("login_id", job.getLoginId());
            return row;
        }).toList());
    }

    public int ordersThisMonth(String tenantId) {
        return scope.call(tenantId, sql::ordersThisMonth);
    }

    public void insertOtp(String tenantId, UUID accountId, String alias, String code) {
        scope.run(tenantId, () -> {
            OtpMessageEntity message = new OtpMessageEntity();
            message.setId(UUID.randomUUID());
            message.setTenantId(tenantId);
            message.setAccountId(accountId);
            message.setAlias(alias);
            message.setCode(code);
            message.setReceivedAt(Instant.now());
            otpMessages.save(message);
        });
    }

    public Optional<OtpRow> claimOtp(String tenantId, UUID accountId, Instant since) {
        return scope.call(tenantId, () -> {
            TenantSql.ClaimedOtp claimed = sql.claimOtp(accountId, since);
            return claimed == null ? Optional.empty() : Optional.of(new OtpRow(claimed.code(), claimed.receivedAt()));
        });
    }

    public void insertTracking(String tenantId, String orderId, String type, String summary) {
        scope.run(tenantId, () -> {
            OrderTrackingEventEntity event = new OrderTrackingEventEntity();
            event.setId(UUID.randomUUID());
            event.setTenantId(tenantId);
            event.setJobId(jobs.findFirstByExternalOrderId(orderId).map(OrderJobEntity::getId).orElse(null));
            event.setExternalOrderId(orderId);
            event.setEventType(type);
            event.setSummary(summary);
            event.setOccurredAt(Instant.now());
            tracking.save(event);
        });
    }

    public List<Map<String, Object>> tracking(String tenantId, String externalOrderId) {
        return scope.call(tenantId, () -> {
            List<OrderTrackingEventEntity> events = externalOrderId == null || externalOrderId.isBlank()
                    ? tracking.findAllByOrderByOccurredAtDesc()
                    : tracking.findByExternalOrderIdOrderByOccurredAtDesc(externalOrderId);
            return events.stream().map(event -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("event_type", event.getEventType());
                row.put("summary", event.getSummary());
                row.put("external_order_id", event.getExternalOrderId());
                row.put("occurred_at", event.getOccurredAt());
                return row;
            }).toList();
        });
    }

    public List<Map<String, Object>> monthUsage() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            scope.call(tenant.getId(), () -> {
                Object[] counts = sql.monthUsage();
                long placed = number(counts[0]);
                long failed = number(counts[1]);
                if (placed > 0) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("tenant_id", tenant.getId());
                    row.put("placed", placed);
                    row.put("failed", failed);
                    rows.add(row);
                }
                return null;
            });
        }
        return rows;
    }

    public List<Map<String, Object>> completedThisMonth() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            scope.call(tenant.getId(), () -> {
                for (Object[] market : sql.completedThisMonth()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("tenant_id", tenant.getId());
                    row.put("marketplace", market[0]);
                    row.put("completed", number(market[1]));
                    rows.add(row);
                }
                return null;
            });
        }
        return rows;
    }

    public List<Map<String, Object>> adminJobs(String tenantId, String status) {
        String filter = status == null ? "" : status;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            if (tenantId != null && !tenant.getId().equals(tenantId)) {
                continue;
            }
            scope.call(tenant.getId(), () -> {
                for (Views.AdminJobRow job : jobs.adminRows(filter, PageRequest.of(0, 200))) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", job.getId());
                    row.put("status", job.getStatus());
                    row.put("failure_code", job.getFailureCode());
                    row.put("created_at", job.getCreatedAt());
                    row.put("external_order_id", job.getExternalOrderId());
                    row.put("tenant_id", tenant.getId());
                    row.put("tenant_name", tenant.getName());
                    row.put("marketplace", job.getMarketplace());
                    row.put("account_label", job.getAccountLabel());
                    row.put("login_id", job.getLoginId());
                    rows.add(row);
                }
                return null;
            });
        }
        rows.sort(Comparator.comparing((Map<String, Object> row) -> (Instant) row.get("created_at")).reversed());
        return rows.size() > 200 ? new ArrayList<>(rows.subList(0, 200)) : rows;
    }

    public List<Map<String, Object>> issues() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            scope.call(tenant.getId(), () -> {
                for (Views.IssueRow issue : jobs.issues(PageRequest.of(0, 40))) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", issue.getId());
                    row.put("status", issue.getStatus());
                    row.put("failure_code", issue.getFailureCode());
                    row.put("updated_at", issue.getUpdatedAt());
                    row.put("tenant_name", tenant.getName());
                    row.put("marketplace", issue.getMarketplace());
                    rows.add(row);
                }
                return null;
            });
        }
        rows.sort(Comparator.comparing((Map<String, Object> row) -> (Instant) row.get("updated_at")).reversed());
        return rows.size() > 40 ? new ArrayList<>(rows.subList(0, 40)) : rows;
    }

    public List<String> tenantsWithQueuedJobs() {
        List<String> ids = new ArrayList<>();
        for (TenantEntity tenant : tenants.findAll()) {
            Boolean queued = scope.call(tenant.getId(), () -> jobs.existsByStatus("QUEUED"));
            if (Boolean.TRUE.equals(queued)) {
                ids.add(tenant.getId());
            }
        }
        return ids;
    }

    public int closeBatch(String tenantId, UUID batchId, String status) {
        return scope.call(tenantId, () -> {
            int closed = batches.close(batchId, status, Instant.now());
            if (closed > 0) {
                OutboxEventEntity event = new OutboxEventEntity();
                event.setBatchId(batchId);
                event.setEventType("BatchCompleted");
                event.setPayload(status);
                event.setCreatedAt(Instant.now());
                outbox.save(event);
            }
            return closed;
        });
    }

    private UUID saveAddress(String tenantId, UUID accountId, String name, String line, String pincode) {
        UUID id = UUID.randomUUID();
        AccountAddressEntity address = new AccountAddressEntity();
        address.setId(id);
        address.setAccountId(accountId);
        address.setTenantId(tenantId);
        address.setRecipientName(name);
        address.setAddressLine(line);
        address.setPincode(pincode);
        address.setSelectedOnSite(false);
        addresses.save(address);
        return id;
    }

    private Map<String, Object> catalogRow(MarketplaceEntity market) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", market.getCode());
        row.put("name", market.getName());
        row.put("base_url", market.getBaseUrl());
        row.put("active", market.isActive());
        return row;
    }

    private Map<String, Object> serverRow(ExecutionServerEntity server) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", server.getId());
        row.put("base_url", server.getBaseUrl());
        row.put("chrome_profiles", server.getChromeProfiles());
        row.put("total_slots", server.getTotalSlots());
        row.put("status", server.getStatus());
        row.put("last_seen_at", server.getLastSeenAt());
        return row;
    }

    private Map<String, Object> batchRow(OrderBatchEntity batch) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", batch.getId());
        row.put("tenant_id", batch.getTenantId());
        row.put("marketplace", batch.getMarketplace());
        row.put("product_url", batch.getProductUrl());
        row.put("quantity", batch.getQuantity());
        row.put("place_order", batch.isPlaceOrder());
        row.put("status", batch.getStatus());
        row.put("created_at", batch.getCreatedAt());
        row.put("closed_at", batch.getClosedAt());
        return row;
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    public record MailTarget(String name, String email, String provider, String directoryId, String clientId, String secretCipher) {
    }

    public record MailboxRow(UUID id, String tenantId, String host, int port, String username, String secretCipher, String folder) {
    }

    public record CardSecret(String pan, String cvv, String pin, String expiry, String holder, String last4, String tenantId) {
    }

    public record AccountRef(UUID id, String marketplace, String loginMethod, String loginId, String profileKey, String tenantId) {
    }

    public record OtpRow(String code, Instant receivedAt) {
    }

    public record Captured(String name, String line, String pincode) {
    }

    public record Rate(String marketplace, BigDecimal pricePerOrder) {
    }

    public void saveOAuthState(String state, String tenantId, String actor, String verifier, Instant expiresAt) {
        GoogleOAuthStateEntity row = new GoogleOAuthStateEntity();
        row.setState(state);
        row.setTenantId(tenantId);
        row.setActor(actor);
        row.setCodeVerifier(verifier);
        row.setCreatedAt(Instant.now());
        row.setExpiresAt(expiresAt);
        oauthStates.save(row);
    }

    @Transactional
    public Optional<OAuthState> consumeOAuthState(String state) {
        GoogleOAuthStateEntity row = oauthStates.findById(state).orElse(null);
        if (row == null || row.getUsedAt() != null || row.getExpiresAt().isBefore(Instant.now())) {
            return Optional.empty();
        }
        row.setUsedAt(Instant.now());
        oauthStates.save(row);
        return Optional.of(new OAuthState(row.getTenantId(), row.getActor(), row.getCodeVerifier()));
    }

    public void dropExpiredOAuthStates() {
        oauthStates.deleteByExpiresAtBefore(Instant.now());
    }

    public Optional<InboxBinding> inboxFor(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return inboxes.findById(email.trim().toLowerCase(Locale.ROOT))
                .map(row -> new InboxBinding(row.getEmail(), row.getTenantId(), row.getConnectionId()));
    }

    public Optional<InboxBinding> inboxForTenant(String tenantId) {
        return inboxes.findByTenantId(tenantId)
                .map(row -> new InboxBinding(row.getEmail(), row.getTenantId(), row.getConnectionId()));
    }

    /**
     * Binds one inbox to one tenant. Returns empty when the address already
     * belongs to a different tenant.
     */
    public Optional<InboxBinding> bindInbox(String email, String tenantId, UUID connectionId) {
        String address = email.trim().toLowerCase(Locale.ROOT);
        GoogleInboxRegistryEntity existing = inboxes.findById(address).orElse(null);
        if (existing != null && !tenantId.equals(existing.getTenantId())) {
            return Optional.empty();
        }
        inboxes.findByTenantId(tenantId).ifPresent(previous -> {
            if (!address.equals(previous.getEmail())) {
                inboxes.delete(previous);
            }
        });
        GoogleInboxRegistryEntity row = existing == null ? new GoogleInboxRegistryEntity() : existing;
        row.setEmail(address);
        row.setTenantId(tenantId);
        row.setConnectionId(connectionId);
        if (row.getCreatedAt() == null) {
            row.setCreatedAt(Instant.now());
        }
        inboxes.save(row);
        return Optional.of(new InboxBinding(address, tenantId, connectionId));
    }

    public void unbindInbox(String tenantId, UUID connectionId) {
        inboxes.findByTenantId(tenantId).ifPresent(row -> {
            if (connectionId.equals(row.getConnectionId())) {
                inboxes.delete(row);
            }
        });
    }

    public List<String> tenantIds() {
        return tenants.findAll().stream().map(TenantEntity::getId).toList();
    }

    public record OAuthState(String tenantId, String actor, String codeVerifier) {
    }

    public record InboxBinding(String email, String tenantId, UUID connectionId) {
    }
}
