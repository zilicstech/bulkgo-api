package com.bulkorder.api.mail;

import com.bulkorder.api.store.TenantModuleStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipientResolverTest {
    private static final UUID ONE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TWO = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void matchesTheAccountNamedInToWhenMailWasForwardedIntoGmail() {
        var accounts = List.of(
                account(ONE, "buyer@shop.com"),
                account(TWO, "other@shop.com"));
        var mail = new GmailClient.MailView(
                "m1",
                "Your Flipkart OTP",
                "482193 is your verification code",
                Map.of(
                        "To", "Buyer Name <Buyer@shop.com>",
                        "Delivered-To", "inbox@gmail.com",
                        "X-Forwarded-To", "inbox@gmail.com",
                        "X-Forwarded-For", "buyer@shop.com inbox@gmail.com"),
                1);
        assertEquals(ONE, RecipientResolver.resolve(accounts, mail).orElseThrow().id());
    }

    @Test
    void readsTheOriginalToFromAForwardedBodyWhenTheHeaderWasRewritten() {
        var accounts = List.of(
                account(ONE, "buyer@shop.com"),
                account(TWO, "other@shop.com"));
        var mail = new GmailClient.MailView(
                "m1",
                "OTP from Flipkart",
                """
                ---------- Forwarded message ---------
                From: Flipkart
                To: buyer@shop.com

                Use 482193 to sign in
                """,
                Map.of("To", "inbox@gmail.com", "Delivered-To", "inbox@gmail.com"),
                1);
        assertEquals(ONE, RecipientResolver.resolve(accounts, mail).orElseThrow().id());
    }

    @Test
    void keepsACodeAddressedToTheGmailWhenThatGmailIsTheFlipkartLogin() {
        var accounts = List.of(account(ONE, "inbox@gmail.com"), account(TWO, "other@shop.com"));
        var mail = new GmailClient.MailView(
                "m1",
                "OTP",
                "482193 is your verification code",
                Map.of("To", "inbox@gmail.com", "Delivered-To", "inbox@gmail.com"),
                1);
        assertEquals(ONE, RecipientResolver.resolve(accounts, mail).orElseThrow().id());
    }

    @Test
    void doesNotGuessWhenToIsOnlyTheSharedInbox() {
        var accounts = List.of(account(ONE, "buyer@shop.com"));
        var mail = new GmailClient.MailView(
                "m1",
                "OTP",
                "482193 is your verification code for buyer@shop.com",
                Map.of("To", "inbox@gmail.com", "Delivered-To", "inbox@gmail.com"),
                1);
        assertTrue(RecipientResolver.resolve(accounts, mail).isEmpty());
    }

    @Test
    void leavesTheCodeUnmatchedWhenTwoAccountsAreBothAddressed() {
        var accounts = List.of(account(ONE, "buyer@shop.com"), account(TWO, "other@shop.com"));
        var mail = new GmailClient.MailView(
                "m1",
                "OTP",
                "482193 is your verification code",
                Map.of("To", "buyer@shop.com, other@shop.com", "Delivered-To", "inbox@gmail.com"),
                1);
        assertTrue(RecipientResolver.resolve(accounts, mail).isEmpty());
    }

    private static TenantModuleStore.FlipkartRecipient account(UUID id, String loginId) {
        return new TenantModuleStore.FlipkartRecipient(id, loginId, loginId, "inbox@gmail.com");
    }
}
