package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;

public class DisableTenantUseCase {

    private final TenantRepository tenantRepository;
    private final UserSessionRevocationPort sessionRevocationPort;
    private final long rootTenantId;
    private final AuditEventRecorder auditEventRecorder;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final Clock clock;

    public DisableTenantUseCase(
            TenantRepository tenantRepository,
            UserSessionRevocationPort sessionRevocationPort,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.sessionRevocationPort = sessionRevocationPort;
        if (rootTenantId <= 0) {
            throw new IllegalArgumentException("rootTenantId must be positive");
        }
        this.rootTenantId = rootTenantId;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.clock = Objects.requireNonNull(clock);
    }

    public void disableTenant(long tenantId) {
        disableTenant(tenantId, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void disableTenant(long tenantId, Long callerUserId) {
        if (tenantId == rootTenantId) {
            throw new IllegalArgumentException("系统运营平台为核心根租户，不可禁用");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("租户不存在: " + tenantId));
        if (tenant.status() != TenantStatus.DISABLED) {
            // updateStatus writes the DISABLED transition and the PENDING revocation intent in
            // one statement, so a crash can never leave a disabled tenant without a retry flag.
            tenantRepository.updateStatus(tenantId, TenantStatus.DISABLED, tenant.version());
            if (callerUserId != null) {
                auditEventRecorder.record(new AuditEvent(
                        tenantId,
                        callerUserId,
                        "DISABLE",
                        "TENANT",
                        tenantId,
                        null,
                        null,
                        null));
            }
            loginProjectionOutboxPort.appendTenantChanged(new TenantProjectionCommand(
                    tenantId, tenant.tenantCode(), TenantStatus.DISABLED.name()), clock.instant());
        }
        if (sessionRevocationPort == null) {
            return;
        }
        // DEF-155: re-entrant. A previously failed revocation stays PENDING, so repeating the
        // disable operation retries it instead of short-circuiting on "already disabled".
        if (!tenantRepository.isSessionRevocationPending(tenantId)) {
            return;
        }
        sessionRevocationPort.revokeTenantSessions(tenantId);
        tenantRepository.markSessionRevocationCompleted(tenantId);
    }
}
