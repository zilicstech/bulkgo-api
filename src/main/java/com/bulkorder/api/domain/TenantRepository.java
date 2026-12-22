package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<TenantEntity, String> {
    List<TenantEntity> findAllByOrderByNameAsc();
}
