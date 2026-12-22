package com.bulkorder.api.mail;

import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Re-arms any Gmail watch that expires within 48 hours. A watch dies after
 * seven days, so this runs daily and also stamps last_sync_at so a silent
 * stop is visible.
 */
@Component
public class GoogleWatchRenewer {
    private static final Logger log = LoggerFactory.getLogger(GoogleWatchRenewer.class);

    private final PlatformStore store;
    private final TenantModuleStore modules;
    private final GoogleConnectService connect;
    private final AtomicLong oldestSyncAge = new AtomicLong(0);

    public GoogleWatchRenewer(
            PlatformStore store,
            TenantModuleStore modules,
            GoogleConnectService connect,
            MeterRegistry meters) {
        this.store = store;
        this.modules = modules;
        this.connect = connect;
        Gauge.builder("google.connection.last.sync.age", oldestSyncAge, AtomicLong::doubleValue)
                .description("Age in seconds of the oldest last_sync_at across connected Google inboxes")
                .register(meters);
    }

    @Scheduled(cron = "0 20 3 * * *")
    public void renew() {
        Instant cutoff = Instant.now().plus(Duration.ofHours(48));
        long oldest = 0;
        for (String tenantId : store.tenantIds()) {
            for (TenantModuleStore.WatchDue due : modules.connectionsDueForWatch(tenantId, cutoff)) {
                connect.armWatch(tenantId, due.id());
            }
            oldest = Math.max(oldest, ageSeconds(tenantId));
        }
        oldestSyncAge.set(oldest);
        store.dropExpiredOAuthStates();
    }

    private long ageSeconds(String tenantId) {
        return modules.googleConnection(tenantId)
                .map(row -> row.get("last_sync_at"))
                .filter(Instant.class::isInstance)
                .map(Instant.class::cast)
                .map(at -> Math.max(0, Duration.between(at, Instant.now()).toSeconds()))
                .orElse(0L);
    }
}
