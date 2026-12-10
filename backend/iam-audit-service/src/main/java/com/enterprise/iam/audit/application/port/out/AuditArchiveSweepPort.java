package com.enterprise.iam.audit.application.port.out;

import java.time.Instant;
import java.util.List;

/**
 * Outbound port used by the scheduled cold-archive sweep to discover which
 * tenants still hold audit rows older than the retention cutoff.
 */
public interface AuditArchiveSweepPort {

    List<Long> tenantIdsWithRowsBefore(Instant cutoff);
}
