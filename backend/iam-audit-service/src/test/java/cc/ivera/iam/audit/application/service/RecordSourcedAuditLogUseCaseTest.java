package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.RecordSourcedAuditLogCommand;
import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.domain.model.AuditLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecordSourcedAuditLogUseCaseTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-10-04T12:30:00Z");

    private AuditLogRepository repository;
    private PositiveIdGenerator idGenerator;
    private AuditLogForwarder forwarder;
    private RecordSourcedAuditLogUseCase useCase;

    @BeforeEach
    void setUp() {
        repository = mock(AuditLogRepository.class);
        idGenerator = mock(PositiveIdGenerator.class);
        forwarder = mock(AuditLogForwarder.class);
        useCase = new RecordSourcedAuditLogUseCase(repository, idGenerator, forwarder);
        when(idGenerator.nextId()).thenReturn(501L);
    }

    @Test
    void preservesEventTimeAndReturnsRepositoryIdempotencyOutcome() {
        when(repository.saveIfSourceEventAbsent(any(), anyString(), anyLong()))
                .thenReturn(Optional.empty());

        boolean inserted = useCase.record(new RecordSourcedAuditLogCommand(
                "iam-auth-service", 9001L, 7L, 11L, "LOGIN_SUCCESS",
                "SESSION", 101L, "{}", null, OCCURRED_AT));

        assertThat(inserted).isFalse();
        ArgumentCaptor<AuditLog> auditLog = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).saveIfSourceEventAbsent(
                auditLog.capture(),
                eq("iam-auth-service"),
                eq(9001L));
        assertThat(auditLog.getValue().id()).isEqualTo(501L);
        assertThat(auditLog.getValue().createdAt()).isEqualTo(OCCURRED_AT);
        assertThat(auditLog.getValue().traceId()).isNull();
        verifyNoInteractions(forwarder);
    }

    @Test
    void forwardsPersistedRowWithItsChainDigest() {
        when(repository.saveIfSourceEventAbsent(any(), anyString(), anyLong()))
                .thenReturn(Optional.of("ab".repeat(32)));

        boolean inserted = useCase.record(new RecordSourcedAuditLogCommand(
                "iam-auth-service", 9001L, 7L, 11L, "LOGIN_SUCCESS",
                "SESSION", 101L, "{}", "trace-9", OCCURRED_AT));

        assertThat(inserted).isTrue();
        ArgumentCaptor<ForwardedAuditLog> forwarded = ArgumentCaptor.forClass(ForwardedAuditLog.class);
        verify(forwarder).forward(forwarded.capture());
        assertThat(forwarded.getValue().id()).isEqualTo(501L);
        assertThat(forwarded.getValue().tenantId()).isEqualTo(7L);
        assertThat(forwarded.getValue().traceId()).isEqualTo("trace-9");
        assertThat(forwarded.getValue().digest()).isEqualTo("ab".repeat(32));
    }

    @Test
    void forwardingFailureNeverEndangersThePersistedRow() {
        when(repository.saveIfSourceEventAbsent(any(), anyString(), anyLong()))
                .thenReturn(Optional.of("ab".repeat(32)));
        doThrow(new IllegalStateException("siem down")).when(forwarder).forward(any());

        boolean inserted = useCase.record(new RecordSourcedAuditLogCommand(
                "iam-auth-service", 9001L, 7L, 11L, "LOGIN_SUCCESS",
                "SESSION", 101L, "{}", null, OCCURRED_AT));

        assertThat(inserted).isTrue();
    }
}
