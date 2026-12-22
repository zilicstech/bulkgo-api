package com.bulkorder.api.vault;

import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.wire.Wire;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ManualVaultCardProvider implements VirtualCardProvider {
    private final PlatformStore store;
    private final SecretVault vault;

    public ManualVaultCardProvider(PlatformStore store, SecretVault vault) {
        this.store = store;
        this.vault = vault;
    }

    @Override
    public String name() {
        return "manual-vault";
    }

    @Override
    public Wire.PaymentMaterial material(String tenantId, UUID cardId) {
        PlatformStore.CardSecret secret = store.card(tenantId, cardId).orElseThrow(() -> new IllegalStateException("Card is missing."));
        return new Wire.PaymentMaterial(
                vault.decrypt(secret.pan()),
                secret.expiry(),
                vault.decrypt(secret.cvv()),
                secret.holder(),
                vault.decrypt(secret.pin()),
                secret.last4(),
                null);
    }
}
