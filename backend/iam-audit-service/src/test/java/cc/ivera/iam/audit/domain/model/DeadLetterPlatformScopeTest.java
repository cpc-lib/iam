package cc.ivera.iam.audit.domain.model;

import cc.ivera.iam.audit.application.query.DeadLetterQuery;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DEF-153: the platform/operations sentinel tenant ({@code 0}) must be accepted consistently by
 * the domain model and the admin query, while business tenants remain strictly positive.
 */
class DeadLetterPlatformScopeTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");

    @Test
    void domainAcceptsPlatformSentinelTenant() {
        DeadLetterMessage message = message(DeadLetterMessage.SYSTEM_TENANT_ID);

        assertThat(message.tenantId()).isZero();
    }

    @Test
    void domainRejectsNegativeTenant() {
        assertThatThrownBy(() -> message(-1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("non-negative");
    }

    @Test
    void queryAcceptsPlatformSentinelTenant() {
        assertThat(new DeadLetterQuery(DeadLetterMessage.SYSTEM_TENANT_ID, null, null, 50).tenantId())
                .isZero();
    }

    @Test
    void queryRejectsNegativeTenant() {
        assertThatThrownBy(() -> new DeadLetterQuery(-1L, null, null, 50))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static DeadLetterMessage message(long tenantId) {
        return new DeadLetterMessage(
                9001L,
                tenantId,
                "iam.audit.auth-login.dlq",
                "event-1",
                null,
                null,
                null,
                "auth.login.succeeded",
                "{}",
                "{}",
                null,
                "boom",
                DeadLetterStatus.PENDING,
                0,
                null,
                NOW,
                NOW,
                null,
                null,
                0);
    }
}
