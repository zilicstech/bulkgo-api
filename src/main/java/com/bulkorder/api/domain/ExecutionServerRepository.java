package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ExecutionServerRepository extends JpaRepository<ExecutionServerEntity, UUID> {
    List<ExecutionServerEntity> findAllByOrderByTenantIdAscBaseUrlAsc();

    List<ExecutionServerEntity> findByTenantIdOrderByBaseUrlAsc(String tenantId);

    @Query("""
            select s from ExecutionServerEntity s
             where s.tenantId = :tenantId and s.status = 'ONLINE' and s.lastSeenAt > :cutoff
            """)
    List<ExecutionServerEntity> onlineSince(String tenantId, Instant cutoff);

    @Modifying
    @Transactional
    @Query("update ExecutionServerEntity s set s.status = 'OFFLINE', s.lastSeenAt = :seen where s.tenantId = :tenantId")
    void markOffline(String tenantId, Instant seen);
}
