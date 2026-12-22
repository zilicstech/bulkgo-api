package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OrderBatchRepository extends JpaRepository<OrderBatchEntity, UUID> {
    List<OrderBatchEntity> findAllByOrderByCreatedAtDesc();

    @Modifying
    @Query("""
            update OrderBatchEntity b
               set b.status = :status, b.closedAt = :closedAt
             where b.id = :id and b.status = 'OPEN'
            """)
    int close(UUID id, String status, Instant closedAt);
}
