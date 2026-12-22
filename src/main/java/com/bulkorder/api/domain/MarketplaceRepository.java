package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MarketplaceRepository extends JpaRepository<MarketplaceEntity, String> {
    List<MarketplaceEntity> findAllByOrderByNameAsc();
}
