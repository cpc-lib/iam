package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;

public class EnableTenantUseCase {

    private final TenantRepository tenantRepository;
    private final AuditEventRecorder auditEventRecorder;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final Clock clock;

    public EnableTenantUseCase(
            TenantRepository tenantRepository,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.clock = Objects.requireNonNull(clock);
    }

    public void enableTenant(long tenantId) {
        enableTenant(tenantId, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void enableTenant(long tenantId, Long callerUserId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("租户不存在: " + tenantId));
        if (tenant.status() == TenantStatus.ACTIVE) {
            return;
        }
        tenantRepository.updateStatus(tenantId, TenantStatus.ACTIVE, tenant.version());
        if (callerUserId != null) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    callerUserId,
                    "ENABLE",
                    "TENANT",
                    tenantId,
                    null,
                    null,
                    null));
        }
        loginProjectionOutboxPort.appendTenantChanged(new TenantProjectionCommand(
                tenantId, tenant.tenantCode(), TenantStatus.ACTIVE.name()), clock.instant());
    }
}
