package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.application.query.AuditLogQuery;
import cc.ivera.iam.audit.domain.model.AuditLog;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class QueryAuditLogUseCaseTest {

    private final AtomicInteger capturedLimit = new AtomicInteger();
    private final AtomicReference<String> capturedTraceId = new AtomicReference<>();
    private final AuditLogRepository repository = new AuditLogRepository() {
        @Override
        public String save(AuditLog auditLog) {
            return null;
        }

        @Override
        public Optional<String> saveIfSourceEventAbsent(
                AuditLog auditLog, String sourceService, long sourceEventId) {
            return Optional.empty();
        }

        @Override
        public List<AuditLog> findByCriteria(
                long tenantId,
                Long actorId,
                String action,
                String traceId,
                Instant from,
                Instant to,
                int limit) {
            capturedLimit.set(limit);
            capturedTraceId.set(traceId);
            return List.of();
        }
    };

    @Test
    void clampsOversizedLimitToMaximum() {
        new QueryAuditLogUseCase(repository).query(
                new AuditLogQuery(10001L, null, null, null, null, null, 1_000_000));

        assertThat(capturedLimit.get()).isEqualTo(500);
    }

    @Test
    void keepsLimitWithinBound() {
        new QueryAuditLogUseCase(repository).query(
                new AuditLogQuery(10001L, null, null, null, null, null, 50));

        assertThat(capturedLimit.get()).isEqualTo(50);
    }

    @Test
    void forwardsTraceIdFilterToRepository() {
        new QueryAuditLogUseCase(repository).query(
                new AuditLogQuery(10001L, null, null, "trace-abc", null, null, 100));

        assertThat(capturedTraceId.get()).isEqualTo("trace-abc");
    }
}
