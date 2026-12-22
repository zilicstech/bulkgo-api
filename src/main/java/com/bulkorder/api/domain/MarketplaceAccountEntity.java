package com.bulkorder.api.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "marketplace_account")
public class MarketplaceAccountEntity {
    @Id
    private UUID id;
    @Column(name = "account_code", length = 6)
    private String accountCode;
    private String tenantId;
    private String marketplace;
    private String label;
    private String loginMethod;
    private String loginId;
    private String mailboxAlias;
    private UUID connectionId;
    private String forwardAddress;
    private String profileKey;
    private String health;
    private boolean active;
    @Column(name = "is_verified")
    private boolean verified;
    private String secretCipher;
    private String totpCipher;
    private String customerId;
    private BigDecimal walletBalance = BigDecimal.ZERO;
    private Instant lastUsedAt;
    private Instant createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String accountCode) { this.accountCode = accountCode; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getMarketplace() { return marketplace; }
    public void setMarketplace(String marketplace) { this.marketplace = marketplace; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getLoginMethod() { return loginMethod; }
    public void setLoginMethod(String loginMethod) { this.loginMethod = loginMethod; }
    public String getLoginId() { return loginId; }
    public void setLoginId(String loginId) { this.loginId = loginId; }
    public String getMailboxAlias() { return mailboxAlias; }
    public void setMailboxAlias(String mailboxAlias) { this.mailboxAlias = mailboxAlias; }
    public UUID getConnectionId() { return connectionId; }
    public void setConnectionId(UUID connectionId) { this.connectionId = connectionId; }
    public String getForwardAddress() { return forwardAddress; }
    public void setForwardAddress(String forwardAddress) { this.forwardAddress = forwardAddress; }
    public String getProfileKey() { return profileKey; }
    public void setProfileKey(String profileKey) { this.profileKey = profileKey; }
    public String getHealth() { return health; }
    public void setHealth(String health) { this.health = health; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public String getSecretCipher() { return secretCipher; }
    public void setSecretCipher(String secretCipher) { this.secretCipher = secretCipher; }
    public String getTotpCipher() { return totpCipher; }
    public void setTotpCipher(String totpCipher) { this.totpCipher = totpCipher; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public BigDecimal getWalletBalance() { return walletBalance == null ? BigDecimal.ZERO : walletBalance; }
    public void setWalletBalance(BigDecimal walletBalance) { this.walletBalance = walletBalance; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
