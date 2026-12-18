package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link UnbindUserRoleUseCase} covering the unified audit
 * recording contract (spec §14.2.7): a REVOKE/USER_ROLE audit fact is appended
 * within the write transaction whenever an operator is present.
 */
class UnbindUserRoleUseCaseTest {

    private final UserRoleRepository userRoleRepository = Mockito.mock(UserRoleRepository.class);
    private final UserRepository userRepository = Mockito.mock(UserRepository.class);
    private final RoleRepository roleRepository = Mockito.mock(RoleRepository.class);
    private final AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);

    private final UnbindUserRoleUseCase useCase = new UnbindUserRoleUseCase(
            userRoleRepository, userRepository, roleRepository, auditEventRecorder);

    @Test
    void unbindWithOperatorRevokesBindingAndRecordsAuditEvent() {
        useCase.unbind(2001L, 555L, 777L, 999L);

        verify(userRoleRepository).revoke(2001L, 777L, 999L);
        verify(auditEventRecorder).record(new AuditEvent(
                2001L,
                555L,
                "REVOKE",
                "USER_ROLE",
                999L,
                Map.of("userId", 777L, "roleId", 999L),
                null,
                null));
    }

    @Test
    void unbindWithoutOperatorStillRevokesButRecordsNoAuditEvent() {
        useCase.unbind(2001L, 777L, 999L);

        verify(userRoleRepository).revoke(2001L, 777L, 999L);
        verify(auditEventRecorder, never()).record(any(AuditEvent.class));
    }
}
