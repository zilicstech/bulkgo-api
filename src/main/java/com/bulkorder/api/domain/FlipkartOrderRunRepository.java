package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FlipkartOrderRunRepository extends JpaRepository<FlipkartOrderRunEntity, UUID> {
    List<FlipkartOrderRunEntity> findByOrderIdOrderByAccountEmailAsc(UUID orderId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update FlipkartOrderRunEntity r
               set r.deletedAt = :deletedAt, r.updatedAt = :deletedAt
             where r.orderId = :orderId and r.deletedAt is null
            """)
    void softDeleteByOrderId(UUID orderId, Instant deletedAt);

    Optional<FlipkartOrderRunEntity> findByJobId(UUID jobId);

    List<FlipkartOrderRunEntity> findByAccountIdAndStatusInOrderByCreatedAtDesc(UUID accountId, Collection<String> statuses);

    List<FlipkartOrderRunEntity> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    List<FlipkartOrderRunEntity> findByCreatedAtGreaterThanEqual(Instant createdAt);
}
