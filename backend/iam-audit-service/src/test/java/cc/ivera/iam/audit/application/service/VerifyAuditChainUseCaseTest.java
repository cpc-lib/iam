package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.model.AuditChainVerificationResult;
import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.domain.model.AuditChainRow;
import cc.ivera.iam.audit.domain.model.AuditDigest;
import cc.ivera.iam.audit.domain.model.AuditLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VerifyAuditChainUseCaseTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");

    private AuditChainPort chainPort;
    private VerifyAuditChainUseCase useCase;

    @BeforeEach
    void setUp() {
        chainPort = mock(AuditChainPort.class);
        useCase = new VerifyAuditChainUseCase(chainPort);
    }

    @Test
    void reportsConsistentWindow() {
        AuditChainRow first = chainedRow(9001L, AuditDigest.GENESIS, null, null);
        AuditChainRow second = chainedRow(9002L, first.digest(), "iam-auth-service", 77L);
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of(first, second));

        AuditChainVerificationResult result = useCase.verify(7L, 0L, 200);

        assertThat(result.consistent()).isTrue();
        assertThat(result.verifiedCount()).isEqualTo(2);
        assertThat(result.firstBrokenLogId()).isNull();
    }

    @Test
    void reportsEmptyWindowAsConsistent() {
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of());

        AuditChainVerificationResult result = useCase.verify(7L, 0L, 200);

        assertThat(result.consistent()).isTrue();
        assertThat(result.verifiedCount()).isZero();
        assertThat(result.firstBrokenLogId()).isNull();
    }

    @Test
    void reportsRowWhoseStoredDigestNoLongerRecomputes() {
        AuditChainRow first = chainedRow(9001L, AuditDigest.GENESIS, null, null);
        AuditChainRow tampered = new AuditChainRow(
                9002L, 7L, 11L, "user.login", "USER", 101L,
                "{}", null, CREATED_AT,
                "iam-auth-service", 77L,
                first.digest(), "f".repeat(64));
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of(first, tampered));

        AuditChainVerificationResult result = useCase.verify(7L, 0L, 200);

        assertThat(result.consistent()).isFalse();
        assertThat(result.verifiedCount()).isEqualTo(1);
        assertThat(result.firstBrokenLogId()).isEqualTo(9002L);
    }

    @Test
    void reportsRowWhosePrevDigestDoesNotMatchPreviousRowDigest() {
        AuditChainRow first = chainedRow(9001L, AuditDigest.GENESIS, null, null);
        // Internally consistent against its own (foreign) prev_digest, but detached
        // from the previous row's digest.
        String foreignPrev = "ab".repeat(32);
        AuditChainRow detached = chainedRow(9002L, foreignPrev, "iam-auth-service", 77L);
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of(first, detached));

        AuditChainVerificationResult result = useCase.verify(7L, 0L, 200);

        assertThat(result.consistent()).isFalse();
        assertThat(result.verifiedCount()).isEqualTo(1);
        assertThat(result.firstBrokenLogId()).isEqualTo(9002L);
    }

    @Test
    void acceptsWindowFirstRowPrevDigestAsGivenPrefix() {
        // Retention purging removed the earlier rows: the window starts mid-chain.
        String midChainPrev = "cd".repeat(32);
        AuditChainRow first = chainedRow(9005L, midChainPrev, null, null);
        AuditChainRow second = chainedRow(9006L, first.digest(), "iam-auth-service", 78L);
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of(first, second));

        AuditChainVerificationResult result = useCase.verify(7L, 9004L, 200);

        assertThat(result.consistent()).isTrue();
        assertThat(result.verifiedCount()).isEqualTo(2);
    }

    @Test
    void reportsLegacyUnchainedRowAsBroken() {
        AuditChainRow legacy = new AuditChainRow(
                9001L, 7L, 11L, "user.login", "USER", 101L,
                "{}", null, CREATED_AT, null, null, null, null);
        when(chainPort.chainWindow(eq(7L), anyLong(), anyInt())).thenReturn(List.of(legacy));

        AuditChainVerificationResult result = useCase.verify(7L, 0L, 200);

        assertThat(result.consistent()).isFalse();
        assertThat(result.verifiedCount()).isZero();
        assertThat(result.firstBrokenLogId()).isEqualTo(9001L);
    }

    @Test
    void clampsAfterIdAndLimitBeforeQueryingTheWindow() {
        when(chainPort.chainWindow(anyLong(), anyLong(), anyInt())).thenReturn(List.of());

        useCase.verify(7L, -5L, 5000);
        useCase.verify(7L, 42L, 0);

        ArgumentCaptor<Long> afterId = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Integer> limit = ArgumentCaptor.forClass(Integer.class);
        verify(chainPort, org.mockito.Mockito.times(2))
                .chainWindow(eq(7L), afterId.capture(), limit.capture());
        assertThat(afterId.getAllValues()).containsExactly(0L, 42L);
        assertThat(limit.getAllValues()).containsExactly(2000, 200);
    }

    private static AuditChainRow chainedRow(
            long id, String prevDigest, String sourceService, Long sourceEventId) {
        AuditLog log = new AuditLog(
                id, 7L, 11L, "user.login", "USER", 101L,
                "{}", null, CREATED_AT);
        String digest = AuditDigest.compute(prevDigest, log, sourceService, sourceEventId);
        return new AuditChainRow(
                id, 7L, 11L, "user.login", "USER", 101L,
                "{}", null, CREATED_AT,
                sourceService, sourceEventId,
                prevDigest, digest);
    }
}
