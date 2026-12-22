package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantPlanRepository extends JpaRepository<TenantPlanEntity, String> {
}
