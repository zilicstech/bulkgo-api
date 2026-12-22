package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_tracking_event")
public class OrderTrackingEventEntity {
    @Id
    private UUID id;
    private String tenantId;
    private UUID jobId;
    private String externalOrderId;
    private String eventType;
    private String summary;
    private Instant occurredAt;

    public String getExternalOrderId() { return externalOrderId; }
    public void setId(UUID id) { this.id = id; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }
    public void setExternalOrderId(String externalOrderId) { this.externalOrderId = externalOrderId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
}
