package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;

/**
 * SIEM egress for durably persisted audit rows (spec §14.2.7). Implementations
 * must never affect the persisted ledger: callers invoke this only after the
 * write transaction committed and swallow any runtime failure.
 */
public interface AuditLogForwarder {

    void forward(ForwardedAuditLog record);
}
