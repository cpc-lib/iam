package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditAnalyticsPort;
import cc.ivera.iam.audit.domain.model.AuditAnalyticsSummary;

import java.util.Objects;

public final class AuditAnalyticsUseCase {

    private final AuditAnalyticsPort analyticsPort;

    public AuditAnalyticsUseCase(AuditAnalyticsPort analyticsPort) {
        this.analyticsPort = Objects.requireNonNull(analyticsPort);
    }

    public AuditAnalyticsSummary summarize(long tenantId) {
        return analyticsPort.computeSummary(tenantId);
    }
}
