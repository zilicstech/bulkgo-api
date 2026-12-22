package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface BillPaymentRepository extends JpaRepository<BillPaymentEntity, UUID> {
    List<BillPaymentEntity> findAllByOrderByCreatedAtDesc();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update BillPaymentEntity b set b.accountId = null where b.accountId = :accountId")
    void clearAccount(UUID accountId);

    List<BillPaymentEntity> findByBatchRefOrderByCreatedAtAsc(String batchRef);
}
