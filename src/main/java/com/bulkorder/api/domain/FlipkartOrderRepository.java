package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FlipkartOrderRepository extends JpaRepository<FlipkartOrderEntity, UUID> {
    List<FlipkartOrderEntity> findAllByDeletedAtIsNullOrderByCreatedAtDesc();

    Optional<FlipkartOrderEntity> findByBatchId(UUID batchId);
}
