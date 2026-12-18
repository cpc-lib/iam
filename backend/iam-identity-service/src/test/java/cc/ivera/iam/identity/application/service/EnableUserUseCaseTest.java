package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.EnableUserCommand;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserIdentity;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EnableUserUseCase} covering the unified audit
 * recording contract (spec §14.2.7): an ENABLE/USER audit fact is appended
 * within the write transaction whenever an operator is present.
 */
class EnableUserUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    private final UserRepository userRepository = Mockito.mock(UserRepository.class);
    private final TenantRepository tenantRepository = Mockito.mock(TenantRepository.class);
    private final AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
    private final LoginProjectionOutboxPort loginProjectionOutboxPort =
            Mockito.mock(LoginProjectionOutboxPort.class);

    private final EnableUserUseCase useCase = new EnableUserUseCase(
            userRepository,
            tenantRepository,
            auditEventRecorder,
            loginProjectionOutboxPort,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private User disabledUser() {
        return new User(777L, 2001L, "bob", "Bob", null, null,
                UserStatus.DISABLED, 2L, NOW, NOW);
    }

    @Test
    void enableWithOperatorActivatesUserAndRecordsAuditEvent() {
        when(userRepository.findById(2001L, 777L)).thenReturn(Optional.of(disabledUser()));
        givenActiveTenant();
        when(userRepository.findIdentitiesByUser(2001L, 777L)).thenReturn(List.of(
                new UserIdentity(888L, 2001L, 777L, "USERNAME", "bob", "ACTIVE")));

        useCase.enable(new EnableUserCommand(2001L, 777L, 0L, null, "trace-1", 555L));

        verify(userRepository).updateStatus(eq(2001L), eq(777L), eq(UserStatus.ACTIVE), anyLong());
        verify(auditEventRecorder).record(new AuditEvent(
                2001L,
                555L,
                "ENABLE",
                "USER",
                777L,
                null,
                null,
                null));
        verify(loginProjectionOutboxPort).appendIdentityChanged(new IdentityProjectionCommand(
                888L,
                2001L,
                777L,
                "acme",
                "USERNAME",
                "bob",
                "ACTIVE",
                "ACTIVE",
                "ACTIVE",
                false), NOW);
    }

    @Test
    void enableWithoutOperatorStillActivatesButRecordsNoAuditEvent() {
        when(userRepository.findById(2001L, 777L)).thenReturn(Optional.of(disabledUser()));
        givenActiveTenant();

        useCase.enable(new EnableUserCommand(2001L, 777L, 0L, null, "trace-2", null));

        verify(userRepository).updateStatus(eq(2001L), eq(777L), eq(UserStatus.ACTIVE), anyLong());
        verify(auditEventRecorder, never()).record(any(AuditEvent.class));
    }

    private void givenActiveTenant() {
        when(tenantRepository.findById(2001L)).thenReturn(Optional.of(new Tenant(
                2001L, "acme", "Acme", TenantStatus.ACTIVE, 1L, NOW, NOW)));
    }
}
