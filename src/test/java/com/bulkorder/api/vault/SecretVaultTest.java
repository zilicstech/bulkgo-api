package com.bulkorder.api.vault;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SecretVaultTest {
    @Test
    void roundTripsThePinAndKeepsOnlyTheLastFourInTheClear() {
        SecretVault vault = new SecretVault("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        String cipher = vault.encrypt("1234");
        assertEquals("1234", vault.decrypt(cipher));
        assertEquals("4242", SecretVault.last4("4111 1111 1111 4242"));
    }
}
