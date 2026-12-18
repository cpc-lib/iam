package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.auth.application.port.out.SessionQueryRepository;
import cc.ivera.iam.auth.domain.model.ActiveSession;

import java.util.List;
import java.util.Objects;

public class SessionQueryUseCase {

    private final SessionQueryRepository sessionQueryRepository;

    public SessionQueryUseCase(SessionQueryRepository sessionQueryRepository) {
        this.sessionQueryRepository = Objects.requireNonNull(sessionQueryRepository);
    }

    public SessionPageResult listSessions(long tenantId, Long userId, String status, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        int offset = (safePage - 1) * safePageSize;

        String safeStatus = (status != null && !status.isBlank()) ? status.trim().toUpperCase() : null;
        List<ActiveSession> items = sessionQueryRepository.findSessions(tenantId, userId, safeStatus, offset, safePageSize);
        long total = sessionQueryRepository.countSessions(tenantId, userId, safeStatus);

        return new SessionPageResult(items, total, safePage, safePageSize);
    }

    public boolean revokeSession(long tenantId, long sessionId, String reason) {
        String safeReason = (reason != null && !reason.isBlank()) ? reason.trim() : "ADMIN_MANUAL_REVOKE";
        return sessionQueryRepository.revokeSession(tenantId, sessionId, safeReason);
    }

    public int revokeUserSessions(long tenantId, long userId, String reason) {
        String safeReason = (reason != null && !reason.isBlank()) ? reason.trim() : "USER_SESSION_REVOKED";
        return sessionQueryRepository.revokeUserSessions(tenantId, userId, safeReason);
    }

    public int revokeTenantSessions(long tenantId, String reason) {
        String safeReason = (reason != null && !reason.isBlank()) ? reason.trim() : "TENANT_DISABLED";
        return sessionQueryRepository.revokeTenantSessions(tenantId, safeReason);
    }

    public void upsertPasswordCredentialAndRevoke(long tenantId, long userId, String passwordPhc) {
        upsertPasswordCredentialAndRevoke(tenantId, userId, passwordPhc, false);
    }

    public void upsertPasswordCredentialAndRevoke(
            long tenantId, long userId, String passwordPhc, boolean requireReset) {
        sessionQueryRepository.upsertPasswordCredentialAndRevoke(tenantId, userId, passwordPhc, requireReset);
    }

    public record SessionPageResult(
            List<ActiveSession> items,
            long total,
            int page,
            int pageSize
    ) {}
}
