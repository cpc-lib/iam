package cc.ivera.iam.audit.infrastructure.forwarding;

import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;

/** Default forwarder while SIEM egress is disabled ({@code iam.audit.forwarding.mode=none}). */
public final class NoopAuditLogForwarder implements AuditLogForwarder {

    @Override
    public void forward(ForwardedAuditLog record) {
        // Intentionally empty: forwarding is disabled.
    }
}
