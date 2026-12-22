package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderJobStepRepository extends JpaRepository<OrderJobStepEntity, Long> {
    List<OrderJobStepEntity> findByJobIdOrderBySequenceAsc(UUID jobId);
}
