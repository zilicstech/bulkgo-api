package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VirtualCardRepository extends JpaRepository<VirtualCardEntity, UUID> {
    List<VirtualCardEntity> findAllByOrderByCreatedAtDesc();

    Optional<VirtualCardEntity> findByIdAndActiveTrue(UUID id);
}
