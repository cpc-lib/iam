package com.enterprise.iam.audit.application.service;

import com.enterprise.iam.audit.application.port.out.AuditLogRepository;
import com.enterprise.iam.audit.application.query.AuditLogQuery;
import com.enterprise.iam.audit.domain.model.AuditLog;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class QueryAuditLogUseCaseTest {

    private final AtomicInteger capturedLimit = new AtomicInteger();
    private final AuditLogRepository repository = new AuditLogRepository() {
        @Override
        public AuditLog save(AuditLog auditLog) {
            return auditLog;
        }

        @Override
        public boolean saveIfSourceEventAbsent(
                AuditLog auditLog, String sourceService, long sourceEventId) {
            return false;
        }

        @Override
        public List<AuditLog> findByCriteria(
                long tenantId,
                Long actorId,
                String action,
                Instant from,
                Instant to,
                int limit) {
            capturedLimit.set(limit);
            return List.of();
        }
    };

    @Test
    void clampsOversizedLimitToMaximum() {
        new QueryAuditLogUseCase(repository).query(
                new AuditLogQuery(10001L, null, null, null, null, 1_000_000));

        assertThat(capturedLimit.get()).isEqualTo(500);
    }

    @Test
    void keepsLimitWithinBound() {
        new QueryAuditLogUseCase(repository).query(
                new AuditLogQuery(10001L, null, null, null, null, 50));

        assertThat(capturedLimit.get()).isEqualTo(50);
    }
}
