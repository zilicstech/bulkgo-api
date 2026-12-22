package com.bulkorder.api.mail;

import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.search.SubjectTerm;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.vault.SecretVault;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

@Service
public class TenantMailboxCheck {
    private static final Logger log = LoggerFactory.getLogger(TenantMailboxCheck.class);
    private final PlatformStore store;
    private final MailSettings settings;
    private final SecretVault vault;
    private final SpringTemplateEngine templates;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public TenantMailboxCheck(PlatformStore store, MailSettings settings, SecretVault vault, SpringTemplateEngine templates, ObjectMapper json) {
        this.store = store;
        this.settings = settings;
        this.vault = vault;
        this.templates = templates;
        this.json = json;
    }

    @Async
    public void check(String tenantId) {
        try {
            PlatformStore.MailTarget target = store.mailTarget(tenantId);
            if ("MICROSOFT".equals(target.provider())) {
                checkMicrosoft(tenantId, target);
            } else {
                checkImap(tenantId, target);
            }
            log.info("Mailbox check connected for tenant {}", tenantId);
        } catch (CheckFailed ex) {
            store.finishMailboxCheck(tenantId, "FAILED", ex.getMessage());
            log.info("Mailbox check failed for tenant {}: {}", tenantId, ex.getMessage());
        } catch (Exception ex) {
            store.finishMailboxCheck(tenantId, "FAILED", "The mailbox connection could not be completed.");
            log.warn("Mailbox check failed for tenant {}", tenantId, ex);
        }
    }

    private void checkMicrosoft(String tenantId, PlatformStore.MailTarget target) throws Exception {
        if (target.directoryId().isBlank() || target.clientId().isBlank() || target.secretCipher().isBlank()) {
            throw new CheckFailed("This mailbox is missing its Microsoft 365 app details.");
        }
        String tenantToken = accessToken(target.directoryId(), target.clientId(), vault.decrypt(target.secretCipher()));
        if (!canRead(tenantToken, target.email())) {
            throw new CheckFailed("Signed in, but this mailbox cannot be read. Grant Mail.Read and admin consent.");
        }
        String code = welcomeCode(target);
        if (!appeared(tenantToken, target.email(), code)) {
            throw new CheckFailed("The welcome email was sent, but it was not found in this mailbox.");
        }
        store.finishMailboxCheck(tenantId, "CONNECTED", "The mailbox connected, the welcome email was sent, and it was read from this inbox.");
    }

    private void checkImap(String tenantId, PlatformStore.MailTarget target) throws Exception {
        PlatformStore.MailboxRow box = store.mailboxForCheck(tenantId);
        if (box == null) {
            throw new CheckFailed("This mailbox is missing its server details.");
        }
        Session session = Session.getInstance(imapProperties());
        Store imap = session.getStore("imaps");
        try {
            try {
                imap.connect(box.host(), box.port(), box.username(), vault.decrypt(box.secretCipher()));
                String folderName = box.folder() == null || box.folder().isBlank() ? "INBOX" : box.folder();
                Folder probe = imap.getFolder(folderName);
                probe.open(Folder.READ_ONLY);
                probe.close(false);
            } catch (RuntimeException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new CheckFailed("Could not sign in to this mailbox. Check the email and app password.");
            }
            String code = welcomeCode(target);
            if (!imapHas(imap, box.folder(), code)) {
                throw new CheckFailed("The welcome email was sent, but it was not found in this mailbox.");
            }
            store.finishMailboxCheck(tenantId, "CONNECTED", "The mailbox connected, the welcome email was sent, and it was read from this inbox.");
        } finally {
            if (imap.isConnected()) {
                imap.close();
            }
        }
    }

    private String welcomeCode(PlatformStore.MailTarget target) throws Exception {
        if (!settings.configured()) {
            throw new CheckFailed("The mailbox can be read, but the welcome sender info@zilics.com is not configured.");
        }
        String code = UUID.randomUUID().toString().substring(0, 8);
        sendWelcome(accessToken(settings.getTenantId(), settings.getClientId(), settings.getClientSecret()), target.name(), target.email(), "Welcome to Bulk orders " + code);
        return code;
    }

    private boolean imapHas(Store imap, String folderName, String code) throws Exception {
        Thread.sleep(2000);
        for (int attempt = 0; attempt < 4; attempt++) {
            Folder folder = imap.getFolder(folderName == null || folderName.isBlank() ? "INBOX" : folderName);
            folder.open(Folder.READ_ONLY);
            try {
                Message[] found = folder.search(new SubjectTerm(code));
                if (found.length > 0) {
                    return true;
                }
            } finally {
                folder.close(false);
            }
            Thread.sleep(3000);
        }
        return false;
    }

    private static java.util.Properties imapProperties() {
        java.util.Properties properties = new java.util.Properties();
        properties.put("mail.store.protocol", "imaps");
        properties.put("mail.imaps.ssl.enable", "true");
        properties.put("mail.imaps.connectiontimeout", "15000");
        properties.put("mail.imaps.timeout", "15000");
        return properties;
    }

    private String accessToken(String directoryId, String clientId, String clientSecret) throws Exception {
        String body = "client_id=" + enc(clientId)
                + "&client_secret=" + enc(clientSecret)
                + "&scope=" + enc("https://graph.microsoft.com/.default")
                + "&grant_type=client_credentials";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://login.microsoftonline.com/" + enc(directoryId) + "/oauth2/v2.0/token"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new CheckFailed("Could not sign in to this mailbox. Check the directory ID, application ID, and client secret.");
        }
        String access = json.readTree(response.body()).path("access_token").asText("");
        if (access.isBlank()) {
            throw new CheckFailed("Could not sign in to this mailbox. Check the directory ID, application ID, and client secret.");
        }
        return access;
    }

    private void sendWelcome(String access, String name, String email, String subject) throws Exception {
        Context context = new Context();
        context.setVariable("name", name);
        String html = templates.process("mail/welcome", context);
        String payload = json.writeValueAsString(java.util.Map.of(
                "message", java.util.Map.of(
                        "subject", subject,
                        "body", java.util.Map.of("contentType", "HTML", "content", html),
                        "toRecipients", java.util.List.of(java.util.Map.of(
                                "emailAddress", java.util.Map.of("address", email)))),
                "saveToSentItems", true));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://graph.microsoft.com/v1.0/users/" + enc(settings.getFrom()) + "/sendMail"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + access)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 202) {
            throw new CheckFailed(response.statusCode() == 403
                    ? "The mailbox can be read, but info@zilics.com is not allowed to send mail."
                    : "The mailbox can be read, but the welcome email could not be sent.");
        }
    }

    private boolean canRead(String access, String email) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://graph.microsoft.com/v1.0/users/" + enc(email) + "/mailFolders/Inbox?$select=id"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + access)
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        return response.statusCode() == 200;
    }

    private boolean appeared(String access, String email, String code) throws Exception {
        Thread.sleep(2000);
        for (int attempt = 0; attempt < 4; attempt++) {
            if (folderHas(access, email, code)) {
                return true;
            }
            Thread.sleep(3000);
        }
        return false;
    }

    private boolean folderHas(String access, String email, String code) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://graph.microsoft.com/v1.0/users/" + enc(email)
                        + "/mailFolders/Inbox/messages?$top=15&$select=subject&$orderby=receivedDateTime%20desc"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + access)
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 403) {
            throw new CheckFailed("The welcome email was sent, but the mailbox is not allowed to read mail.");
        }
        if (response.statusCode() != 200) {
            return false;
        }
        JsonNode values = json.readTree(response.body()).path("value");
        for (JsonNode message : values) {
            if (message.path("subject").asText("").contains(code)) {
                return true;
            }
        }
        return false;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static final class CheckFailed extends Exception {
        CheckFailed(String message) {
            super(message);
        }
    }
}
