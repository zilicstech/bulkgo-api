package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {
    List<AuditLogEntity> findTop200ByOrderByCreatedAtDesc();

    List<AuditLogEntity> findTop200ByTenantIdOrderByCreatedAtDesc(String tenantId);
}
