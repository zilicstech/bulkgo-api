package com.bulkorder.api.domain;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Postgres statements Spring Data cannot express: skip-locked claims, lease
 * reaping, and month boundaries taken from the database clock. They run
 * through the JPA session, so the tenant schema is the connection search path.
 */
@Repository
public class TenantSql {
    @PersistenceContext
    private EntityManager em;

    public UUID claimOne(UUID serverId) {
        @SuppressWarnings("unchecked")
        List<Object> ids = em.createNativeQuery("""
                SELECT id FROM order_job q
                 WHERE q.status = 'QUEUED' AND q.scheduled_at <= now()
                   AND NOT EXISTS (
                       SELECT 1 FROM order_job active
                        WHERE active.account_id = q.account_id
                          AND active.status IN ('ASSIGNED', 'RUNNING'))
                 ORDER BY q.priority, q.created_at
                 FOR UPDATE SKIP LOCKED
                 LIMIT 1
                """).getResultList();
        if (ids.isEmpty()) {
            return null;
        }
        UUID id = uuid(ids.get(0));
        em.createNativeQuery("""
                UPDATE order_job
                   SET status = 'ASSIGNED', assigned_server_id = :server, assigned_at = now(),
                       lease_expires_at = now() + interval '4 minutes',
                       deadline_at = now() + interval '15 minutes',
                       attempt = attempt + 1, updated_at = now()
                 WHERE id = :id
                """)
                .setParameter("server", serverId)
                .setParameter("id", id)
                .executeUpdate();
        return id;
    }

    public List<UUID> reapExpired(int attempts) {
        @SuppressWarnings("unchecked")
        List<Object> found = em.createNativeQuery("""
                SELECT DISTINCT batch_id FROM order_job
                 WHERE status IN ('ASSIGNED', 'RUNNING') AND lease_expires_at < now()
                """).getResultList();
        if (found.isEmpty()) {
            return List.of();
        }
        em.createNativeQuery("""
                UPDATE order_job
                   SET status = CASE WHEN attempt >= :attempts THEN 'ABANDONED' ELSE 'QUEUED' END,
                       assigned_server_id = NULL,
                       lease_expires_at = NULL,
                       reported_via = CASE WHEN attempt >= :attempts THEN 'REAPER' ELSE reported_via END,
                       failure_code = CASE WHEN attempt >= :attempts THEN 'lease expired' ELSE failure_code END,
                       finished_at = CASE WHEN attempt >= :attempts THEN now() ELSE NULL END,
                       updated_at = now()
                 WHERE status IN ('ASSIGNED', 'RUNNING')
                   AND lease_expires_at < now()
                """).setParameter("attempts", attempts).executeUpdate();
        return found.stream().map(TenantSql::uuid).toList();
    }

    public void failPastDeadline() {
        em.createNativeQuery("""
                UPDATE order_job
                   SET status = 'FAILED', failure_code = 'deadline', reported_via = 'REAPER',
                       finished_at = now(), updated_at = now()
                 WHERE status IN ('ASSIGNED', 'RUNNING') AND deadline_at < now()
                """).executeUpdate();
    }

    public int complete(UUID jobId, UUID serverId, String status, String externalOrderId, String cardLast4,
                        String failureCode, Instant finishedAt) {
        return em.createNativeQuery("""
                UPDATE order_job
                   SET status = :status,
                       external_order_id = CASE WHEN :setExternal THEN :externalOrderId ELSE external_order_id END,
                       card_last4 = CASE WHEN :setCard THEN :cardLast4 ELSE card_last4 END,
                       failure_code = CASE WHEN :setFailure THEN :failureCode ELSE NULL END,
                       reported_via = 'ACK',
                       finished_at = CASE WHEN :setFinished THEN :finishedAt ELSE now() END,
                       updated_at = now()
                 WHERE id = :id
                   AND assigned_server_id = :server
                   AND status NOT IN ('COMPLETED', 'FAILED', 'CANCELLED', 'ABANDONED')
                """)
                .setParameter("status", status)
                .setParameter("setExternal", externalOrderId != null)
                .setParameter("externalOrderId", externalOrderId == null ? "" : externalOrderId)
                .setParameter("setCard", cardLast4 != null)
                .setParameter("cardLast4", cardLast4 == null ? "" : cardLast4)
                .setParameter("setFailure", failureCode != null)
                .setParameter("failureCode", failureCode == null ? "" : failureCode)
                .setParameter("setFinished", finishedAt != null)
                .setParameter("finishedAt", Timestamp.from(finishedAt == null ? Instant.now() : finishedAt))
                .setParameter("id", jobId)
                .setParameter("server", serverId)
                .executeUpdate();
    }

    public void insertStep(UUID jobId, int sequence, String outcome, String message, Instant occurredAt) {
        em.createNativeQuery("""
                INSERT INTO order_job_step (job_id, sequence, outcome, message, created_at)
                VALUES (:jobId, :sequence, :outcome, :message, :createdAt)
                ON CONFLICT (job_id, sequence) DO NOTHING
                """)
                .setParameter("jobId", jobId)
                .setParameter("sequence", sequence)
                .setParameter("outcome", outcome)
                .setParameter("message", message)
                .setParameter("createdAt", Timestamp.from(occurredAt))
                .executeUpdate();
    }

    /** Keeps a job the runner is holding from being reaped while it waits for a free Chrome window. */
    public void touchHeld(UUID jobId, UUID serverId) {
        em.createNativeQuery("""
                UPDATE order_job
                   SET lease_expires_at = now() + interval '10 minutes',
                       deadline_at = GREATEST(COALESCE(deadline_at, now()), now() + interval '30 minutes'),
                       updated_at = now()
                 WHERE id = :id
                   AND assigned_server_id = :server
                   AND status IN ('ASSIGNED', 'RUNNING')
                """)
                .setParameter("id", jobId)
                .setParameter("server", serverId)
                .executeUpdate();
    }

    public void touchRunning(UUID jobId) {
        em.createNativeQuery("""
                UPDATE order_job
                   SET lease_expires_at = now() + interval '4 minutes',
                       status = CASE WHEN status = 'ASSIGNED' THEN 'RUNNING' ELSE status END,
                       updated_at = now()
                 WHERE id = :id AND status IN ('ASSIGNED', 'RUNNING')
                """).setParameter("id", jobId).executeUpdate();
        em.createNativeQuery("""
                UPDATE public.execution_server SET last_seen_at = now()
                 WHERE id = (SELECT assigned_server_id FROM order_job WHERE id = :id)
                """).setParameter("id", jobId).executeUpdate();
    }

    public void release(UUID jobId) {
        em.createNativeQuery("""
                UPDATE order_job
                   SET status = 'QUEUED', assigned_server_id = NULL, lease_expires_at = NULL,
                       attempt = GREATEST(attempt - 1, 0), updated_at = now()
                 WHERE id = :id AND status = 'ASSIGNED'
                """).setParameter("id", jobId).executeUpdate();
    }

    public Object[] monthUsage() {
        return (Object[]) em.createNativeQuery("""
                SELECT count(*),
                       count(*) FILTER (WHERE status IN ('FAILED', 'ABANDONED'))
                  FROM order_job
                 WHERE created_at >= date_trunc('month', now())
                """).getSingleResult();
    }

    public List<Object[]> completedThisMonth() {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT b.marketplace, count(*)
                  FROM order_job j
                  JOIN order_batch b ON b.id = j.batch_id
                 WHERE j.status = 'COMPLETED'
                   AND coalesce(j.finished_at, j.updated_at) >= date_trunc('month', now())
                 GROUP BY b.marketplace
                """).getResultList();
        return rows;
    }

    public int ordersThisMonth() {
        Number count = (Number) em.createNativeQuery("""
                SELECT count(*) FROM order_job WHERE created_at >= date_trunc('month', now())
                """).getSingleResult();
        return count.intValue();
    }

    public record ClaimedOtp(String code, Instant receivedAt) {
    }

    public ClaimedOtp claimOtp(UUID accountId, Instant since) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT id, code, received_at FROM otp_message
                 WHERE account_id = :accountId AND consumed_at IS NULL AND received_at >= :since
                 ORDER BY received_at
                 FOR UPDATE SKIP LOCKED
                 LIMIT 1
                """)
                .setParameter("accountId", accountId)
                .setParameter("since", Timestamp.from(since))
                .getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Object[] row = rows.get(0);
        em.createNativeQuery("UPDATE otp_message SET consumed_at = now() WHERE id = :id")
                .setParameter("id", row[0])
                .executeUpdate();
        Instant received = receivedAt(row[2]);
        return new ClaimedOtp((String) row[1], received);
    }

    private static Instant receivedAt(Object value) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof java.time.OffsetDateTime offset) {
            return offset.toInstant();
        }
        throw new IllegalStateException("Unexpected received_at type " + (value == null ? "null" : value.getClass().getName()));
    }

    private static UUID uuid(Object value) {
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }
}
