package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantServerConfigRepository extends JpaRepository<TenantServerConfigEntity, String> {
}
