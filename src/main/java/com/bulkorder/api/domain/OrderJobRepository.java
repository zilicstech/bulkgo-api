package com.bulkorder.api.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface OrderJobRepository extends JpaRepository<OrderJobEntity, UUID> {
    long countByBatchId(UUID batchId);

    long countByBatchIdAndStatus(UUID batchId, String status);

    long countByBatchIdAndStatusIn(UUID batchId, Collection<String> statuses);

    long countByAssignedServerIdAndStatusIn(UUID serverId, Collection<String> statuses);

    List<OrderJobEntity> findByBatchId(UUID batchId);

    List<OrderJobEntity> findByAssignedServerIdAndStatus(UUID serverId, String status);

    boolean existsByStatus(String status);

    boolean existsByAccountId(UUID accountId);

    boolean existsByAccountIdAndStatusIn(UUID accountId, Collection<String> statuses);

    @Query("""
            select j.id as id, b.id as batchId, j.status as status, j.externalOrderId as externalOrderId,
                   j.failureCode as failureCode, j.createdAt as createdAt, j.finishedAt as finishedAt,
                   b.productUrl as productUrl, b.quantity as quantity, b.placeOrder as placeOrder
              from OrderJobEntity j
              join OrderBatchEntity b on b.id = j.batchId
             where j.accountId = :accountId and b.marketplace = :marketplace
             order by j.createdAt desc
            """)
    List<Views.AccountOrderRow> ordersForAccount(UUID accountId, String marketplace);

    java.util.Optional<OrderJobEntity> findFirstByExternalOrderId(String externalOrderId);

    @Query("""
            select j.id as id, j.status as status, j.attempt as attempt, j.externalOrderId as externalOrderId,
                   j.cardLast4 as cardLast4, j.failureCode as failureCode, j.reportedVia as reportedVia,
                   a.label as accountLabel, a.loginId as loginId
              from OrderJobEntity j
              join MarketplaceAccountEntity a on a.id = j.accountId
             where j.batchId = :batchId
             order by j.createdAt
            """)
    List<Views.JobRow> rowsForBatch(UUID batchId);

    @Query("""
            select j.id as id, j.status as status, j.failureCode as failureCode, j.createdAt as createdAt,
                   j.externalOrderId as externalOrderId, b.marketplace as marketplace,
                   a.label as accountLabel, a.loginId as loginId
              from OrderJobEntity j
              join OrderBatchEntity b on b.id = j.batchId
              join MarketplaceAccountEntity a on a.id = j.accountId
             where (:status = '' or j.status = :status)
             order by j.createdAt desc
            """)
    List<Views.AdminJobRow> adminRows(String status, Pageable page);

    @Query("""
            select j.id as id, j.status as status, j.failureCode as failureCode, j.updatedAt as updatedAt,
                   b.marketplace as marketplace
              from OrderJobEntity j
              join OrderBatchEntity b on b.id = j.batchId
             where j.status in ('FAILED', 'ABANDONED')
             order by j.updatedAt desc
            """)
    List<Views.IssueRow> issues(Pageable page);

    @Query("""
            select j.id as id, j.idempotencyKey as idempotencyKey, j.validation as validation, j.cardId as cardId,
                   b.marketplace as marketplace, b.productUrl as productUrl, b.quantity as quantity, b.placeOrder as placeOrder,
                   a.id as accountId, a.loginMethod as loginMethod, a.loginId as loginId, a.profileKey as profileKey,
                   addr.recipientName as recipientName, cfg.baseUrl as baseUrl
              from OrderJobEntity j
              join OrderBatchEntity b on b.id = j.batchId
              join MarketplaceAccountEntity a on a.id = j.accountId
              left join AccountAddressEntity addr on addr.id = j.addressId
              left join TenantMarketplaceConfigEntity cfg
                on cfg.tenantId = j.tenantId and cfg.marketplace = b.marketplace
             where j.id = :id
            """)
    Views.JobSpecRow spec(UUID id);

    @Modifying
    @Transactional
    @Query("""
            update OrderJobEntity j
               set j.status = 'CANCELLED', j.finishedAt = CURRENT_TIMESTAMP, j.updatedAt = CURRENT_TIMESTAMP
             where j.status = 'QUEUED'
            """)
    void cancelQueued();
}
