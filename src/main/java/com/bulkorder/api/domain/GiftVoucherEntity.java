package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gift_voucher")
public class GiftVoucherEntity {
    @Id
    private UUID id;
    private String tenantId;
    private String marketplace;
    private String codeCipher;
    private String codeLast4;
    private BigDecimal faceValue;
    private BigDecimal remaining;
    private String status;
    private UUID accountId;
    private String detail;
    private Instant createdAt;
    private Instant loadedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getMarketplace() { return marketplace; }
    public void setMarketplace(String marketplace) { this.marketplace = marketplace; }
    public String getCodeCipher() { return codeCipher; }
    public void setCodeCipher(String codeCipher) { this.codeCipher = codeCipher; }
    public String getCodeLast4() { return codeLast4; }
    public void setCodeLast4(String codeLast4) { this.codeLast4 = codeLast4; }
    public BigDecimal getFaceValue() { return faceValue == null ? BigDecimal.ZERO : faceValue; }
    public void setFaceValue(BigDecimal faceValue) { this.faceValue = faceValue; }
    public BigDecimal getRemaining() { return remaining == null ? BigDecimal.ZERO : remaining; }
    public void setRemaining(BigDecimal remaining) { this.remaining = remaining; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getLoadedAt() { return loadedAt; }
    public void setLoadedAt(Instant loadedAt) { this.loadedAt = loadedAt; }
}
