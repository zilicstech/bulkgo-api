package com.bulkorder.api.dispatch;

import com.bulkorder.api.domain.ExecutionServerEntity;
import com.bulkorder.api.domain.ExecutionServerRepository;
import com.bulkorder.api.domain.OrderJobEntity;
import com.bulkorder.api.domain.OrderJobRepository;
import com.bulkorder.api.domain.TenantEntity;
import com.bulkorder.api.domain.TenantMarketplaceConfigEntity;
import com.bulkorder.api.domain.TenantMarketplaceConfigRepository;
import com.bulkorder.api.domain.TenantRepository;
import com.bulkorder.api.domain.TenantSql;
import com.bulkorder.api.domain.Views;
import com.bulkorder.api.progress.BatchStreams;
import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.tenancy.TenantScope;
import com.bulkorder.api.vault.SecretVault;
import com.bulkorder.api.vault.Totp;
import com.bulkorder.api.vault.VirtualCardProvider;
import com.bulkorder.api.wire.HmacTokens;
import com.bulkorder.api.wire.Wire;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DispatchService {
    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);

    private final ExecutionServerRepository servers;
    private final OrderJobRepository jobs;
    private final TenantRepository tenants;
    private final TenantSql sql;
    private final TenantScope scope;
    private final PlatformStore store;
    private final TenantModuleStore modules;
    private final TenantMarketplaceConfigRepository marketConfig;
    private final SecretVault vault;
    private final BatchStreams streams;
    private final VirtualCardProvider cards;
    private final FlipkartOrderService flipkartOrders;
    private final String bootstrapSecret;
    private final String workerBaseUrl;
    private final UUID runnerId;
    private final TransactionTemplate claimTx;
    private final RestClient http = RestClient.create();
    private final ObjectMapper json = new ObjectMapper();

    public DispatchService(
            ExecutionServerRepository servers,
            OrderJobRepository jobs,
            TenantRepository tenants,
            TenantSql sql,
            TenantScope scope,
            PlatformStore store,
            TenantModuleStore modules,
            TenantMarketplaceConfigRepository marketConfig,
            SecretVault vault,
            BatchStreams streams,
            VirtualCardProvider cards,
            FlipkartOrderService flipkartOrders,
            PlatformTransactionManager transactions,
            @Value("${internal.bootstrap-secret}") String bootstrapSecret,
            @Value("${worker.base-url}") String workerBaseUrl,
            @Value("${worker.server-id}") UUID runnerId) {
        this.servers = servers;
        this.jobs = jobs;
        this.tenants = tenants;
        this.sql = sql;
        this.scope = scope;
        this.store = store;
        this.modules = modules;
        this.marketConfig = marketConfig;
        this.vault = vault;
        this.streams = streams;
        this.cards = cards;
        this.flipkartOrders = flipkartOrders;
        this.bootstrapSecret = bootstrapSecret;
        this.workerBaseUrl = workerBaseUrl;
        this.runnerId = runnerId;
        this.claimTx = new TransactionTemplate(transactions);
        this.claimTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public boolean authorized(UUID serverId, byte[] payload, String signature, boolean registering) {
        if (registering && HmacTokens.matches(bootstrapSecret, payload, signature)) {
            return true;
        }
        if (serverId == null) {
            return false;
        }
        return servers.findById(serverId)
                .map(server -> HmacTokens.matches(server.getHmacSecret(), payload, signature))
                .orElse(false);
    }

    public String tenantOf(UUID serverId) {
        return servers.findById(serverId).orElseThrow().getTenantId();
    }

    /** Points the local runner at the tenant whose order it is about to open. */
    public void useTenant(String tenantId) {
        ExecutionServerEntity server = servers.findById(runnerId).orElse(null);
        if (server == null) {
            server = new ExecutionServerEntity();
            server.setId(runnerId);
            server.setTenantId(tenantId);
            server.setBaseUrl(workerBaseUrl);
            server.setTotalSlots(1);
            server.setChromeProfiles(1);
            server.setHmacSecret(bootstrapSecret);
            server.setVersion("local");
            server.setChromeHealthy(true);
            server.setStatus("ONLINE");
            server.setLastSeenAt(Instant.now());
            servers.save(server);
            return;
        }
        if (tenantId.equals(server.getTenantId())) {
            return;
        }
        server.setTenantId(tenantId);
        server.setLastSeenAt(Instant.now());
        servers.save(server);
    }

    public Wire.WorkResponse register(Wire.RegisterRequest request) {
        return scope.call(request.tenantId(), () -> {
            ExecutionServerEntity server = servers.findById(request.serverId()).orElseGet(ExecutionServerEntity::new);
            if (server.getId() == null) {
                server.setTenantId(request.tenantId());
            }
            server.setId(request.serverId());
            server.setBaseUrl(request.baseUrl());
            server.setTotalSlots(request.totalSlots());
            server.setHmacSecret(request.hmacSecret());
            server.setVersion(request.version());
            server.setChromeHealthy(request.chromeHealthy());
            server.setStatus("ONLINE");
            server.setLastSeenAt(Instant.now());
            servers.save(server);
            int cap = effective(server);
            return new Wire.WorkResponse(cap, List.of(), claimAndLoad(server.getId(), cap));
        });
    }

    public Wire.WorkResponse poll(UUID serverId, int freeSlots) {
        String tenantId = tenantOf(serverId);
        return scope.call(tenantId, () -> {
            ExecutionServerEntity server = servers.findById(serverId).orElseThrow();
            server.setLastSeenAt(Instant.now());
            server.setIdlePollAt(Instant.now());
            server.setStatus("ONLINE");
            int cap = effective(server);
            int room = Math.max(0, Math.min(freeSlots, cap));
            List<Wire.JobSpec> next = room == 0 ? List.of() : claimAndLoad(serverId, room);
            return new Wire.WorkResponse(cap, cancelled(serverId), next);
        });
    }

    public void heartbeat(UUID serverId, UUID jobId) {
        String tenantId = tenantOf(serverId);
        scope.run(tenantId, () -> sql.touchHeld(jobId, serverId));
    }

    public void events(String tenantId, UUID jobId, List<Wire.StepEvent> events) {
        scope.run(tenantId, () -> {
            for (Wire.StepEvent event : events) {
                Instant occurred = event.occurredAt() == null ? Instant.now() : event.occurredAt();
                sql.insertStep(jobId, event.sequence(), event.outcome(), trim(event.message()), occurred);
                flipkartOrders.noteAwaiting(tenantId, jobId, event.message());
            }
            sql.touchRunning(jobId);
            flipkartOrders.noteRunning(tenantId, jobId);
        });
    }

    public Wire.JobResultResponse result(UUID serverId, UUID jobId, Wire.JobResult result) {
        String tenantId = tenantOf(serverId);
        return scope.call(tenantId, () -> {
            int updated = sql.complete(jobId, serverId, result.terminalStatus(), result.externalOrderId(),
                    blank(result.cardLast4()), result.failureCode(), result.finishedAt());
            UUID batchId = jobs.findById(jobId).map(OrderJobEntity::getBatchId).orElse(null);
            if (updated > 0) {
                flipkartOrders.noteResult(tenantId, jobId, result.terminalStatus(), result.failureCode(), result.externalOrderId(), result.chargedAmount());
                closeIfDone(tenantId, batchId);
            }
            ExecutionServerEntity server = servers.findById(serverId).orElseThrow();
            int cap = effective(server);
            int free = Math.max(0, cap - inflight(serverId));
            List<Wire.JobSpec> next = updated > 0 && free > 0 ? claimAndLoad(serverId, free) : List.of();
            return new Wire.JobResultResponse(next, cap, cancelled(serverId));
        });
    }

    public void pushTenant(String tenantId) {
        for (ExecutionServerEntity server : servers.onlineSince(tenantId, Instant.now().minus(2, ChronoUnit.MINUTES))) {
            pushServer(tenantId, server);
        }
    }

    @Scheduled(fixedDelay = 30000)
    public void reap() {
        for (TenantEntity tenant : tenants.findAll()) {
            int attempts = store.maxAttempts(tenant.getId());
            scope.run(tenant.getId(), () -> {
                List<UUID> batches = sql.reapExpired(attempts);
                sql.failPastDeadline();
                batches.stream().distinct().forEach(batchId -> closeIfDone(tenant.getId(), batchId));
            });
            modules.releaseStuckBills(tenant.getId(), Instant.now().minus(15, ChronoUnit.MINUTES));
        }
        store.tenantsWithQueuedJobs().forEach(this::pushTenant);
    }

    public Wire.PaymentMaterial payment(UUID serverId, UUID jobId) {
        String tenantId = tenantOf(serverId);
        UUID cardId = scope.call(tenantId, () -> jobs.findById(jobId)
                .filter(job -> serverId.equals(job.getAssignedServerId()))
                .map(OrderJobEntity::getCardId)
                .orElse(null));
        if (cardId == null) {
            throw new IllegalStateException("This job has no card.");
        }
        Wire.PaymentMaterial material = cards.material(tenantId, cardId);
        store.audit(tenantId, serverId.toString(), "PAYMENT_ISSUED", cards.name() + " job " + jobId + " card " + material.last4());
        return new Wire.PaymentMaterial(
                material.pan(),
                material.expiry(),
                material.cvv(),
                material.cardholder(),
                material.pin(),
                material.last4(),
                flipkartOrders.cardBalance(tenantId, jobId));
    }

    public UUID accountOf(String tenantId, UUID jobId) {
        return scope.call(tenantId, () -> jobs.findById(jobId).map(OrderJobEntity::getAccountId).orElseThrow());
    }

    /** The login, password, and current authenticator code for one job's account. */
    public Wire.SignInMaterial signIn(UUID serverId, UUID jobId) {
        String tenantId = tenantOf(serverId);
        UUID accountId = scope.call(tenantId, () -> jobs.findById(jobId)
                .filter(job -> serverId.equals(job.getAssignedServerId()))
                .map(OrderJobEntity::getAccountId)
                .orElse(null));
        if (accountId == null) {
            throw new IllegalStateException("This job is not running on this server.");
        }
        return signInFor(tenantId, serverId, accountId);
    }

    public Wire.SignInMaterial signInFor(String tenantId, UUID serverId, UUID accountId) {
        TenantModuleStore.AccountSecrets secrets = modules.accountSecrets(tenantId, accountId)
                .orElseThrow(() -> new IllegalStateException("Unknown account."));
        String password = secrets.secretCipher() == null || secrets.secretCipher().isBlank()
                ? ""
                : vault.decrypt(secrets.secretCipher());
        String code = secrets.totpCipher() == null || secrets.totpCipher().isBlank()
                ? ""
                : Totp.code(vault.decrypt(secrets.totpCipher()));
        store.audit(tenantId, serverId.toString(), "SIGNIN_ISSUED", secrets.loginId());
        return new Wire.SignInMaterial(
                secrets.loginMethod(),
                secrets.loginId(),
                password,
                code,
                Totp.secondsLeft());
    }

    /** Funded bills this worker may pay now, newest run first. */
    public Wire.BillWork claimBills(UUID serverId, int limit) {
        String tenantId = tenantOf(serverId);
        String baseUrl = amazonBaseUrl(tenantId);
        List<Wire.BillSpec> specs = new ArrayList<>();
        for (TenantModuleStore.BillClaim claim : modules.claimBills(tenantId, limit)) {
            specs.add(new Wire.BillSpec(
                    claim.billId(),
                    claim.batchRef(),
                    claim.category(),
                    claim.biller(),
                    claim.consumerNumber(),
                    claim.customerName(),
                    claim.amount(),
                    new Wire.AccountRef(claim.accountId(), claim.loginMethod(), claim.loginId(), claim.profileKey()),
                    baseUrl));
        }
        if (!specs.isEmpty()) {
            store.audit(tenantId, serverId.toString(), "BILLS_CLAIMED", specs.size() + " bills");
        }
        return new Wire.BillWork(specs);
    }

    public void finishBill(UUID serverId, UUID billId, Wire.BillResult result) {
        String tenantId = tenantOf(serverId);
        boolean saved = modules.finishBill(tenantId, billId, result.status(), result.reference(), result.detail());
        if (saved) {
            store.audit(tenantId, serverId.toString(), "BILL_" + result.status(), billId.toString());
        }
    }

    private String amazonBaseUrl(String tenantId) {
        return marketConfig.findByTenantIdAndMarketplace(tenantId, "AMAZON")
                .map(TenantMarketplaceConfigEntity::getBaseUrl)
                .filter(url -> url != null && !url.isBlank())
                .orElse("https://www.amazon.in");
    }

    private void pushServer(String tenantId, ExecutionServerEntity server) {
        List<Wire.JobSpec> claimed = scope.call(tenantId, () -> {
            int free = effective(server) - inflight(server.getId());
            return free <= 0 ? List.of() : claimAndLoad(server.getId(), free);
        });
        if (claimed.isEmpty()) {
            return;
        }
        try {
            byte[] body = json.writeValueAsBytes(new Wire.ExecuteBatchRequest(claimed));
            http.post().uri(store.runnerBaseUrl(tenantId) + "/execute/batch")
                    .header("X-Server-Id", server.getId().toString())
                    .header("X-Signature", HmacTokens.sign(server.getHmacSecret(), body))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Push to {} failed: {}", server.getBaseUrl(), ex.getMessage());
            scope.run(tenantId, () -> claimed.forEach(job -> sql.release(job.jobId())));
        }
    }

    private List<Wire.JobSpec> claimAndLoad(UUID serverId, int slots) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            UUID id;
            try {
                id = claimTx.execute(status -> sql.claimOne(serverId));
            } catch (DataIntegrityViolationException ex) {
                continue;
            }
            if (id == null) {
                break;
            }
            ids.add(id);
        }
        String tenantId = tenantOf(serverId);
        List<Wire.JobSpec> specs = new ArrayList<>();
        for (UUID id : ids) {
            specs.add(load(tenantId, id));
        }
        return specs;
    }

    public List<Wire.JobSpec> specs(String tenantId, List<UUID> jobIds) {
        return scope.call(tenantId, () -> {
            List<Wire.JobSpec> specs = new ArrayList<>();
            for (UUID jobId : jobIds) {
                specs.add(load(tenantId, jobId));
            }
            return specs;
        });
    }

    private Wire.JobSpec load(String tenantId, UUID jobId) {
        Views.JobSpecRow row = jobs.spec(jobId);
        OrderJobEntity job = jobs.findById(jobId).orElse(null);
        UUID batchId = job == null ? null : job.getBatchId();
        boolean cancel = job != null && job.getIdempotencyKey() != null && job.getIdempotencyKey().startsWith("cancel:");
        FlipkartOrderService.Placement placement = flipkartOrders.placement(tenantId, batchId);
        return new Wire.JobSpec(
                row.getId(),
                row.getIdempotencyKey(),
                row.getMarketplace(),
                row.getBaseUrl() == null || row.getBaseUrl().isBlank() ? "https://www.flipkart.com" : row.getBaseUrl(),
                new Wire.AccountRef(row.getAccountId(), row.getLoginMethod(), row.getLoginId(), row.getProfileKey()),
                row.getRecipientName(),
                row.getProductUrl(),
                row.getQuantity() == null ? 1 : row.getQuantity(),
                Boolean.TRUE.equals(row.getPlaceOrder()),
                row.getCardId(),
                Boolean.TRUE.equals(row.getValidation()),
                placement.paymentMode(),
                placement.priceMin(),
                placement.priceMax(),
                cancel ? "CANCEL" : "PLACE",
                cancel ? job.getExternalOrderId() : null);
    }

    private void closeIfDone(String tenantId, UUID batchId) {
        if (batchId == null) {
            return;
        }
        var counts = store.batchCounts(tenantId, batchId);
        long total = ((Number) counts.get("total")).longValue();
        long terminal = ((Number) counts.get("terminal")).longValue();
        long failed = ((Number) counts.get("failed")).longValue();
        if (total == 0 || total != terminal) {
            return;
        }
        String status = failed == 0 ? "COMPLETED" : "COMPLETED_WITH_FAILURES";
        if (store.closeBatch(tenantId, batchId, status) > 0) {
            streams.emit(batchId, status, total, terminal);
        }
    }

    private int effective(ExecutionServerEntity server) {
        if (server.getChromeProfiles() != null && server.getChromeProfiles() > 0) {
            return server.getChromeProfiles();
        }
        return Math.max(1, store.defaultProfiles(server.getTenantId()));
    }

    private int inflight(UUID serverId) {
        return (int) jobs.countByAssignedServerIdAndStatusIn(serverId, List.of("ASSIGNED", "RUNNING"));
    }

    private List<UUID> cancelled(UUID serverId) {
        return jobs.findByAssignedServerIdAndStatus(serverId, "CANCELLED").stream().map(OrderJobEntity::getId).toList();
    }

    private static String trim(String message) {
        if (message == null) {
            return "";
        }
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
