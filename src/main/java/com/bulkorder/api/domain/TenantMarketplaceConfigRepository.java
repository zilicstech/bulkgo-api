package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantMarketplaceConfigRepository extends JpaRepository<TenantMarketplaceConfigEntity, UUID> {
    Optional<TenantMarketplaceConfigEntity> findByTenantIdAndMarketplace(String tenantId, String marketplace);

    List<TenantMarketplaceConfigEntity> findByTenantIdAndEnabledTrue(String tenantId);
}
