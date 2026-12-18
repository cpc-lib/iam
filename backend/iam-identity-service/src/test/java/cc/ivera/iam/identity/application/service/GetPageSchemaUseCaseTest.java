package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.PageOperationAuthorizationPort;
import cc.ivera.iam.identity.domain.model.navigation.PageOperation;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GetPageSchemaUseCaseTest {

    @Test
    void filtersOutUnauthorizedButtonsFailClosed() {
        Set<String> granted = Set.of("approval:submit", "approval:cancel");
        PageOperationAuthorizationPort authPort = (tenantId, subjectId, sessionId, res, op) ->
                granted.contains(res + ":" + op);

        GetPageSchemaUseCase useCase = new GetPageSchemaUseCase(null, authPort);
        PageSchema schema = useCase.getPageSchema("identity-leave-requests", 10001L, 20001L, 1L)
                .orElseThrow();

        List<String> opIds = schema.operations().stream().map(PageOperation::operationId).toList();
        assertEquals(List.of("approval:submit", "approval:cancel"), opIds);
    }

    @Test
    void hidesAllButtonsWhenSubjectContextIsMissing() {
        PageOperationAuthorizationPort alwaysAllow = (t, u, s, r, o) -> true;
        GetPageSchemaUseCase useCase = new GetPageSchemaUseCase(null, alwaysAllow);

        PageSchema schema = useCase.getPageSchema("identity-leave-requests", 10001L, null, null)
                .orElseThrow();

        assertTrue(schema.operations().isEmpty());
    }
}
