package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.BindUserRoleCommand;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BindUserRoleUseCase} covering the unified audit
 * recording contract (spec §14.2.7): a GRANT/USER_ROLE audit fact is appended
 * within the write transaction whenever an operator is present.
 */
class BindUserRoleUseCaseTest {

    private static final long TENANT_ID = 2001L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T00:00:00Z"), ZoneOffset.UTC);

    private final UserRoleRepository userRoleRepository = Mockito.mock(UserRoleRepository.class);
    private final UserRepository userRepository = Mockito.mock(UserRepository.class);
    private final RoleRepository roleRepository = Mockito.mock(RoleRepository.class);
    private final PositiveIdGenerator idGenerator = Mockito.mock(PositiveIdGenerator.class);
    private final AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);

    private final BindUserRoleUseCase useCase = new BindUserRoleUseCase(
            userRoleRepository, userRepository, roleRepository, idGenerator, CLOCK,
            null, 10001L, auditEventRecorder);

    private void stubActiveUserAndRole() {
        User user = new User(777L, TENANT_ID, "bob", "Bob", null, null,
                UserStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        Role role = new Role(999L, TENANT_ID, "AUDITOR", "Auditor", null, 0,
                RoleStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        when(userRepository.findById(TENANT_ID, 777L)).thenReturn(Optional.of(user));
        when(roleRepository.findById(TENANT_ID, 999L)).thenReturn(Optional.of(role));
        when(userRoleRepository.findActive(TENANT_ID, 777L, 999L)).thenReturn(Optional.empty());
        when(idGenerator.nextId()).thenReturn(42L);
    }

    @Test
    void bindWithOperatorSavesBindingAndRecordsAuditEvent() {
        stubActiveUserAndRole();

        useCase.bind(new BindUserRoleCommand(TENANT_ID, 777L, 999L, 0L, "trace-1", 555L));

        verify(userRoleRepository).save(any(UserRole.class));
        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "GRANT",
                "USER_ROLE",
                999L,
                Map.of("userId", 777L, "roleId", 999L),
                null,
                null));
    }

    @Test
    void bindWithoutOperatorStillSavesButRecordsNoAuditEvent() {
        stubActiveUserAndRole();

        useCase.bind(new BindUserRoleCommand(TENANT_ID, 777L, 999L, 0L, "trace-2", null));

        verify(userRoleRepository).save(any(UserRole.class));
        verify(auditEventRecorder, never()).record(any(AuditEvent.class));
    }
}
