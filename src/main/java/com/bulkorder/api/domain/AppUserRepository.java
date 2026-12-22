package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUserEntity, String> {
    Optional<AppUserEntity> findByEmailIgnoreCase(String email);

    List<AppUserEntity> findByTenantIdOrderByEmailAsc(String tenantId);

    boolean existsByEmailIgnoreCase(String email);
}
