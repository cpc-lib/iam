package com.enterprise.iam.audit.application.command;

import java.time.Instant;
import java.util.Objects;

/**
 * Inbound command for triggering an audit cold-archive export over a tenant's
 * [from, to) created_at window.
 */
public record AuditArchiveExportCommand(
        long tenantId,
        Instant from,
        Instant to) {

    public AuditArchiveExportCommand {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        Objects.requireNonNull(from, "from must not be null");
        Objects.requireNonNull(to, "to must not be null");
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
    }
}
