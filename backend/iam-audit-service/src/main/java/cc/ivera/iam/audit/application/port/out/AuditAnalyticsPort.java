package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditAnalyticsSummary;

public interface AuditAnalyticsPort {

    AuditAnalyticsSummary computeSummary(long tenantId);
}
