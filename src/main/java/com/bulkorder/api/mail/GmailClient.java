package com.bulkorder.api.mail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin Gmail API wrappers. Every call takes a live access token; token
 * refresh lives in {@link GoogleTokens}.
 */
@Component
public class GmailClient {
    private static final String BASE = "https://gmail.googleapis.com/gmail/v1/users/me";
    private final ObjectMapper json;
    private final String base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    @Autowired
    public GmailClient(ObjectMapper json) {
        this(json, BASE);
    }

    GmailClient(ObjectMapper json, String base) {
        this.json = json;
        this.base = base;
    }

    public long profileHistoryId(String access) throws Exception {
        JsonNode node = send(access, "GET", base + "/profile", null);
        return node.path("historyId").asLong(0);
    }

    public WatchResult watch(String access, String topic) throws Exception {
        String payload = json.writeValueAsString(Map.of(
                "topicName", topic,
                "labelIds", List.of("INBOX")));
        JsonNode node = send(access, "POST", base + "/watch", payload);
        long historyId = node.path("historyId").asLong(0);
        long expirationMs = node.path("expiration").asLong(0);
        Instant expires = expirationMs > 0 ? Instant.ofEpochMilli(expirationMs) : Instant.now().plus(Duration.ofDays(7));
        return new WatchResult(historyId, expires);
    }

    public void stop(String access) {
        try {
            send(access, "POST", base + "/stop", "{}");
        } catch (Exception ignored) {
            // The watch may already have expired.
        }
    }

    public HistoryPage history(String access, long startHistoryId) throws Exception {
        String url = base + "/history?startHistoryId=" + startHistoryId + "&historyTypes=messageAdded";
        JsonNode node;
        try {
            node = send(access, "GET", url, null);
        } catch (GmailException ex) {
            if (ex.notFound()) {
                throw ex;
            }
            throw ex;
        }
        List<String> ids = new ArrayList<>();
        for (JsonNode entry : node.path("history")) {
            for (JsonNode added : entry.path("messagesAdded")) {
                String id = added.path("message").path("id").asText("");
                if (!id.isBlank() && !ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        long latest = node.path("historyId").asLong(startHistoryId);
        return new HistoryPage(ids, latest);
    }

    public List<String> recentIds(String access) throws Exception {
        JsonNode node = send(access, "GET", base + "/messages?q=" + enc("newer_than:1h") + "&maxResults=50", null);
        List<String> ids = new ArrayList<>();
        for (JsonNode message : node.path("messages")) {
            String id = message.path("id").asText("");
            if (!id.isBlank()) {
                ids.add(id);
            }
        }
        return ids;
    }

    public MailView message(String access, String id) throws Exception {
        JsonNode node = send(access, "GET", base + "/messages/" + enc(id) + "?format=full", null);
        Map<String, String> headers = new LinkedHashMap<>();
        JsonNode payload = node.path("payload");
        for (JsonNode header : payload.path("headers")) {
            String name = header.path("name").asText("");
            if (!name.isBlank()) {
                headers.merge(name, header.path("value").asText(""), (left, right) -> left + ", " + right);
            }
        }
        String subject = headers.getOrDefault("Subject", "");
        String body = text(payload);
        return new MailView(id, subject, body, headers, node.path("historyId").asLong(0));
    }

    private String text(JsonNode part) {
        String mime = part.path("mimeType").asText("");
        String data = part.path("body").path("data").asText("");
        StringBuilder out = new StringBuilder();
        if (("text/plain".equalsIgnoreCase(mime) || "text/html".equalsIgnoreCase(mime)) && !data.isBlank()) {
            out.append(decode(data)).append('\n');
        }
        for (JsonNode child : part.path("parts")) {
            out.append(text(child));
        }
        return out.toString();
    }

    private static String decode(String data) {
        try {
            byte[] raw = Base64.getUrlDecoder().decode(data);
            return new String(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    private JsonNode send(String access, String method, String url, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + access);
        if ("POST".equals(method)) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        } else {
            builder.GET();
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            throw new GmailException("Gmail history is no longer available for this inbox.", true);
        }
        if (response.statusCode() >= 400) {
            throw new GmailException("Gmail returned " + response.statusCode() + ".", false);
        }
        if (response.body() == null || response.body().isBlank()) {
            return json.createObjectNode();
        }
        return json.readTree(response.body());
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public record WatchResult(long historyId, Instant expiresAt) {
    }

    public record HistoryPage(List<String> messageIds, long historyId) {
    }

    public record MailView(String id, String subject, String body, Map<String, String> headers, long historyId) {
        public String header(String name) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue();
                }
            }
            return "";
        }
    }

    public static final class GmailException extends Exception {
        private final boolean notFound;

        public GmailException(String message, boolean notFound) {
            super(message);
            this.notFound = notFound;
        }

        public boolean notFound() {
            return notFound;
        }
    }
}
