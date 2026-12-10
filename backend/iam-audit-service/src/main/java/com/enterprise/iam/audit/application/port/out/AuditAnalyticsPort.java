package com.enterprise.iam.audit.application.port.out;

import com.enterprise.iam.audit.domain.model.AuditAnalyticsSummary;

public interface AuditAnalyticsPort {

    AuditAnalyticsSummary computeSummary(long tenantId);
}
