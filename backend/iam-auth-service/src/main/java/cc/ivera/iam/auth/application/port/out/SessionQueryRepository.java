package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.domain.model.ActiveSession;

import java.util.List;

public interface SessionQueryRepository {

    List<ActiveSession> findSessions(long tenantId, Long userId, String status, int offset, int limit);

    long countSessions(long tenantId, Long userId, String status);

    boolean revokeSession(long tenantId, long sessionId, String reason);

    int revokeUserSessions(long tenantId, long userId, String reason);

    int revokeTenantSessions(long tenantId, String reason);

    void upsertPasswordCredentialAndRevoke(long tenantId, long userId, String passwordPhc);

    default void upsertPasswordCredentialAndRevoke(
            long tenantId, long userId, String passwordPhc, boolean requireReset) {
        upsertPasswordCredentialAndRevoke(tenantId, userId, passwordPhc);
    }
}
