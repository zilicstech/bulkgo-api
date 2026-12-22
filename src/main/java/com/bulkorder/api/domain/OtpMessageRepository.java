package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OtpMessageRepository extends JpaRepository<OtpMessageEntity, UUID> {
    long countByAccountIdIsNullAndConsumedAtIsNull();

    List<OtpMessageEntity> findTop10ByAccountIdIsNullAndConsumedAtIsNullOrderByReceivedAtDesc();
}
