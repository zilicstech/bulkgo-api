package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GoogleInboxRegistryRepository extends JpaRepository<GoogleInboxRegistryEntity, String> {
    Optional<GoogleInboxRegistryEntity> findByTenantId(String tenantId);
}
