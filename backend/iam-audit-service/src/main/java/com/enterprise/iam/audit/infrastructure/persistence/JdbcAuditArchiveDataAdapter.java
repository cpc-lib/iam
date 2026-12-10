package com.enterprise.iam.audit.infrastructure.persistence;

import com.enterprise.iam.audit.application.port.out.AuditArchiveDataPort;
import com.enterprise.iam.audit.domain.model.AuditArchiveRow;
import com.enterprise.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Reads full audit rows (including provenance columns) for cold-archive export,
 * delegating to the XML mapper. Paging is expressed as limit + offset so the
 * use case can bound memory.
 */
public final class JdbcAuditArchiveDataAdapter implements AuditArchiveDataPort {

    private final AuditLogPersistenceMapper mapper;

    public JdbcAuditArchiveDataAdapter(AuditLogPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public List<AuditArchiveRow> fetchRows(long tenantId, Instant from, Instant to, int limit, long offset) {
        return mapper.selectExportRowsByRange(tenantId, from, to, limit, offset);
    }
}
