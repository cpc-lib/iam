package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.RecordSourcedAuditLogCommand;
import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.domain.model.AuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Optional;

public final class RecordSourcedAuditLogUseCase {

    private static final Logger log = LoggerFactory.getLogger(RecordSourcedAuditLogUseCase.class);

    private final AuditLogRepository auditLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final AuditLogForwarder auditLogForwarder;

    public RecordSourcedAuditLogUseCase(
            AuditLogRepository auditLogRepository,
            PositiveIdGenerator idGenerator,
            AuditLogForwarder auditLogForwarder) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.auditLogForwarder = Objects.requireNonNull(auditLogForwarder);
    }

    public boolean record(RecordSourcedAuditLogCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        AuditLog auditLog = new AuditLog(
                idGenerator.nextId(),
                command.tenantId(),
                command.actorId(),
                command.action(),
                command.resourceType(),
                command.resourceId(),
                command.detail(),
                command.traceId(),
                command.occurredAt());
        Optional<String> digest = auditLogRepository.saveIfSourceEventAbsent(
                auditLog,
                command.sourceService(),
                command.sourceEventId());
        digest.ifPresent(value -> forward(auditLog, value));
        return digest.isPresent();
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
