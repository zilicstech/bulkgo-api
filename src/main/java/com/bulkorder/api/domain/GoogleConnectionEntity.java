package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "google_connection")
public class GoogleConnectionEntity {
    @Id
    private UUID id;
    private String tenantId;
    private String email;
    private String secretCipher;
    private String googleSub;
    private String accessTokenCipher;
    private String refreshTokenCipher;
    private Instant tokenExpiresAt;
    private String grantedScope;
    private Long historyId;
    private Instant watchExpiresAt;
    private Instant lastSyncAt;
    private String status;
    private String detail;
    private Instant createdAt;
    private Instant checkedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getSecretCipher() { return secretCipher; }
    public void setSecretCipher(String secretCipher) { this.secretCipher = secretCipher; }
    public String getGoogleSub() { return googleSub; }
    public void setGoogleSub(String googleSub) { this.googleSub = googleSub; }
    public String getAccessTokenCipher() { return accessTokenCipher; }
    public void setAccessTokenCipher(String accessTokenCipher) { this.accessTokenCipher = accessTokenCipher; }
    public String getRefreshTokenCipher() { return refreshTokenCipher; }
    public void setRefreshTokenCipher(String refreshTokenCipher) { this.refreshTokenCipher = refreshTokenCipher; }
    public Instant getTokenExpiresAt() { return tokenExpiresAt; }
    public void setTokenExpiresAt(Instant tokenExpiresAt) { this.tokenExpiresAt = tokenExpiresAt; }
    public String getGrantedScope() { return grantedScope; }
    public void setGrantedScope(String grantedScope) { this.grantedScope = grantedScope; }
    public Long getHistoryId() { return historyId; }
    public void setHistoryId(Long historyId) { this.historyId = historyId; }
    public Instant getWatchExpiresAt() { return watchExpiresAt; }
    public void setWatchExpiresAt(Instant watchExpiresAt) { this.watchExpiresAt = watchExpiresAt; }
    public Instant getLastSyncAt() { return lastSyncAt; }
    public void setLastSyncAt(Instant lastSyncAt) { this.lastSyncAt = lastSyncAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getCheckedAt() { return checkedAt; }
    public void setCheckedAt(Instant checkedAt) { this.checkedAt = checkedAt; }
}
