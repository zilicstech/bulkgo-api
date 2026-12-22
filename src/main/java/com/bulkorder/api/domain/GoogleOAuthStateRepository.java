package com.bulkorder.api.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface GoogleOAuthStateRepository extends JpaRepository<GoogleOAuthStateEntity, String> {
    void deleteByExpiresAtBefore(Instant cutoff);
}
