package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.AuditAnalyticsPort;
import cc.ivera.iam.audit.domain.model.AuditAnalyticsSummary;
import cc.ivera.iam.audit.domain.model.AuditBucketCount;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;

import cc.ivera.iam.audit.infrastructure.persistence.row.RiskCountRow;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class ConfigurableAuditAnalyticsAdapter implements AuditAnalyticsPort {

    private final AuditLogPersistenceMapper mapper;
    private final String configuredEngine;
    private final Clock clock;

    public ConfigurableAuditAnalyticsAdapter(
            AuditLogPersistenceMapper mapper,
            String configuredEngine,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper);
        this.configuredEngine = configuredEngine == null ? "relational" : configuredEngine;
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public AuditAnalyticsSummary computeSummary(long tenantId) {
        long totalEvents = mapper.countTotalByTenant(tenantId);
        List<AuditBucketCount> actionBuckets = mapper.countGroupByAction(tenantId);
        List<AuditBucketCount> resourceBuckets = mapper.countGroupByResourceType(tenantId);

        Map<String, Long> actionDistribution = new LinkedHashMap<>();
        long denyCount = 0L;
        long highRiskCount = 0L;

        for (AuditBucketCount bucket : actionBuckets) {
            actionDistribution.put(bucket.key(), bucket.count());
            String upper = bucket.key().toUpperCase(Locale.ROOT);
            if (upper.contains("FAIL") || upper.contains("DENY") || upper.contains("REJECT") || upper.contains("REVOKE")) {
                denyCount += bucket.count();
            }
            if (upper.contains("DELETE") || upper.contains("REVOKE") || upper.contains("PURGE")
                    || upper.contains("PRIVILEGE") || upper.contains("SOD") || upper.contains("FAIL")) {
                highRiskCount += bucket.count();
            }
        }
        RiskCountRow exactRiskCounts = mapper.countDenyAndHighRiskByTenant(tenantId);
        if (exactRiskCounts != null) {
            denyCount = exactRiskCounts.denyCount();
            highRiskCount = exactRiskCounts.highRiskCount();
        }
        long allowCount = Math.max(0L, totalEvents - denyCount);

        Map<String, Long> resourceDistribution = new LinkedHashMap<>();
        for (AuditBucketCount bucket : resourceBuckets) {
            resourceDistribution.put(bucket.key(), bucket.count());
        }

        return new AuditAnalyticsSummary(
                tenantId,
                totalEvents,
                allowCount,
                denyCount,
                highRiskCount,
                actionDistribution,
                resourceDistribution,
                actionBuckets,
                resourceBuckets,
                resolveOlapEngineLabel());
    }

    private String resolveOlapEngineLabel() {
        return "clickhouse".equalsIgnoreCase(configuredEngine) ? "CLICKHOUSE" : "RELATIONAL_OLAP";
    }
}
