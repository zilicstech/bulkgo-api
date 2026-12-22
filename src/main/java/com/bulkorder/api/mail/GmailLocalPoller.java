package com.bulkorder.api.mail;

import com.bulkorder.api.store.PlatformStore;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pub/Sub cannot deliver to this machine, so a local run pulls the connected
 * inbox itself. That is what gets a Flipkart code into the browser while the
 * login page is still waiting.
 */
@Component
public class GmailLocalPoller {
    private final GoogleSettings settings;
    private final PlatformStore store;
    private final GmailIngestService ingest;
    private final AtomicBoolean busy = new AtomicBoolean();

    public GmailLocalPoller(GoogleSettings settings, PlatformStore store, GmailIngestService ingest) {
        this.settings = settings;
        this.store = store;
        this.ingest = ingest;
    }

    @Scheduled(fixedDelay = 8000, initialDelay = 5000)
    public void pull() {
        if (!settings.getTopic().isBlank() || !busy.compareAndSet(false, true)) {
            return;
        }
        try {
            for (String tenantId : store.tenantIds()) {
                store.inboxForTenant(tenantId).ifPresent(inbox -> ingest.ingest(tenantId, inbox.connectionId()));
            }
        } finally {
            busy.set(false);
        }
    }
}
