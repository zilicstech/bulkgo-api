package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "flipkart_order_history")
public class FlipkartOrderHistoryEntity {
    @Id
    private UUID id;
    private String tenantId;
    private String flipkartOrderId;
    private UUID accountId;
    private String accountEmail;
    private String status;
    private String deliveryCode;
    private Instant placedAt;
    private Instant lastCheckedAt;
    private Instant statusUpdatedAt;
    private Instant createdAt;
    private Instant updatedAt;
    private String orderName;
    private String username;
    private UUID cancelJobId;
    private String statusBefore;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getFlipkartOrderId() { return flipkartOrderId; }
    public void setFlipkartOrderId(String flipkartOrderId) { this.flipkartOrderId = flipkartOrderId; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public String getAccountEmail() { return accountEmail; }
    public void setAccountEmail(String accountEmail) { this.accountEmail = accountEmail; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDeliveryCode() { return deliveryCode; }
    public void setDeliveryCode(String deliveryCode) { this.deliveryCode = deliveryCode; }
    public Instant getPlacedAt() { return placedAt; }
    public void setPlacedAt(Instant placedAt) { this.placedAt = placedAt; }
    public Instant getLastCheckedAt() { return lastCheckedAt; }
    public void setLastCheckedAt(Instant lastCheckedAt) { this.lastCheckedAt = lastCheckedAt; }
    public Instant getStatusUpdatedAt() { return statusUpdatedAt; }
    public void setStatusUpdatedAt(Instant statusUpdatedAt) { this.statusUpdatedAt = statusUpdatedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public String getOrderName() { return orderName; }
    public void setOrderName(String orderName) { this.orderName = orderName; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public UUID getCancelJobId() { return cancelJobId; }
    public void setCancelJobId(UUID cancelJobId) { this.cancelJobId = cancelJobId; }
    public String getStatusBefore() { return statusBefore; }
    public void setStatusBefore(String statusBefore) { this.statusBefore = statusBefore; }
}
