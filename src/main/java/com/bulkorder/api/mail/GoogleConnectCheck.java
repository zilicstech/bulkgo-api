package com.bulkorder.api.mail;

import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import com.bulkorder.api.vault.SecretVault;
import jakarta.mail.Folder;
import jakarta.mail.Session;
import jakarta.mail.Store;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Properties;
import java.util.UUID;

/**
 * Signs in to the Google account a tenant connected for Flipkart codes. A
 * connection that can read the inbox becomes the mailbox the OTP supervisor
 * watches, so every Flipkart code for that tenant arrives through it.
 */
@Service
public class GoogleConnectCheck {
    private static final Logger log = LoggerFactory.getLogger(GoogleConnectCheck.class);
    private static final String HOST = "imap.gmail.com";
    private static final int PORT = 993;

    private final TenantModuleStore modules;
    private final PlatformStore store;
    private final SecretVault vault;

    public GoogleConnectCheck(TenantModuleStore modules, PlatformStore store, SecretVault vault) {
        this.modules = modules;
        this.store = store;
        this.vault = vault;
    }

    @Async
    public void check(String tenantId, UUID connectionId) {
        TenantModuleStore.GoogleCredentials credentials = modules.googleCredentials(tenantId, connectionId).orElse(null);
        if (credentials == null) {
            return;
        }
        Store imap = null;
        try {
            Session session = Session.getInstance(properties());
            imap = session.getStore("imaps");
            imap.connect(HOST, PORT, credentials.email(), vault.decrypt(credentials.secretCipher()));
            Folder inbox = imap.getFolder("INBOX");
            inbox.open(Folder.READ_ONLY);
            int count = inbox.getMessageCount();
            inbox.close(false);
            store.insertMailbox(tenantId, HOST, PORT, credentials.email(), credentials.secretCipher(), "INBOX");
            modules.finishGoogle(tenantId, connectionId, "CONNECTED",
                    "Connected. This inbox holds " + count + " messages and is now read for Flipkart codes.");
            log.info("Google connect succeeded for tenant {}", tenantId);
        } catch (jakarta.mail.AuthenticationFailedException ex) {
            modules.finishGoogle(tenantId, connectionId, "FAILED",
                    "Google refused the sign in. Check the address and the app password, and keep 2-Step Verification on.");
            log.info("Google connect refused for tenant {}", tenantId);
        } catch (Exception ex) {
            modules.finishGoogle(tenantId, connectionId, "FAILED",
                    "Could not reach this inbox. Turn IMAP on in Gmail settings and try again.");
            log.warn("Google connect failed for tenant {}: {}", tenantId, ex.getMessage());
        } finally {
            close(imap);
        }
    }

    private static void close(Store imap) {
        if (imap == null) {
            return;
        }
        try {
            if (imap.isConnected()) {
                imap.close();
            }
        } catch (Exception ignored) {
            // The connection may already be gone.
        }
    }

    private static Properties properties() {
        Properties properties = new Properties();
        properties.put("mail.store.protocol", "imaps");
        properties.put("mail.imaps.ssl.enable", "true");
        properties.put("mail.imaps.connectiontimeout", "15000");
        properties.put("mail.imaps.timeout", "15000");
        return properties;
    }
}
