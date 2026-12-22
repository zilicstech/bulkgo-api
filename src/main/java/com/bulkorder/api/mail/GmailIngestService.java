package com.bulkorder.api.mail;

import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads new Gmail messages for one connected inbox and writes Flipkart codes
 * through {@link PlatformStore#insertOtp}, so the worker long-poll does not
 * change.
 */
@Service
public class GmailIngestService {
    private static final Logger log = LoggerFactory.getLogger(GmailIngestService.class);

    private final TenantModuleStore modules;
    private final PlatformStore store;
    private final GoogleTokens tokens;
    private final GmailClient gmail;
    private final GoogleSettings settings;
    private final FlipkartOrderService flipkartOrders;

    public GmailIngestService(
            TenantModuleStore modules,
            PlatformStore store,
            GoogleTokens tokens,
            GmailClient gmail,
            GoogleSettings settings,
            FlipkartOrderService flipkartOrders) {
        this.modules = modules;
        this.store = store;
        this.tokens = tokens;
        this.gmail = gmail;
        this.settings = settings;
        this.flipkartOrders = flipkartOrders;
    }

    public void ingest(String tenantId, UUID connectionId) {
        try {
            String access = tokens.accessToken(tenantId, connectionId);
            Long stored = modules.historyId(tenantId, connectionId).orElse(null);
            List<String> ids;
            long latest;
            if (stored == null || stored <= 0) {
                ids = gmail.recentIds(access);
                latest = 0;
            } else {
                try {
                    GmailClient.HistoryPage page = gmail.history(access, stored);
                    ids = page.messageIds();
                    latest = page.historyId();
                } catch (GmailClient.GmailException ex) {
                    if (!ex.notFound()) {
                        throw ex;
                    }
                    ids = gmail.recentIds(access);
                    latest = gmail.profileHistoryId(access);
                }
            }
            long walked = latest;
            for (String id : ids) {
                if (modules.alreadySeen(tenantId, connectionId, id)) {
                    continue;
                }
                GmailClient.MailView mail;
                try {
                    mail = gmail.message(access, id);
                } catch (GmailClient.GmailException ex) {
                    if (!ex.notFound()) {
                        throw ex;
                    }
                    modules.markSeen(tenantId, connectionId, id);
                    continue;
                }
                consume(tenantId, connectionId, mail);
                modules.markSeen(tenantId, connectionId, id);
                if (mail.historyId() > walked) {
                    walked = mail.historyId();
                }
            }
            modules.touchSync(tenantId, connectionId, walked > 0 ? walked : null);
        } catch (GoogleOAuthClient.GoogleAuthException ex) {
            log.info("Gmail ingest skipped for tenant {}: {}", tenantId, ex.getMessage());
        } catch (Exception ex) {
            log.warn("Gmail ingest failed for tenant {}: {}", tenantId, ex.getMessage());
        }
    }

    public GmailClient.WatchResult startWatch(String tenantId, UUID connectionId) throws Exception {
        String access = tokens.accessToken(tenantId, connectionId);
        if (settings.getTopic().isBlank()) {
            long historyId = gmail.profileHistoryId(access);
            return new GmailClient.WatchResult(historyId, java.time.Instant.now().plus(java.time.Duration.ofDays(7)));
        }
        return gmail.watch(access, settings.getTopic());
    }

    public void stopWatch(String tenantId, UUID connectionId) {
        try {
            String access = tokens.accessToken(tenantId, connectionId);
            gmail.stop(access);
        } catch (Exception ignored) {
            // Disconnect still clears the local row.
        }
    }

    void consume(String tenantId, UUID connectionId, GmailClient.MailView mail) {
        List<TenantModuleStore.FlipkartRecipient> accounts = modules.flipkartRecipients(tenantId);
        Optional<TenantModuleStore.FlipkartRecipient> account = RecipientResolver.resolve(accounts, mail);
        if (account.isEmpty()) {
            return;
        }
        TenantModuleStore.FlipkartRecipient recipient = account.get();
        Optional<MailParser.TrackingHit> shipment = MailParser.tracking(mail.subject(), mail.body());
        if (shipment.isPresent()) {
            MailParser.TrackingHit hit = shipment.get();
            store.insertTracking(tenantId, hit.externalOrderId(), hit.type(), hit.summary());
            flipkartOrders.noteShipment(
                    tenantId,
                    recipient.id(),
                    recipient.loginId(),
                    hit.externalOrderId(),
                    hit.type(),
                    hit.deliveryCode());
            return;
        }
        MailParser.otp(mail.subject(), mail.body()).ifPresent(code -> {
            store.insertOtp(tenantId, recipient.id(), recipient.loginId(), code);
            flipkartOrders.rememberOtp(tenantId, recipient.id(), code);
        });
    }
}
