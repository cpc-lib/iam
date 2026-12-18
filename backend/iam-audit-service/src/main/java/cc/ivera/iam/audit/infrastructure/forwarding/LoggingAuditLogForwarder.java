package cc.ivera.iam.audit.infrastructure.forwarding;

import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

/** Emitting forwarder for diagnostics ({@code iam.audit.forwarding.mode=log}). */
public final class LoggingAuditLogForwarder implements AuditLogForwarder {

    private static final Logger log = LoggerFactory.getLogger(LoggingAuditLogForwarder.class);

    @Override
    public void forward(ForwardedAuditLog record) {
        Objects.requireNonNull(record, "record must not be null");
        log.info("audit log forwarded: id={}, tenantId={}, actorId={}, action={}, resourceType={},"
                        + " resourceId={}, createdAt={}, digest={}",
                record.id(),
                record.tenantId(),
                record.actorId(),
                record.action(),
                record.resourceType(),
                record.resourceId(),
                record.createdAt(),
                record.digest());
    }
}
