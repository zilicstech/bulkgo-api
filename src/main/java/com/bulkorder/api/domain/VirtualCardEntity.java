package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "virtual_card")
public class VirtualCardEntity {
    @Id
    private UUID id;
    private String tenantId;
    private String label;
    private String last4;
    private String expiry;
    private String cardholder;
    private String panCipher;
    private String cvvCipher;
    private String pinCipher;
    private boolean active;
    private Instant createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getLast4() { return last4; }
    public void setLast4(String last4) { this.last4 = last4; }
    public String getExpiry() { return expiry; }
    public void setExpiry(String expiry) { this.expiry = expiry; }
    public String getCardholder() { return cardholder; }
    public void setCardholder(String cardholder) { this.cardholder = cardholder; }
    public String getPanCipher() { return panCipher; }
    public void setPanCipher(String panCipher) { this.panCipher = panCipher; }
    public String getCvvCipher() { return cvvCipher; }
    public void setCvvCipher(String cvvCipher) { this.cvvCipher = cvvCipher; }
    public String getPinCipher() { return pinCipher; }
    public void setPinCipher(String pinCipher) { this.pinCipher = pinCipher; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
