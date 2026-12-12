package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.RecordSourcedAuditLogCommand;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.domain.model.AuditLog;

import java.util.Objects;

public final class RecordSourcedAuditLogUseCase {

    private final AuditLogRepository auditLogRepository;
    private final PositiveIdGenerator idGenerator;

    public RecordSourcedAuditLogUseCase(
            AuditLogRepository auditLogRepository,
            PositiveIdGenerator idGenerator) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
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
                null,
                command.occurredAt());
        return auditLogRepository.saveIfSourceEventAbsent(
                auditLog,
                command.sourceService(),
                command.sourceEventId());
    }
}
