package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.PageOperationAuthorizationPort;
import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.domain.model.navigation.PageOperation;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;

import java.util.List;
import java.util.Optional;

public class GetPageSchemaUseCase {

    private final UiSchemaRepository uiSchemaRepository;
    private final PageOperationAuthorizationPort authorizationPort;

    public GetPageSchemaUseCase() {
        this(null, null);
    }

    public GetPageSchemaUseCase(UiSchemaRepository uiSchemaRepository) {
        this(uiSchemaRepository, null);
    }

    public GetPageSchemaUseCase(
            UiSchemaRepository uiSchemaRepository,
            PageOperationAuthorizationPort authorizationPort) {
        this.uiSchemaRepository = uiSchemaRepository;
        this.authorizationPort = authorizationPort;
    }

    public Optional<PageSchema> getPageSchema(String pageKey) {
        return getPageSchema(pageKey, null, null, null);
    }

    /**
     * Resolves page metadata and filters its {@code operations} strictly against the caller's
     * effective permissions when an authorization port is active (AGENTS.md §4.3 Fail-Closed).
     */
    public Optional<PageSchema> getPageSchema(
            String pageKey,
            Long tenantId,
            Long subjectId,
            Long sessionId) {
        if (pageKey == null || pageKey.isBlank()) {
            return Optional.empty();
        }
        Optional<PageSchema> raw = resolveRawSchema(pageKey);
        if (raw.isEmpty() || authorizationPort == null) {
            return raw;
        }
        PageSchema schema = raw.get();
        if (tenantId == null || tenantId <= 0 || subjectId == null || subjectId <= 0) {
            // Fail-Closed: without verified subject identity, expose zero write/action buttons
            return Optional.of(new PageSchema(
                    schema.pageKey(),
                    schema.title(),
                    schema.resourceType(),
                    List.of(),
                    schema.columns()));
        }
        long resolvedSessionId = sessionId != null ? sessionId : 0L;
        List<PageOperation> allowedOperations = schema.operations().stream()
                .filter(op -> isOperationAllowed(tenantId, subjectId, resolvedSessionId, op))
                .toList();
        return Optional.of(new PageSchema(
                schema.pageKey(),
                schema.title(),
                schema.resourceType(),
                allowedOperations,
                schema.columns()));
    }

    private Optional<PageSchema> resolveRawSchema(String pageKey) {
        if (uiSchemaRepository != null) {
            Optional<PageSchema> dbOverride = uiSchemaRepository.findPageSchema(pageKey);
            if (dbOverride.isPresent()) {
                return dbOverride;
            }
        }
        return PageSchemaCatalog.find(pageKey);
    }

    private boolean isOperationAllowed(
            long tenantId,
            long subjectId,
            long sessionId,
            PageOperation operation) {
        String opId = operation == null ? null : operation.operationId();
        if (opId == null || opId.isBlank()) {
            return false;
        }
        int sep = opId.indexOf(':');
        if (sep <= 0 || sep >= opId.length() - 1) {
            return false;
        }
        String resourceCode = opId.substring(0, sep).trim();
        String operationCode = opId.substring(sep + 1).trim();
        return authorizationPort.isAllowed(tenantId, subjectId, sessionId, resourceCode, operationCode);
    }
}
