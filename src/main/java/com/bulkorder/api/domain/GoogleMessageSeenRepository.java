package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface GoogleMessageSeenRepository extends JpaRepository<GoogleMessageSeenEntity, GoogleMessageSeenEntity.Key> {
    boolean existsByConnectionIdAndMessageId(UUID connectionId, String messageId);
}
