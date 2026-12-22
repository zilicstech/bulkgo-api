package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MarketplaceAccountRepository extends JpaRepository<MarketplaceAccountEntity, UUID> {
    List<MarketplaceAccountEntity> findAllByOrderByCreatedAtDesc();

    @Query("""
            select case when count(a) > 0 then true else false end
              from MarketplaceAccountEntity a
             where upper(a.marketplace) = upper(:marketplace)
               and lower(a.loginId) = lower(:loginId)
            """)
    boolean existsByMarketplaceAndLoginId(String marketplace, String loginId);

    boolean existsByAccountCode(String accountCode);

    Optional<MarketplaceAccountEntity> findByAccountCodeIgnoreCase(String accountCode);

    List<MarketplaceAccountEntity> findByMarketplaceIgnoreCaseOrderByCreatedAtDesc(String marketplace);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update MarketplaceAccountEntity a
               set a.connectionId = null
             where a.connectionId = :connectionId
            """)
    void clearConnection(UUID connectionId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update MarketplaceAccountEntity a
               set a.connectionId = :connectionId
             where a.connectionId is null
               and upper(a.marketplace) = 'FLIPKART'
            """)
    void attachOpenFlipkartAccounts(UUID connectionId);

    @Query("""
            select a.id from MarketplaceAccountEntity a
             where lower(a.mailboxAlias) = :alias or lower(a.loginId) = :alias
            """)
    List<UUID> idsForAlias(String alias);
}
