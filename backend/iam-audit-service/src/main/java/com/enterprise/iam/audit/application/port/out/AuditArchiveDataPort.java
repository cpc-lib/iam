package com.enterprise.iam.audit.application.port.out;

import com.enterprise.iam.audit.domain.model.AuditArchiveRow;

import java.time.Instant;
import java.util.List;

/**
 * Outbound port for streaming audit rows within a tenant/time window, paged by
 * offset so the export never materializes the whole window in memory at once.
 */
public interface AuditArchiveDataPort {

    List<AuditArchiveRow> fetchRows(
            long tenantId,
            Instant from,
            Instant to,
            int limit,
            long offset);
}
