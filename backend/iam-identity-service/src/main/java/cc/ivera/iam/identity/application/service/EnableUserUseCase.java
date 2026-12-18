package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.EnableUserCommand;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class EnableUserUseCase {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final AuditEventRecorder auditEventRecorder;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final Clock clock;

    public EnableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public User enable(EnableUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        User existing = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalArgumentException("user not found"));

        if (existing.status() == UserStatus.ACTIVE) {
            return existing;
        }

        if (command.expectedVersion() > 0 && existing.version() != command.expectedVersion()) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: user version mismatch");
        }

        long targetVersion = (command.expectedVersion() > 0) ? command.expectedVersion() : existing.version();
        userRepository.updateStatus(command.tenantId(), command.userId(), UserStatus.ACTIVE, targetVersion);
        if (command.operatorId() != null) {
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    command.operatorId(),
                    "ENABLE",
                    "USER",
                    command.userId(),
                    null,
                    null,
                    null));
        }
        var tenant = tenantRepository.findById(command.tenantId())
                .orElseThrow(() -> new IllegalStateException("tenant not found for enabled user"));
        Instant occurredAt = clock.instant();
        for (var identity : userRepository.findIdentitiesByUser(command.tenantId(), command.userId())) {
            loginProjectionOutboxPort.appendIdentityChanged(new IdentityProjectionCommand(
                    identity.id(),
                    identity.tenantId(),
                    identity.userId(),
                    tenant.tenantCode(),
                    identity.identityType(),
                    identity.identityKey(),
                    UserStatus.ACTIVE.name(),
                    tenant.status().name(),
                    identity.status(),
                    false), occurredAt);
        }
        return userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalStateException("enabled user could not be reloaded"));
    }
}
