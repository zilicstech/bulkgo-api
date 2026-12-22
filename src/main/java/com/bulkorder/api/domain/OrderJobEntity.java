package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_job")
public class OrderJobEntity {
    @Id
    private UUID id;
    private UUID batchId;
    private String tenantId;
    private UUID accountId;
    private UUID addressId;
    private UUID cardId;
    private String idempotencyKey;
    private String status;
    private int priority;
    private Instant scheduledAt;
    private UUID assignedServerId;
    private Instant assignedAt;
    private Instant leaseExpiresAt;
    private int attempt;
    private String externalOrderId;
    private String cardLast4;
    private String failureCode;
    private String reportedVia;
    private boolean validation;
    private Instant deadlineAt;
    private Instant finishedAt;
    private Instant createdAt;
    private Instant updatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public void setAddressId(UUID addressId) { this.addressId = addressId; }
    public UUID getCardId() { return cardId; }
    public void setCardId(UUID cardId) { this.cardId = cardId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public void setPriority(int priority) { this.priority = priority; }
    public void setScheduledAt(Instant scheduledAt) { this.scheduledAt = scheduledAt; }
    public UUID getAssignedServerId() { return assignedServerId; }
    public void setAssignedServerId(UUID assignedServerId) { this.assignedServerId = assignedServerId; }
    public void setAssignedAt(Instant assignedAt) { this.assignedAt = assignedAt; }
    public void setLeaseExpiresAt(Instant leaseExpiresAt) { this.leaseExpiresAt = leaseExpiresAt; }
    public void setDeadlineAt(Instant deadlineAt) { this.deadlineAt = deadlineAt; }
    public void setAttempt(int attempt) { this.attempt = attempt; }
    public void setExternalOrderId(String externalOrderId) { this.externalOrderId = externalOrderId; }
    public String getExternalOrderId() { return externalOrderId; }
    public String getCardLast4() { return cardLast4; }
    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String failureCode) { this.failureCode = failureCode; }
    public String getReportedVia() { return reportedVia; }
    public boolean isValidation() { return validation; }
    public void setValidation(boolean validation) { this.validation = validation; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
