package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.RecordAuditLogCommand;
import cc.ivera.iam.audit.application.model.RecordAuditLogResult;
import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.domain.model.AuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public final class RecordAuditLogUseCase {

    private static final Logger log = LoggerFactory.getLogger(RecordAuditLogUseCase.class);

    private final AuditLogRepository auditLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditLogForwarder auditLogForwarder;

    public RecordAuditLogUseCase(
            AuditLogRepository auditLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditLogForwarder auditLogForwarder) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditLogForwarder = Objects.requireNonNull(auditLogForwarder);
    }

    public RecordAuditLogResult record(RecordAuditLogCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant now = clock.instant();
        long id = idGenerator.nextId();
        AuditLog auditLog = new AuditLog(
                id,
                command.tenantId(),
                command.actorId(),
                command.action(),
                command.resourceType(),
                command.resourceId(),
                command.detail(),
                command.traceId(),
                now);
        String digest = auditLogRepository.save(auditLog);
        forward(auditLog, digest);
        return new RecordAuditLogResult(
                auditLog.id(),
                auditLog.tenantId(),
                auditLog.actorId(),
                auditLog.action());
    }

    private void forward(AuditLog auditLog, String digest) {
        try {
            auditLogForwarder.forward(new ForwardedAuditLog(
                    auditLog.id(),
                    auditLog.tenantId(),
                    auditLog.actorId(),
                    auditLog.action(),
                    auditLog.resourceType(),
                    auditLog.resourceId(),
                    auditLog.detail(),
                    auditLog.traceId(),
                    auditLog.createdAt(),
                    digest));
        } catch (RuntimeException e) {
            log.warn("audit log forwarding failed for log {}: {}", auditLog.id(), e.getMessage());
        }
    }
}
