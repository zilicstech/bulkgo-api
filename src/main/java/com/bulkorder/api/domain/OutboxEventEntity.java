package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_event", schema = "public")
public class OutboxEventEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID batchId;
    private String eventType;
    private String payload;
    private Instant createdAt;
    private Instant publishedAt;

    public void setBatchId(UUID batchId) { this.batchId = batchId; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public void setPayload(String payload) { this.payload = payload; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
