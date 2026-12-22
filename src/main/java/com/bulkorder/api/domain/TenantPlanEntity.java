package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "tenant_plan", schema = "public")
public class TenantPlanEntity {
    @Id
    private String tenantId;
    private int monthlyOrderQuota;
    private int defaultChromeProfiles;
    private int maxAttempts;
    private BigDecimal monthlyFee;
    private String currency;

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public int getMonthlyOrderQuota() { return monthlyOrderQuota; }
    public void setMonthlyOrderQuota(int monthlyOrderQuota) { this.monthlyOrderQuota = monthlyOrderQuota; }
    public int getDefaultChromeProfiles() { return defaultChromeProfiles; }
    public void setDefaultChromeProfiles(int defaultChromeProfiles) { this.defaultChromeProfiles = defaultChromeProfiles; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public BigDecimal getMonthlyFee() { return monthlyFee; }
    public void setMonthlyFee(BigDecimal monthlyFee) { this.monthlyFee = monthlyFee; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}
