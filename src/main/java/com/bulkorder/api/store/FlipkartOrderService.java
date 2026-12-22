package com.bulkorder.api.store;

import com.bulkorder.api.domain.FlipkartOrderEntity;
import com.bulkorder.api.domain.FlipkartOrderHistoryEntity;
import com.bulkorder.api.domain.FlipkartOrderHistoryRepository;
import com.bulkorder.api.domain.FlipkartOrderRepository;
import com.bulkorder.api.domain.FlipkartOrderRunEntity;
import com.bulkorder.api.domain.FlipkartOrderRunRepository;
import com.bulkorder.api.domain.MarketplaceAccountEntity;
import com.bulkorder.api.domain.MarketplaceAccountRepository;
import com.bulkorder.api.domain.OrderBatchEntity;
import com.bulkorder.api.domain.OrderBatchRepository;
import com.bulkorder.api.domain.OrderJobEntity;
import com.bulkorder.api.domain.OrderJobRepository;
import com.bulkorder.api.domain.VirtualCardEntity;
import com.bulkorder.api.domain.VirtualCardRepository;
import com.bulkorder.api.tenancy.TenantScope;
import com.bulkorder.api.vault.SecretVault;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * A Flipkart order is a product link plus one prepaid card for each run.
 * The cards stay encrypted on the existing card table. This service only
 * keeps the pairing, the balance, the status, and the sign-in code.
 */
@Service
public class FlipkartOrderService {
    private static final Set<String> OPEN = Set.of("WAITING", "QUEUED", "RUNNING", "AWAITING_OTP");
    private static final Set<String> TERMINAL = Set.of("COMPLETED", "FAILED", "CANCELLED", "ABANDONED");
    private static final List<String> SHIPMENT = List.of("PLACED", "CONFIRMED", "SHIPPED", "OUT_FOR_DELIVERY", "DELIVERED");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_ORDERS = 200;

    private final TenantScope scope;
    private final PlatformStore store;
    private final SecretVault vault;
    private final MarketplaceAccountRepository accounts;
    private final FlipkartOrderRepository orders;
    private final FlipkartOrderRunRepository runs;
    private final FlipkartOrderHistoryRepository history;
    private final OrderBatchRepository batches;
    private final OrderJobRepository jobs;
    private final VirtualCardRepository cards;
    private final UUID runnerId;

    public FlipkartOrderService(
            TenantScope scope,
            PlatformStore store,
            SecretVault vault,
            MarketplaceAccountRepository accounts,
            FlipkartOrderRepository orders,
            FlipkartOrderRunRepository runs,
            FlipkartOrderHistoryRepository history,
            OrderBatchRepository batches,
            OrderJobRepository jobs,
            VirtualCardRepository cards,
            @Value("${worker.server-id}") UUID runnerId) {
        this.scope = scope;
        this.store = store;
        this.vault = vault;
        this.accounts = accounts;
        this.orders = orders;
        this.runs = runs;
        this.history = history;
        this.batches = batches;
        this.jobs = jobs;
        this.cards = cards;
        this.runnerId = runnerId;
    }

    public record CardLine(String pan, String expiryMonth, String expiryYear, String cvv, String pin, String amount) {
    }

    public record Placement(String paymentMode, BigDecimal priceMin, BigDecimal priceMax) {
    }

    public UUID create(String tenantId, String actor, String orderName, String productUrl, int orderCount,
                       String paymentMode, BigDecimal priceMin, BigDecimal priceMax, List<CardLine> cards) {
        String name = orderName == null ? "" : orderName.trim();
        if (name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the order name.");
        }
        if (name.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The order name is too long.");
        }
        String url = productUrl == null ? "" : productUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paste the Flipkart product link.");
        }
        if (url.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That product link is too long.");
        }
        if (orderCount < 1 || orderCount > MAX_ORDERS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the order quantity.");
        }
        String mode = paymentMode == null ? "" : paymentMode.trim().toUpperCase(Locale.ROOT);
        if (!"CARD".equals(mode) && !"COD".equals(mode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose card or cash on delivery.");
        }
        if (priceMin == null || priceMax == null || priceMin.signum() <= 0 || priceMax.compareTo(priceMin) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter an order range, with the maximum at least the minimum.");
        }
        List<CardLine> provided = cards == null ? List.of() : cards;
        if ("CARD".equals(mode) && provided.size() != orderCount) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The sheet needs one card for each order. It has " + provided.size() + " and this order is for " + orderCount + ".");
        }
        if ("COD".equals(mode)) {
            provided = List.of();
        }
        if (store.ordersThisMonth(tenantId) + orderCount > store.quota(tenantId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This order would pass the monthly order quota.");
        }
        List<PreparedCard> prepared = new ArrayList<>();
        for (int i = 0; i < provided.size(); i++) {
            prepared.add(prepare(provided.get(i), i + 1));
        }
        String chosenMode = mode;
        BigDecimal minimum = priceMin;
        BigDecimal maximum = priceMax;
        return scope.call(tenantId, () -> insert(tenantId, actor, name, url, orderCount, chosenMode, minimum, maximum, prepared));
    }

    /** How many orders each Flipkart account has been given since midnight in India. */
    public Map<String, Long> usesToday(String tenantId) {
        return scope.call(tenantId, () -> {
            Instant start = AccountRotation.startOfToday(Instant.now());
            Map<UUID, AccountRotation.Use> uses = AccountRotation.tally(runs.findByCreatedAtGreaterThanEqual(start), start);
            Map<String, Long> counts = new LinkedHashMap<>();
            for (MarketplaceAccountEntity account : accounts.findByMarketplaceIgnoreCaseOrderByCreatedAtDesc("FLIPKART")) {
                String key = account.getAccountCode() == null || account.getAccountCode().isBlank()
                        ? account.getId().toString()
                        : account.getAccountCode();
                AccountRotation.Use use = uses.get(account.getId());
                counts.put(key, use == null ? 0L : use.count());
            }
            return counts;
        });
    }

    public List<Map<String, Object>> list(String tenantId) {
        return scope.call(tenantId, () -> orders.findAllByDeletedAtIsNullOrderByCreatedAtDesc().stream().map(order -> {
            List<FlipkartOrderRunEntity> rows = activeRuns(order.getId());
            rows.forEach(this::syncRun);
            String status = derive(rows);
            if (!status.equals(order.getStatus())) {
                order.setStatus(status);
                orders.save(order);
            }
            Map<String, Object> row = summary(order);
            long waiting = rows.stream().filter(run -> "WAITING".equals(run.getStatus())).count();
            row.put("waiting", waiting);
            return row;
        }).toList());
    }

    public Map<String, Object> get(String tenantId, UUID orderId) {
        return scope.call(tenantId, () -> {
            FlipkartOrderEntity order = require(orderId);
            List<FlipkartOrderRunEntity> rows = activeRuns(orderId);
            rows.forEach(this::syncRun);
            String status = derive(rows);
            if (!status.equals(order.getStatus())) {
                order.setStatus(status);
                orders.save(order);
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("order", summary(order));
            body.put("runs", rows.stream().map(run -> {
                Map<String, Object> row = runRow(run);
                revealCard(row, run);
                return row;
            }).toList());
            return body;
        });
    }

    /** Hides the order and its runs. Placed Flipkart orders stay in history. */
    public void delete(String tenantId, UUID orderId) {
        scope.run(tenantId, () -> {
            FlipkartOrderEntity order = require(orderId);
            Instant now = Instant.now();
            order.setDeletedAt(now);
            orders.save(order);
            runs.softDeleteByOrderId(orderId, now);
        });
    }

    /** Marks every waiting row ready and returns the jobs to run, in order. */
    public List<UUID> runAll(String tenantId, UUID orderId) {
        return scope.call(tenantId, () -> {
            FlipkartOrderEntity order = require(orderId);
            List<UUID> jobIds = new ArrayList<>();
            for (FlipkartOrderRunEntity run : activeRuns(orderId)) {
                if (queue(run)) {
                    jobIds.add(run.getJobId());
                }
            }
            if (jobIds.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This order has already been run.");
            }
            openBatch(order.getBatchId());
            order.setStatus("RUNNING");
            orders.save(order);
            return jobIds;
        });
    }

    /** The amount loaded on the card for this run. */
    public BigDecimal cardBalance(String tenantId, UUID jobId) {
        return scope.call(tenantId, () -> runs.findByJobId(jobId).map(FlipkartOrderRunEntity::getAmount).orElse(null));
    }

    /** Marks one row ready and returns its job. */
    public UUID runOne(String tenantId, UUID orderId, UUID runId) {
        return scope.call(tenantId, () -> {
            FlipkartOrderEntity order = require(orderId);
            FlipkartOrderRunEntity run = runs.findById(runId)
                    .filter(row -> orderId.equals(row.getOrderId()) && row.getDeletedAt() == null)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown order row."));
            if (!queue(run)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That account has already been started.");
            }
            openBatch(order.getBatchId());
            order.setStatus("RUNNING");
            orders.save(order);
            return run.getJobId();
        });
    }

    /** Puts rows back to waiting when the runner could not accept them. */
    public void release(String tenantId, List<UUID> jobIds) {
        scope.run(tenantId, () -> {
            for (UUID jobId : jobIds) {
                jobs.findById(jobId).ifPresent(job -> {
                    if ("ASSIGNED".equals(job.getStatus())) {
                        job.setStatus("HELD");
                        job.setAssignedServerId(null);
                        job.setAssignedAt(null);
                        job.setLeaseExpiresAt(null);
                        job.setUpdatedAt(Instant.now());
                        jobs.save(job);
                    }
                });
                runs.findByJobId(jobId).ifPresent(run -> {
                    if ("QUEUED".equals(run.getStatus())) {
                        run.setStatus("WAITING");
                        run.setUpdatedAt(Instant.now());
                        runs.save(run);
                        orders.findById(run.getOrderId()).ifPresent(order -> {
                            order.setStatus(derive(runs.findByOrderIdOrderByAccountEmailAsc(order.getId())));
                            orders.save(order);
                        });
                    }
                });
            }
        });
    }

    public void rememberOtp(String tenantId, UUID accountId, String code) {
        if (accountId == null || code == null || !code.matches("\\d{4,8}")) {
            return;
        }
        scope.run(tenantId, () -> runs.findByAccountIdAndStatusInOrderByCreatedAtDesc(accountId, OPEN).stream()
                .filter(run -> run.getDeletedAt() == null)
                .findFirst()
                .ifPresent(run -> {
                    run.setOtp(code);
                    if ("RUNNING".equals(run.getStatus()) || "QUEUED".equals(run.getStatus())) {
                        run.setStatus("AWAITING_OTP");
                    }
                    run.setUpdatedAt(Instant.now());
                    runs.save(run);
                }));
    }

    public void noteRunning(String tenantId, UUID jobId) {
        scope.run(tenantId, () -> runs.findByJobId(jobId).ifPresent(run -> {
            boolean changed = false;
            if (run.getStartedAt() == null) {
                run.setStartedAt(Instant.now());
                changed = true;
            }
            if ("QUEUED".equals(run.getStatus()) || "WAITING".equals(run.getStatus())) {
                run.setStatus("RUNNING");
                changed = true;
            }
            if (changed) {
                run.setUpdatedAt(Instant.now());
                runs.save(run);
            }
        }));
    }

    public void noteAwaiting(String tenantId, UUID jobId, String message) {
        if (message == null) {
            return;
        }
        String text = message.toLowerCase(Locale.ROOT);
        if (!text.contains("email code") && !text.contains("6-digit")) {
            return;
        }
        scope.run(tenantId, () -> runs.findByJobId(jobId).ifPresent(run -> {
            if (!TERMINAL.contains(run.getStatus())) {
                run.setStatus("AWAITING_OTP");
                run.setUpdatedAt(Instant.now());
                runs.save(run);
            }
        }));
    }

    public void noteResult(String tenantId, UUID jobId, String status, String failure, String externalOrderId, java.math.BigDecimal chargedAmount) {
        if (status == null || !TERMINAL.contains(status)) {
            return;
        }
        scope.run(tenantId, () -> {
            Instant end = Instant.now();
            runs.findByJobId(jobId).ifPresent(run -> {
            if (run.getStartedAt() == null) {
                run.setStartedAt(end);
            }
            run.setFinishedAt(end);
            run.setDurationSeconds(Math.max(0, Duration.between(run.getStartedAt(), end).getSeconds()));
            run.setStatus(status);
            run.setFailureCode(failure);
            if (externalOrderId != null && !externalOrderId.isBlank()) {
                run.setExternalOrderId(externalOrderId);
            }
            if ("COMPLETED".equals(status)) {
                if (chargedAmount != null && chargedAmount.signum() > 0) {
                    run.setChargedAmount(chargedAmount);
                }
            } else {
                run.setChargedAmount(BigDecimal.ZERO);
            }
            run.setUpdatedAt(end);
            runs.save(run);
            if ("COMPLETED".equals(status) && externalOrderId != null && !externalOrderId.isBlank()) {
                rememberPlaced(run, externalOrderId, end);
            }
            orders.findById(run.getOrderId()).ifPresent(order -> {
                List<FlipkartOrderRunEntity> rows = runs.findByOrderIdOrderByAccountEmailAsc(order.getId());
                order.setStatus(derive(rows));
                orders.save(order);
            });
            });
            noteCancel(jobId, status, failure, end);
        });
    }

    public Map<String, Object> track(String tenantId, String from, String to, String user, String orderName, String status) {
        LocalDate[] window = window(from, to);
        Instant start = window[0].atStartOfDay(INDIA).toInstant();
        Instant end = window[1].plusDays(1).atStartOfDay(INDIA).toInstant();
        String account = blank(user);
        String name = blank(orderName);
        String state = blank(status);
        return scope.call(tenantId, () -> {
            List<Map<String, Object>> rows = history.search(start, end, account, name, state).stream()
                    .map(this::trackRow)
                    .toList();
            Set<String> users = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            Set<String> statuses = new TreeSet<>();
            boolean blankName = false;
            for (Object[] choice : history.choices()) {
                String choiceUser = choice[0] == null ? "" : choice[0].toString();
                String choiceName = choice[1] == null ? "" : choice[1].toString();
                String choiceStatus = choice[2] == null ? "" : choice[2].toString();
                if (!choiceUser.isBlank()) {
                    users.add(choiceUser);
                }
                if (choiceName.isBlank()) {
                    blankName = true;
                } else {
                    names.add(choiceName);
                }
                if (!choiceStatus.isBlank()) {
                    statuses.add(choiceStatus);
                }
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("rows", rows);
            body.put("users", List.copyOf(users));
            body.put("order_names", List.copyOf(names));
            body.put("blank_order_name", blankName);
            body.put("statuses", List.copyOf(statuses));
            body.put("from", window[0].toString());
            body.put("to", window[1].toString());
            return body;
        });
    }

    private Map<String, Object> trackRow(FlipkartOrderHistoryEntity row) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", row.getId());
        body.put("flipkart_order_id", row.getFlipkartOrderId());
        body.put("order_name", row.getOrderName() == null ? "" : row.getOrderName());
        body.put("username", usernameOf(row));
        body.put("account_id", row.getAccountId());
        body.put("account_email", row.getAccountEmail() == null ? "" : row.getAccountEmail());
        body.put("status", row.getStatus());
        body.put("detail", cancelDetail(row));
        body.put("delivery_code", row.getDeliveryCode() == null ? "" : row.getDeliveryCode());
        body.put("placed_at", row.getPlacedAt());
        body.put("last_checked_at", row.getLastCheckedAt());
        body.put("status_updated_at", row.getStatusUpdatedAt());
        return body;
    }

    /** Yesterday through tomorrow in India when the page does not send a range. */
    private static LocalDate[] window(String from, String to) {
        LocalDate today = LocalDate.now(INDIA);
        LocalDate start = parseDay(from);
        LocalDate end = parseDay(to);
        if (start == null || end == null) {
            start = today.minusDays(1);
            end = today.plusDays(1);
        }
        if (end.isBefore(start)) {
            LocalDate swap = start;
            start = end;
            end = swap;
        }
        return new LocalDate[] {start, end};
    }

    private static LocalDate parseDay(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static String blank(String value) {
        return value == null ? "" : value.trim();
    }

    public List<Map<String, Object>> runsForAccount(String tenantId, UUID accountId) {
        return scope.call(tenantId, () -> runs.findByAccountIdOrderByCreatedAtDesc(accountId).stream()
                .filter(run -> run.getDeletedAt() == null)
                .map(run -> {
            FlipkartOrderEntity order = orders.findById(run.getOrderId()).orElse(null);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("id", run.getId());
            body.put("order_id", run.getOrderId());
            body.put("batch_id", order == null ? null : order.getBatchId());
            body.put("status", run.getStatus());
            body.put("external_order_id", run.getExternalOrderId() == null ? "" : run.getExternalOrderId());
            body.put("failure_code", run.getFailureCode());
            body.put("product_url", order == null ? "" : order.getProductUrl());
            body.put("quantity", order == null ? 0 : order.getOrderCount());
            body.put("place_order", true);
            body.put("created_at", run.getCreatedAt());
            body.put("finished_at", run.getFinishedAt());
            return body;
        }).toList());
    }

    /** Updates delivery status from a mail that names a Flipkart order. */
    public void noteShipment(String tenantId, UUID accountId, String accountEmail, String flipkartOrderId, String status, String deliveryCode) {
        if (flipkartOrderId == null || flipkartOrderId.isBlank() || status == null || status.isBlank()) {
            return;
        }
        scope.run(tenantId, () -> {
            Instant now = Instant.now();
            FlipkartOrderHistoryEntity row = history.findByFlipkartOrderId(flipkartOrderId).orElse(null);
            if (row == null) {
                if (accountId == null) {
                    return;
                }
                row = new FlipkartOrderHistoryEntity();
                row.setId(UUID.randomUUID());
                row.setTenantId(tenantId);
                row.setFlipkartOrderId(flipkartOrderId);
                row.setAccountId(accountId);
                row.setAccountEmail(accountEmail);
                row.setStatus(status);
                row.setPlacedAt(now);
                row.setStatusUpdatedAt(now);
                row.setCreatedAt(now);
            } else if (!"CANCELLED".equals(row.getStatus()) && !"CANCELLING".equals(row.getStatus()) && ahead(status, row.getStatus())) {
                row.setStatus(status);
                row.setStatusUpdatedAt(now);
            }
            if (deliveryCode != null && !deliveryCode.isBlank() && !deliveryCode.equals(row.getDeliveryCode())) {
                row.setDeliveryCode(deliveryCode);
                row.setStatusUpdatedAt(now);
            }
            row.setLastCheckedAt(now);
            row.setUpdatedAt(now);
            history.save(row);
        });
    }

    private void rememberPlaced(FlipkartOrderRunEntity run, String flipkartOrderId, Instant when) {
        FlipkartOrderHistoryEntity row = history.findByFlipkartOrderId(flipkartOrderId).orElse(null);
        if (row == null) {
            row = new FlipkartOrderHistoryEntity();
            row.setId(UUID.randomUUID());
            row.setTenantId(run.getTenantId());
            row.setFlipkartOrderId(flipkartOrderId);
            row.setAccountId(run.getAccountId());
            row.setAccountEmail(run.getAccountEmail());
            row.setStatus("PLACED");
            row.setPlacedAt(when);
            row.setStatusUpdatedAt(when);
            row.setCreatedAt(when);
        }
        if (row.getOrderName() == null || row.getOrderName().isBlank()) {
            FlipkartOrderEntity order = orders.findById(run.getOrderId()).orElse(null);
            if (order != null) {
                row.setOrderName(order.getOrderName());
            }
        }
        if (row.getUsername() == null || row.getUsername().isBlank()) {
            row.setUsername(run.getAccountEmail());
        }
        row.setLastCheckedAt(when);
        row.setUpdatedAt(when);
        history.save(row);
    }

    /** Opens Flipkart for the account that placed this order and cancels that order id. */
    public UUID requestCancel(String tenantId, UUID historyId) {
        return scope.call(tenantId, () -> {
            FlipkartOrderHistoryEntity row = history.findById(historyId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown order."));
            if ("CANCELLED".equals(row.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This order is already cancelled.");
            }
            if ("CANCELLING".equals(row.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A cancellation is already running for this order.");
            }
            if (row.getAccountId() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This order has no Flipkart account to sign in with.");
            }
            if (jobs.existsByAccountIdAndStatusIn(row.getAccountId(), List.of("ASSIGNED", "RUNNING"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That account already has an order running.");
            }
            Instant now = Instant.now();
            UUID batchId = store.insertBatch(tenantId, "FLIPKART", row.getFlipkartOrderId(), 1, false, "OPEN");
            UUID jobId = UUID.randomUUID();
            store.insertJob(jobId, batchId, tenantId, row.getAccountId(), null, null,
                    "cancel:" + historyId + ":" + now.toEpochMilli(), false, "HELD");
            OrderJobEntity job = jobs.findById(jobId).orElseThrow();
            job.setStatus("ASSIGNED");
            job.setExternalOrderId(row.getFlipkartOrderId());
            job.setAssignedServerId(runnerId);
            job.setAssignedAt(now);
            job.setScheduledAt(now);
            job.setLeaseExpiresAt(now.plus(20, ChronoUnit.MINUTES));
            job.setDeadlineAt(now.plus(30, ChronoUnit.MINUTES));
            job.setUpdatedAt(now);
            jobs.save(job);
            row.setStatusBefore(row.getStatus());
            row.setStatus("CANCELLING");
            row.setCancelJobId(jobId);
            row.setStatusUpdatedAt(now);
            row.setUpdatedAt(now);
            history.save(row);
            return jobId;
        });
    }

    /** Puts the tracking row back when the runner could not start the cancellation. */
    public void abandonCancel(String tenantId, UUID jobId) {
        release(tenantId, List.of(jobId));
        scope.run(tenantId, () -> history.findByCancelJobId(jobId).ifPresent(row -> {
            if (!"CANCELLING".equals(row.getStatus())) {
                return;
            }
            row.setStatus(row.getStatusBefore() == null || row.getStatusBefore().isBlank() ? "PLACED" : row.getStatusBefore());
            row.setStatusBefore(null);
            row.setUpdatedAt(Instant.now());
            history.save(row);
        }));
    }

    private void noteCancel(UUID jobId, String status, String failure, Instant when) {
        history.findByCancelJobId(jobId).ifPresent(row -> {
            if ("COMPLETED".equals(status)) {
                row.setStatus("CANCELLED");
                row.setStatusBefore(null);
                cancelSameOrder(row, when);
            } else if ("CANCELLING".equals(row.getStatus())) {
                row.setStatus(row.getStatusBefore() == null || row.getStatusBefore().isBlank() ? "PLACED" : row.getStatusBefore());
                row.setStatusBefore(null);
            }
            row.setStatusUpdatedAt(when);
            row.setLastCheckedAt(when);
            row.setUpdatedAt(when);
            history.save(row);
        });
    }

    /** Mail sometimes stores the same Flipkart order with extra trailing digits. */
    private void cancelSameOrder(FlipkartOrderHistoryEntity source, Instant when) {
        String orderId = source.getFlipkartOrderId();
        for (FlipkartOrderHistoryEntity other : history.findAll()) {
            if (other.getId().equals(source.getId()) || "CANCELLED".equals(other.getStatus())) {
                continue;
            }
            if (source.getAccountId() != null && other.getAccountId() != null
                    && !source.getAccountId().equals(other.getAccountId())) {
                continue;
            }
            if (!sameFlipkartOrder(orderId, other.getFlipkartOrderId())) {
                continue;
            }
            other.setStatus("CANCELLED");
            other.setStatusBefore(null);
            other.setStatusUpdatedAt(when);
            other.setLastCheckedAt(when);
            other.setUpdatedAt(when);
            history.save(other);
        }
    }

    static boolean sameFlipkartOrder(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        String shorter = left.length() <= right.length() ? left : right;
        String longer = left.length() <= right.length() ? right : left;
        if (shorter.length() < 18 || longer.length() - shorter.length() > 4) {
            return false;
        }
        return longer.startsWith(shorter);
    }

    private String cancelDetail(FlipkartOrderHistoryEntity row) {
        if (row.getCancelJobId() == null || "CANCELLED".equals(row.getStatus())) {
            return "";
        }
        return jobs.findById(row.getCancelJobId()).map(OrderJobEntity::getFailureCode).orElse("");
    }

    private static String usernameOf(FlipkartOrderHistoryEntity row) {
        if (row.getUsername() != null && !row.getUsername().isBlank()) {
            return row.getUsername();
        }
        return row.getAccountEmail() == null ? "" : row.getAccountEmail();
    }

    private static boolean ahead(String next, String current) {
        int nextRank = SHIPMENT.indexOf(next);
        int currentRank = SHIPMENT.indexOf(current);
        return nextRank >= 0 && nextRank > currentRank;
    }

    public Placement placement(String tenantId, UUID batchId) {
        if (batchId == null) {
            return new Placement("CARD", null, null);
        }
        return scope.call(tenantId, () -> orders.findByBatchId(batchId)
                .map(order -> new Placement(
                        order.getPaymentMode() == null ? "CARD" : order.getPaymentMode(),
                        order.getPriceMin(),
                        order.getPriceMax()))
                .orElse(new Placement("CARD", null, null)));
    }

    private UUID insert(String tenantId, String actor, String name, String url, int orderCount,
                        String paymentMode, BigDecimal priceMin, BigDecimal priceMax, List<PreparedCard> cards) {
        List<MarketplaceAccountEntity> active = accounts.findByMarketplaceIgnoreCaseOrderByCreatedAtDesc("FLIPKART").stream()
                .filter(MarketplaceAccountEntity::isActive)
                .toList();
        if (active.size() < orderCount) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This order needs " + orderCount + " active Flipkart accounts. There are " + active.size() + ".");
        }
        Instant now = Instant.now();
        Instant start = AccountRotation.startOfToday(now);
        Map<UUID, AccountRotation.Use> usage = AccountRotation.tally(runs.findByCreatedAtGreaterThanEqual(start), start);
        List<MarketplaceAccountEntity> chosen = AccountRotation.pick(active, usage, orderCount);
        UUID batchId = store.insertBatch(tenantId, "FLIPKART", url, 1, true, "DRAFT");
        UUID orderId = UUID.randomUUID();
        FlipkartOrderEntity order = new FlipkartOrderEntity();
        order.setId(orderId);
        order.setTenantId(tenantId);
        order.setOrderName(name);
        order.setProductUrl(url);
        order.setOrderCount(orderCount);
        order.setPaymentMode(paymentMode);
        order.setPriceMin(priceMin);
        order.setPriceMax(priceMax);
        order.setStatus("DRAFT");
        order.setBatchId(batchId);
        order.setCreatedBy(actor);
        order.setCreatedAt(now);
        orders.save(order);
        boolean cod = "COD".equals(paymentMode);
        for (int i = 0; i < chosen.size(); i++) {
            MarketplaceAccountEntity account = chosen.get(i);
            UUID cardId = null;
            String last4 = "";
            String expiry = "";
            BigDecimal amount = null;
            if (!cod) {
                PreparedCard card = cards.get(i);
                last4 = card.last4();
                expiry = card.expiry();
                amount = card.amount();
                cardId = store.insertCard(tenantId, "Flipkart " + last4, last4, expiry, "Prepaid",
                        vault.encrypt(card.pan()), vault.encrypt(card.cvv()), vault.encrypt(card.pin()));
            }
            UUID jobId = UUID.randomUUID();
            store.insertJob(jobId, batchId, tenantId, account.getId(), null, cardId,
                    batchId + ":" + i, false, "HELD");
            FlipkartOrderRunEntity run = new FlipkartOrderRunEntity();
            run.setId(UUID.randomUUID());
            run.setOrderId(orderId);
            run.setTenantId(tenantId);
            run.setAccountId(account.getId());
            run.setAccountEmail(account.getLoginId());
            run.setCardId(cardId);
            run.setCardLast4(last4);
            run.setExpiry(expiry);
            run.setAmount(amount);
            run.setStatus("WAITING");
            run.setJobId(jobId);
            run.setCreatedAt(now);
            run.setUpdatedAt(now);
            runs.save(run);
            account.setLastUsedAt(now);
            accounts.save(account);
        }
        return orderId;
    }

    private boolean queue(FlipkartOrderRunEntity run) {
        if (run.getJobId() == null) {
            return false;
        }
        OrderJobEntity job = jobs.findById(run.getJobId()).orElse(null);
        if (job == null || !("HELD".equals(job.getStatus()) || "FAILED".equals(job.getStatus()))) {
            return false;
        }
        Instant now = Instant.now();
        job.setStatus("ASSIGNED");
        job.setFailureCode(null);
        run.setFailureCode(null);
        run.setOtp(null);
        run.setStartedAt(now);
        run.setFinishedAt(null);
        run.setDurationSeconds(null);
        job.setAssignedServerId(runnerId);
        job.setAssignedAt(now);
        job.setScheduledAt(now);
        job.setLeaseExpiresAt(now.plus(20, ChronoUnit.MINUTES));
        job.setDeadlineAt(now.plus(30, ChronoUnit.MINUTES));
        job.setUpdatedAt(now);
        jobs.save(job);
        run.setStatus("QUEUED");
        run.setUpdatedAt(now);
        runs.save(run);
        if (run.getAccountId() != null) {
            accounts.findById(run.getAccountId()).ifPresent(account -> {
                account.setLastUsedAt(now);
                accounts.save(account);
            });
        }
        return true;
    }

    private void openBatch(UUID batchId) {
        OrderBatchEntity batch = batches.findById(batchId).orElse(null);
        if (batch != null && "DRAFT".equals(batch.getStatus())) {
            batch.setStatus("OPEN");
            batches.save(batch);
        }
    }

    private void syncRun(FlipkartOrderRunEntity run) {
        if (run.getJobId() == null) {
            return;
        }
        OrderJobEntity job = jobs.findById(run.getJobId()).orElse(null);
        if (job == null) {
            return;
        }
        String status = mapJob(job.getStatus(), run.getStatus());
        String failure = job.getFailureCode();
        if (status.equals(run.getStatus()) && (failure == null || failure.equals(run.getFailureCode()))) {
            return;
        }
        run.setStatus(status);
        if (failure != null && !failure.isBlank()) {
            run.setFailureCode(failure);
        }
        run.setUpdatedAt(Instant.now());
        runs.save(run);
    }

    private static String mapJob(String jobStatus, String runStatus) {
        if (jobStatus == null) {
            return runStatus;
        }
        if (TERMINAL.contains(jobStatus)) {
            return jobStatus;
        }
        if ("AWAITING_OTP".equals(runStatus) && ("RUNNING".equals(jobStatus) || "ASSIGNED".equals(jobStatus) || "QUEUED".equals(jobStatus))) {
            return "AWAITING_OTP";
        }
        return switch (jobStatus) {
            case "HELD" -> "WAITING";
            case "ASSIGNED" -> "RUNNING";
            default -> jobStatus;
        };
    }

    private static String derive(List<FlipkartOrderRunEntity> rows) {
        if (rows.isEmpty()) {
            return "DRAFT";
        }
        boolean anyStarted = rows.stream().anyMatch(run -> !"WAITING".equals(run.getStatus()));
        boolean allTerminal = rows.stream().allMatch(run -> TERMINAL.contains(run.getStatus()));
        if (!anyStarted) {
            return "DRAFT";
        }
        if (!allTerminal) {
            return "RUNNING";
        }
        boolean allPlaced = rows.stream().allMatch(run -> "COMPLETED".equals(run.getStatus()));
        return allPlaced ? "COMPLETED" : "COMPLETED_WITH_FAILURES";
    }

    private List<FlipkartOrderRunEntity> activeRuns(UUID orderId) {
        return runs.findByOrderIdOrderByAccountEmailAsc(orderId).stream()
                .filter(run -> run.getDeletedAt() == null)
                .toList();
    }

    private FlipkartOrderEntity require(UUID orderId) {
        return orders.findById(orderId)
                .filter(order -> order.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown order."));
    }

    private Map<String, Object> summary(FlipkartOrderEntity order) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", order.getId());
        row.put("order_name", order.getOrderName() == null ? "" : order.getOrderName());
        row.put("product_url", order.getProductUrl());
        row.put("order_count", order.getOrderCount());
        row.put("payment_mode", order.getPaymentMode() == null ? "CARD" : order.getPaymentMode());
        row.put("price_min", order.getPriceMin());
        row.put("price_max", order.getPriceMax());
        row.put("status", order.getStatus());
        row.put("created_at", order.getCreatedAt());
        return row;
    }

    private Map<String, Object> runRow(FlipkartOrderRunEntity run) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", run.getId());
        row.put("account_email", run.getAccountEmail());
        row.put("card_last4", run.getCardLast4());
        row.put("expiry", run.getExpiry());
        row.put("amount", run.getAmount());
        row.put("charged_amount", run.getChargedAmount());
        row.put("status", run.getStatus());
        row.put("failure_code", run.getFailureCode() == null ? "" : run.getFailureCode());
        row.put("external_order_id", run.getExternalOrderId() == null ? "" : run.getExternalOrderId());
        row.put("started_at", run.getStartedAt());
        row.put("finished_at", run.getFinishedAt());
        row.put("duration_seconds", run.getDurationSeconds());
        return row;
    }

    /** The tenant who created the order can read the card they uploaded. The sheet PIN stays stored. */
    private void revealCard(Map<String, Object> row, FlipkartOrderRunEntity run) {
        String expiry = run.getExpiry() == null ? "" : run.getExpiry();
        String month = "";
        String year = "";
        int slash = expiry.indexOf('/');
        if (slash > 0) {
            month = expiry.substring(0, slash);
            year = expiry.substring(slash + 1);
            if (year.length() == 2) {
                year = "20" + year;
            }
        }
        row.put("expiry_month", month);
        row.put("expiry_year", year);
        String pan = "";
        String cvv = "";
        if (run.getCardId() != null) {
            VirtualCardEntity card = cards.findById(run.getCardId()).orElse(null);
            if (card != null) {
                pan = open(card.getPanCipher());
                cvv = open(card.getCvvCipher());
            }
        }
        row.put("card_number", pan);
        row.put("cvv", cvv);
    }

    private String open(String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return "";
        }
        try {
            return vault.decrypt(cipher);
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static PreparedCard prepare(CardLine line, int index) {
        String pan = digits(line.pan());
        if (pan.length() < 12 || pan.length() > 19) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs a full card number.");
        }
        String expiry = expiry(line.expiryMonth(), line.expiryYear(), index);
        String cvv = digits(line.cvv());
        if (cvv.length() < 3 || cvv.length() > 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs a 3 or 4 digit CVV.");
        }
        String pin = digits(line.pin());
        if (pin.length() < 4 || pin.length() > 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs the OTP from the card sheet.");
        }
        BigDecimal amount = money(line.amount(), index);
        return new PreparedCard(pan, SecretVault.last4(pan), expiry, cvv, pin, amount);
    }

    static String expiry(String monthRaw, String yearRaw, int index) {
        String monthText = wholeNumber(monthRaw);
        String yearText = wholeNumber(yearRaw);
        if (yearText.matches("\\d{1,2}[/\\-]\\d{2,4}")) {
            String[] parts = yearText.split("[/\\-]");
            if (monthText.isBlank()) {
                monthText = parts[0];
            }
            yearText = parts[1];
        }
        if (!monthText.matches("\\d{1,2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs the expiry month.");
        }
        int month = Integer.parseInt(monthText);
        if (month < 1 || month > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " has an expiry month that is not 1 to 12.");
        }
        String yearDigits = yearText.replaceAll("\\D", "");
        if (yearDigits.length() != 2 && yearDigits.length() != 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs EXPIRY_YEAR as 26 or 2026.");
        }
        String year = yearDigits.substring(yearDigits.length() - 2);
        return String.format("%02d/%s", month, year);
    }

    private static BigDecimal money(String raw, int index) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs the balance on the card.");
        }
        String cleaned = wholeNumber(raw).replace("₹", "").replace(",", "").replaceAll("\\s", "");
        try {
            BigDecimal amount = new BigDecimal(cleaned);
            if (amount.signum() <= 0 || amount.scale() > 2) {
                throw new NumberFormatException(cleaned);
            }
            return amount;
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Row " + index + " needs the balance as a number.");
        }
    }

    private static String digits(String raw) {
        return wholeNumber(raw).replaceAll("\\D", "");
    }

    /** Excel writes 12 as 12.0. A trailing .0 is still a whole number. */
    private static String wholeNumber(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.matches("\\d+\\.0+") ? trimmed.substring(0, trimmed.indexOf('.')) : trimmed;
    }

    private record PreparedCard(String pan, String last4, String expiry, String cvv, String pin, BigDecimal amount) {
    }
}
