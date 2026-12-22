package com.bulkorder.api.mail;

import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.store.TenantModuleStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GmailIngestServiceTest {
    private static final UUID ACCOUNT = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    TenantModuleStore modules;
    @Mock
    FlipkartOrderService flipkartOrders;
    @Mock
    PlatformStore store;
    @Mock
    GoogleTokens tokens;
    @Mock
    GmailClient gmail;

    @Test
    void writesAFlipkartCodeThroughInsertOtp() throws Exception {
        UUID connection = UUID.randomUUID();
        when(tokens.accessToken("t1", connection)).thenReturn("tok");
        when(modules.historyId("t1", connection)).thenReturn(Optional.of(10L));
        when(gmail.history("tok", 10L)).thenReturn(new GmailClient.HistoryPage(List.of("m1"), 12L));
        when(gmail.message("tok", "m1")).thenReturn(new GmailClient.MailView(
                "m1",
                "Your Flipkart OTP",
                "482193 is your verification code",
                Map.of("To", "buyer@shop.com"),
                12));
        when(modules.flipkartRecipients("t1")).thenReturn(List.of(
                new TenantModuleStore.FlipkartRecipient(ACCOUNT, "buyer@shop.com", "buyer@shop.com", "buyer@shop.com")));

        ingest().ingest("t1", connection);

        verify(store).insertOtp("t1", ACCOUNT, "buyer@shop.com", "482193");
        verify(modules).markSeen("t1", connection, "m1");
        verify(modules).touchSync("t1", connection, 12L);
    }

    @Test
    void fallsBackToRecentMailWhenHistoryHasAgedOut() throws Exception {
        UUID connection = UUID.randomUUID();
        when(tokens.accessToken("t1", connection)).thenReturn("tok");
        when(modules.historyId("t1", connection)).thenReturn(Optional.of(10L));
        when(gmail.history("tok", 10L)).thenThrow(new GmailClient.GmailException("gone", true));
        when(gmail.recentIds("tok")).thenReturn(List.of("m2"));
        when(gmail.message("tok", "m2")).thenReturn(new GmailClient.MailView(
                "m2",
                "OTP from Flipkart",
                "---------- Forwarded message ---------\nTo: buyer@shop.com\nUse 482193 to sign in",
                Map.of("To", "inbox@gmail.com", "Delivered-To", "inbox@gmail.com"),
                99));
        when(modules.flipkartRecipients("t1")).thenReturn(List.of(
                new TenantModuleStore.FlipkartRecipient(ACCOUNT, "buyer@shop.com", "buyer@shop.com", null),
                new TenantModuleStore.FlipkartRecipient(
                        UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        "other@shop.com",
                        "other@shop.com",
                        null)));

        ingest().ingest("t1", connection);

        verify(store).insertOtp("t1", ACCOUNT, "buyer@shop.com", "482193");
        verify(modules).touchSync("t1", connection, 99L);
    }

    @Test
    void skipsADeletedMessageAndReadsTheLoginCode() throws Exception {
        UUID connection = UUID.randomUUID();
        when(tokens.accessToken("t1", connection)).thenReturn("tok");
        when(modules.historyId("t1", connection)).thenReturn(Optional.of(10L));
        when(gmail.history("tok", 10L)).thenReturn(new GmailClient.HistoryPage(List.of("gone", "m3"), 15L));
        when(gmail.message("tok", "gone")).thenThrow(new GmailClient.GmailException("missing", true));
        when(gmail.message("tok", "m3")).thenReturn(new GmailClient.MailView(
                "m3",
                "Your Flipkart OTP",
                "482193 is your verification code",
                Map.of("To", "buyer@shop.com"),
                15));
        when(modules.flipkartRecipients("t1")).thenReturn(List.of(
                new TenantModuleStore.FlipkartRecipient(ACCOUNT, "buyer@shop.com", "buyer@shop.com", null)));

        ingest().ingest("t1", connection);

        verify(modules).markSeen("t1", connection, "gone");
        verify(store).insertOtp("t1", ACCOUNT, "buyer@shop.com", "482193");
        verify(modules).touchSync("t1", connection, 15L);
    }

    @Test
    void ignoresMailForAnAccountThatIsNotConfigured() throws Exception {
        UUID connection = UUID.randomUUID();
        when(tokens.accessToken("t1", connection)).thenReturn("tok");
        when(modules.historyId("t1", connection)).thenReturn(Optional.of(10L));
        when(gmail.history("tok", 10L)).thenReturn(new GmailClient.HistoryPage(List.of("m4"), 16L));
        when(gmail.message("tok", "m4")).thenReturn(new GmailClient.MailView(
                "m4",
                "Your Flipkart OTP",
                "111111 is your verification code",
                Map.of("To", "user301@mobogv.net"),
                16));
        when(modules.flipkartRecipients("t1")).thenReturn(List.of(
                new TenantModuleStore.FlipkartRecipient(ACCOUNT, "buyer@shop.com", "buyer@shop.com", null)));

        ingest().ingest("t1", connection);

        verify(store, never()).insertOtp(any(), any(), any(), any());
        verify(flipkartOrders, never()).noteShipment(any(), any(), any(), any(), any(), any());
        verify(modules).markSeen("t1", connection, "m4");
    }

    private GmailIngestService ingest() {
        return new GmailIngestService(modules, store, tokens, gmail, new GoogleSettings(), flipkartOrders);
    }
}
