package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FlipkartOrderHistoryRepository extends JpaRepository<FlipkartOrderHistoryEntity, UUID> {
    Optional<FlipkartOrderHistoryEntity> findByFlipkartOrderId(String flipkartOrderId);

    Optional<FlipkartOrderHistoryEntity> findByCancelJobId(UUID cancelJobId);

    List<FlipkartOrderHistoryEntity> findAllByOrderByPlacedAtDesc();

    @Query("""
            select h from FlipkartOrderHistoryEntity h
            where h.placedAt >= :start and h.placedAt < :end
              and (:user = '' or lower(case when h.username is null or h.username = '' then coalesce(h.accountEmail, '') else h.username end) = lower(:user))
              and (:orderName = ''
                   or (:orderName = '__none__' and (h.orderName is null or h.orderName = ''))
                   or lower(coalesce(h.orderName, '')) = lower(:orderName))
              and (:status = '' or h.status = :status)
            order by h.placedAt desc
            """)
    List<FlipkartOrderHistoryEntity> search(
            @Param("start") Instant start,
            @Param("end") Instant end,
            @Param("user") String user,
            @Param("orderName") String orderName,
            @Param("status") String status);

    @Query("""
            select distinct
              case when h.username is null or h.username = '' then coalesce(h.accountEmail, '') else h.username end,
              coalesce(h.orderName, ''),
              coalesce(h.status, '')
            from FlipkartOrderHistoryEntity h
            """)
    List<Object[]> choices();
}
