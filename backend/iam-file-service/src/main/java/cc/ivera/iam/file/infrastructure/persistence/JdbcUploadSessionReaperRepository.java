package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.application.model.ExpiredSession;
import cc.ivera.iam.file.application.port.out.UploadSessionReaperRepository;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class JdbcUploadSessionReaperRepository implements UploadSessionReaperRepository {

    private final FilePersistenceMapper mapper;

    public JdbcUploadSessionReaperRepository(FilePersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public List<ExpiredSession> findExpiredActiveSessions(Instant now, int limit) {
        return mapper.findExpiredSessions(now, limit);
    }

    @Override
    public int markExpired(long tenantId, long sessionId, long expectedVersion) {
        return mapper.markUploadSessionExpired(tenantId, sessionId, expectedVersion, Instant.now());
    }

    @Override
    public int releaseReservation(long tenantId, long bytes) {
        return mapper.releaseQuotaReservation(tenantId, bytes, Instant.now());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean expireAndRelease(ExpiredSession session) {
        int updated = markExpired(session.tenantId(), session.sessionId(), session.version());
        if (updated != 1) {
            return false;
        }
        releaseReservation(session.tenantId(), session.quotaReservationBytes());
        return true;
    }
}
