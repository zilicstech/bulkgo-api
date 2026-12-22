package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderTrackingEventRepository extends JpaRepository<OrderTrackingEventEntity, UUID> {
    List<OrderTrackingEventEntity> findAllByOrderByOccurredAtDesc();

    List<OrderTrackingEventEntity> findByExternalOrderIdOrderByOccurredAtDesc(String externalOrderId);
}
