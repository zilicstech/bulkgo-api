package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface GiftVoucherRepository extends JpaRepository<GiftVoucherEntity, UUID> {
    List<GiftVoucherEntity> findAllByOrderByCreatedAtDesc();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update GiftVoucherEntity v set v.accountId = null where v.accountId = :accountId")
    void clearAccount(UUID accountId);

    List<GiftVoucherEntity> findByStatusOrderByCreatedAtAsc(String status);

    boolean existsByCodeLast4AndFaceValue(String codeLast4, java.math.BigDecimal faceValue);
}
