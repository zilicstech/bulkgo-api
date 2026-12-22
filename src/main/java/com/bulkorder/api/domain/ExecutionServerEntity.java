package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "execution_server", schema = "public")
public class ExecutionServerEntity {
    @Id
    private UUID id;
    private String tenantId;
    private String baseUrl;
    private Integer chromeProfiles;
    private int totalSlots;
    private String status;
    private String hmacSecret;
    private String version;
    private boolean chromeHealthy;
    private Instant lastSeenAt;
    private Instant idlePollAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public Integer getChromeProfiles() { return chromeProfiles; }
    public void setChromeProfiles(Integer chromeProfiles) { this.chromeProfiles = chromeProfiles; }
    public int getTotalSlots() { return totalSlots; }
    public void setTotalSlots(int totalSlots) { this.totalSlots = totalSlots; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getHmacSecret() { return hmacSecret; }
    public void setHmacSecret(String hmacSecret) { this.hmacSecret = hmacSecret; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public boolean isChromeHealthy() { return chromeHealthy; }
    public void setChromeHealthy(boolean chromeHealthy) { this.chromeHealthy = chromeHealthy; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public Instant getIdlePollAt() { return idlePollAt; }
    public void setIdlePollAt(Instant idlePollAt) { this.idlePollAt = idlePollAt; }
}
