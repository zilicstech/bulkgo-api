package com.bulkorder.api.mail;

import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.vault.SecretVault;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

@Component
public class MailboxSupervisor {
    private static final Logger log = LoggerFactory.getLogger(MailboxSupervisor.class);
    private final PlatformStore store;
    private final SecretVault vault;
    private final FlipkartOrderService flipkartOrders;
    private final Set<UUID> running = new HashSet<>();

    public MailboxSupervisor(PlatformStore store, SecretVault vault, FlipkartOrderService flipkartOrders) {
        this.store = store;
        this.vault = vault;
        this.flipkartOrders = flipkartOrders;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 5000)
    public void watch() {
        for (PlatformStore.MailboxRow mailbox : store.enabledMailboxes()) {
            synchronized (running) {
                if (!running.add(mailbox.id())) {
                    continue;
                }
            }
            Thread thread = new Thread(() -> listen(mailbox), "mailbox-" + mailbox.username());
            thread.setDaemon(true);
            thread.start();
        }
    }

    private void listen(PlatformStore.MailboxRow mailbox) {
        Properties properties = new Properties();
        properties.put("mail.store.protocol", "imaps");
        properties.put("mail.imaps.ssl.enable", "true");
        try {
            Session session = Session.getInstance(properties);
            Store store = session.getStore("imaps");
            store.connect(mailbox.host(), mailbox.port(), mailbox.username(), vault.decrypt(mailbox.secretCipher()));
            Folder folder = store.getFolder(mailbox.folder());
            folder.open(Folder.READ_WRITE);
            while (!Thread.currentThread().isInterrupted()) {
                if (folder instanceof org.eclipse.angus.mail.imap.IMAPFolder imap) {
                    imap.idle();
                } else {
                    Thread.sleep(15000);
                }
                for (Message message : folder.getMessages()) {
                    if (message.isSet(Flags.Flag.SEEN)) {
                        continue;
                    }
                    consume(mailbox, message);
                    message.setFlag(Flags.Flag.SEEN, true);
                }
            }
        } catch (Exception ex) {
            log.warn("Mailbox {} stopped: {}", mailbox.username(), ex.getMessage());
            synchronized (running) {
                running.remove(mailbox.id());
            }
        }
    }

    private void consume(PlatformStore.MailboxRow mailbox, Message message) {
        try {
            String subject = message.getSubject();
            Object content = message.getContent();
            String body = content == null ? "" : content.toString();
            String to = message.getAllRecipients() == null || message.getAllRecipients().length == 0
                    ? ""
                    : ((InternetAddress) message.getAllRecipients()[0]).getAddress();
            String address = to == null ? "" : to.trim().toLowerCase(java.util.Locale.ROOT);
            var account = store.accountForRecipient(mailbox.tenantId(), address);
            if (account.isEmpty()) {
                return;
            }
            UUID accountId = account.get();
            var shipment = MailParser.tracking(subject, body);
            if (shipment.isPresent()) {
                var hit = shipment.get();
                store.insertTracking(mailbox.tenantId(), hit.externalOrderId(), hit.type(), hit.summary());
                flipkartOrders.noteShipment(
                        mailbox.tenantId(),
                        accountId,
                        address,
                        hit.externalOrderId(),
                        hit.type(),
                        hit.deliveryCode());
                return;
            }
            MailParser.otp(subject, body).ifPresent(code -> {
                store.insertOtp(mailbox.tenantId(), accountId, address, code);
                flipkartOrders.rememberOtp(mailbox.tenantId(), accountId, code);
            });
        } catch (Exception ex) {
            log.warn("Could not read a mailbox message: {}", ex.getMessage());
        }
    }
}
