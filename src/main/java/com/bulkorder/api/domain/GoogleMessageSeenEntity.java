package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "google_message_seen")
@IdClass(GoogleMessageSeenEntity.Key.class)
public class GoogleMessageSeenEntity {
    @Id
    private UUID connectionId;
    @Id
    private String messageId;
    private Instant seenAt;

    public UUID getConnectionId() { return connectionId; }
    public void setConnectionId(UUID connectionId) { this.connectionId = connectionId; }
    public String getMessageId() { return messageId; }
    public void setMessageId(String messageId) { this.messageId = messageId; }
    public Instant getSeenAt() { return seenAt; }
    public void setSeenAt(Instant seenAt) { this.seenAt = seenAt; }

    public static final class Key implements Serializable {
        private UUID connectionId;
        private String messageId;

        public Key() {
        }

        public Key(UUID connectionId, String messageId) {
            this.connectionId = connectionId;
            this.messageId = messageId;
        }

        public UUID getConnectionId() { return connectionId; }
        public void setConnectionId(UUID connectionId) { this.connectionId = connectionId; }
        public String getMessageId() { return messageId; }
        public void setMessageId(String messageId) { this.messageId = messageId; }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Key key)) {
                return false;
            }
            return Objects.equals(connectionId, key.connectionId) && Objects.equals(messageId, key.messageId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(connectionId, messageId);
        }
    }
}
