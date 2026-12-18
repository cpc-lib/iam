package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.domain.model.AuditChainAnchor;
import cc.ivera.iam.audit.domain.model.AuditDigest;
import cc.ivera.iam.audit.domain.model.AuditLog;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcAuditLogRepositoryTest {

    private static final Instant CREATED_AT = Instant.parse("2026-10-04T12:30:00Z");

    private AuditLogPersistenceMapper mapper;
    private AuditChainPort chainPort;
    private JdbcAuditLogRepository repository;

    @BeforeEach
    void setUp() {
        mapper = mock(AuditLogPersistenceMapper.class);
        chainPort = mock(AuditChainPort.class);
        repository = new JdbcAuditLogRepository(mapper, chainPort);
    }

    @Test
    void saveComputesGenesisDigestAndAdvancesANewAnchor() {
        when(chainPort.lockAnchor(7L)).thenReturn(Optional.empty());
        when(mapper.insertAuditLogChained(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyString())).thenReturn(1);
        AuditLog auditLog = auditLog();

        String digest = repository.save(auditLog);

        String expected = AuditDigest.compute(AuditDigest.GENESIS, auditLog, null, null);
        assertThat(digest).isEqualTo(expected);
        verify(mapper).insertAuditLogChained(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{}", null, CREATED_AT, AuditDigest.GENESIS, expected);
        verify(chainPort).upsertAnchor(new AuditChainAnchor(7L, expected, 501L, 0L));
    }

    @Test
    void saveExtendsTheExistingTenantAnchor() {
        AuditChainAnchor anchor = new AuditChainAnchor(7L, "ab".repeat(32), 400L, 3L);
        when(chainPort.lockAnchor(7L)).thenReturn(Optional.of(anchor));
        when(mapper.insertAuditLogChained(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyString())).thenReturn(1);
        AuditLog auditLog = auditLog();

        String digest = repository.save(auditLog);

        String expected = AuditDigest.compute(anchor.lastDigest(), auditLog, null, null);
        assertThat(digest).isEqualTo(expected);
        verify(chainPort).upsertAnchor(new AuditChainAnchor(7L, expected, 501L, 3L));
    }

    @Test
    void sourcedSaveReportsDuplicateWithoutTouchingTheChain() {
        when(mapper.selectIdBySourceEvent("iam-auth-service", 9001L)).thenReturn(500L);

        assertThat(repository.saveIfSourceEventAbsent(auditLog(), "iam-auth-service", 9001L))
                .isEmpty();
        verify(chainPort, never()).lockAnchor(anyLong());
        verify(chainPort, never()).upsertAnchor(any());
        verify(mapper, never()).insertAuditLogChainedIfSourceEventAbsent(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyLong(), anyString(), anyString());
    }

    @Test
    void sourcedSaveChainsRowAndReturnsItsDigest() {
        when(mapper.selectIdBySourceEvent("iam-auth-service", 9001L)).thenReturn(null);
        when(chainPort.lockAnchor(7L)).thenReturn(Optional.empty());
        when(mapper.insertAuditLogChainedIfSourceEventAbsent(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyLong(), anyString(), anyString()))
                .thenReturn(1);
        AuditLog auditLog = auditLog();

        Optional<String> digest = repository.saveIfSourceEventAbsent(auditLog, "iam-auth-service", 9001L);

        String expected = AuditDigest.compute(AuditDigest.GENESIS, auditLog, "iam-auth-service", 9001L);
        assertThat(digest).contains(expected);
        verify(mapper).insertAuditLogChainedIfSourceEventAbsent(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{}", null, CREATED_AT, "iam-auth-service", 9001L, AuditDigest.GENESIS, expected);
        verify(chainPort).upsertAnchor(new AuditChainAnchor(7L, expected, 501L, 0L));
    }

    @Test
    void distinguishesSourceEventRedeliveryFromUnrelatedKeyCollision() {
        when(mapper.selectIdBySourceEvent("iam-auth-service", 9001L))
                .thenReturn(null, 500L);
        when(chainPort.lockAnchor(7L)).thenReturn(Optional.empty());
        when(mapper.insertAuditLogChainedIfSourceEventAbsent(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyLong(), anyString(), anyString()))
                .thenThrow(new DuplicateKeyException("duplicate"));

        assertThat(repository.saveIfSourceEventAbsent(auditLog(), "iam-auth-service", 9001L))
                .isEmpty();
        verify(chainPort, never()).upsertAnchor(any());
    }

    @Test
    void rethrowsKeyCollisionThatIsNotTheSourceEventUniqueKey() {
        when(mapper.selectIdBySourceEvent("iam-auth-service", 9001L)).thenReturn(null);
        when(chainPort.lockAnchor(7L)).thenReturn(Optional.empty());
        when(mapper.insertAuditLogChainedIfSourceEventAbsent(
                anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong(),
                any(), any(), any(), anyString(), anyLong(), anyString(), anyString()))
                .thenThrow(new DuplicateKeyException("primary key collision"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> repository.saveIfSourceEventAbsent(auditLog(), "iam-auth-service", 9001L))
                .isInstanceOf(DuplicateKeyException.class);
        verify(chainPort, never()).upsertAnchor(any());
    }

    private static AuditLog auditLog() {
        return new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{}", null, CREATED_AT);
    }
}
