package com.bulkorder.api.vault;

import com.bulkorder.api.wire.Wire;

import java.util.UUID;

/**
 * First issuer is the encrypted vault with cards typed in by the tenant.
 * A later issuer can replace this without changing the payment endpoint.
 */
public interface VirtualCardProvider {
    String name();

    Wire.PaymentMaterial material(String tenantId, UUID cardId);
}
