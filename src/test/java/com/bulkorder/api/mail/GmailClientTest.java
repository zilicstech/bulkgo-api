package com.bulkorder.api.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GmailClientTest {
    @Test
    void readsHistoryAndMessageFromAStubServer() throws Exception {
        String history = "{\"historyId\":\"12\",\"history\":[{\"messagesAdded\":[{\"message\":{\"id\":\"m1\"}}]}]}";
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("482193 is your verification code".getBytes(StandardCharsets.UTF_8));
        String message = "{\"historyId\":\"12\",\"payload\":{"
                + "\"mimeType\":\"text/plain\","
                + "\"headers\":[{\"name\":\"Subject\",\"value\":\"OTP from Flipkart\"},"
                + "{\"name\":\"To\",\"value\":\"buyer@shop.com\"}],"
                + "\"body\":{\"data\":\"" + body + "\"}}}";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/history", exchange -> write(exchange, 200, history));
        server.createContext("/messages/m1", exchange -> write(exchange, 200, message));
        server.start();
        try {
            GmailClient client = new GmailClient(new ObjectMapper(), origin(server));
            GmailClient.HistoryPage page = client.history("tok", 10);
            assertEquals(List.of("m1"), page.messageIds());
            assertEquals(12, page.historyId());
            GmailClient.MailView mail = client.message("tok", "m1");
            assertEquals("OTP from Flipkart", mail.subject());
            assertTrue(mail.body().contains("482193"));
            assertEquals("buyer@shop.com", mail.header("To"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void treatsAMissingHistoryPageAsNotFound() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/history", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        try {
            GmailClient client = new GmailClient(new ObjectMapper(), origin(server));
            GmailClient.GmailException ex = assertThrows(GmailClient.GmailException.class, () -> client.history("tok", 1));
            assertTrue(ex.notFound());
        } finally {
            server.stop(0);
        }
    }

    private static String origin(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void write(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws java.io.IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
