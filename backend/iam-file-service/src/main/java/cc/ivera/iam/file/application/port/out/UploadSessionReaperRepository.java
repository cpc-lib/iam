package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.ExpiredSession;

import java.time.Instant;
import java.util.List;

/**
 * Persistence for expiring stale upload sessions and releasing their quota reservations.
 */
public interface UploadSessionReaperRepository {

    List<ExpiredSession> findExpiredActiveSessions(Instant now, int limit);

    /** Version-and-status guarded INIT/UPLOADING/VERIFYING/MERGING -&gt; EXPIRED. */
    int markExpired(long tenantId, long sessionId, long expectedVersion);

    /**
     * Releases reservation bytes, clamped at zero so a concurrent adjustment can never drive
     * reserved_bytes negative.
     */
    int releaseReservation(long tenantId, long bytes);

    /**
     * Atomically transitions the expired session and releases its quota reservation.
     */
    default boolean expireAndRelease(ExpiredSession session) {
        int updated = markExpired(session.tenantId(), session.sessionId(), session.version());
        if (updated != 1) {
            return false;
        }
        releaseReservation(session.tenantId(), session.quotaReservationBytes());
        return true;
    }
}
