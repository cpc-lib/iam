package com.enterprise.iam.audit.infrastructure.persistence;

import com.enterprise.iam.audit.application.port.out.AuditArchiveSweepPort;
import com.enterprise.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Resolves tenants with expired audit rows via the XML mapper.
 */
public final class JdbcAuditArchiveSweepAdapter implements AuditArchiveSweepPort {

    private final AuditLogPersistenceMapper mapper;

    public JdbcAuditArchiveSweepAdapter(AuditLogPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public List<Long> tenantIdsWithRowsBefore(Instant cutoff) {
        return mapper.selectDistinctTenantIdsWithRowsBefore(cutoff);
    }
}
