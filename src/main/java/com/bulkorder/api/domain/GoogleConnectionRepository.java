package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoogleConnectionRepository extends JpaRepository<GoogleConnectionEntity, UUID> {
    List<GoogleConnectionEntity> findAllByOrderByCreatedAtDesc();

    Optional<GoogleConnectionEntity> findByEmail(String email);

    Optional<GoogleConnectionEntity> findFirstByOrderByCreatedAtDesc();
}
