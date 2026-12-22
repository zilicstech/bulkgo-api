package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantRateRepository extends JpaRepository<TenantRateEntity, TenantRateEntity.Key> {
    List<TenantRateEntity> findByTenantIdOrderByMarketplaceAsc(String tenantId);

    void deleteByTenantId(String tenantId);
}
