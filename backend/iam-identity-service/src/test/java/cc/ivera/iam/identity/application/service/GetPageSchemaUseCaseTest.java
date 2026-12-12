package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.domain.model.navigation.PageOperation;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the page-metadata contract consumed by the admin UI (DEF-143 / DEF-146).
 *
 * <p>{@link PageOperation} carries two distinct identifiers: {@code controlId} is the DOM
 * control id ({@code btn-*}) while {@code operationId} is the permission code
 * ({@code resource:action}). The admin UI calls {@code hasOperation(...)} with an
 * operationId only, so emitting a control id as operationId silently hides every write
 * button. This test pins the shape so the drift cannot come back unnoticed.</p>
 */
class GetPageSchemaUseCaseTest {

    private static final Pattern OPERATION_ID = Pattern.compile("^[a-z][a-z0-9-]*:[a-z][a-z0-9-]*$");
    private static final Pattern CONTROL_ID = Pattern.compile("^btn-[a-z0-9-]+$");

    private static final Set<String> REQUIRED_PAGE_KEYS = Set.of(
            "system-dicts",
            "tenant-management",
            "system-sessions",
            "authz-data-scopes",
            "authz-field-policies",
            "organization-teams",
            "outbox-events",
            "mq-dead-letters");

    @Test
    void everyOperationExposesPermissionCodeAsOperationIdAndControlIdSeparately() throws Exception {
        Map<String, PageSchema> catalog = catalog();
        assertFalse(catalog.isEmpty(), "PAGE_CATALOG must not be empty");

        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, PageSchema> entry : catalog.entrySet()) {
            PageSchema schema = entry.getValue();
            assertEquals(entry.getKey(), schema.pageKey(), "pageKey must match the catalog key");
            for (PageOperation operation : schema.operations()) {
                if (operation.controlId() == null || !CONTROL_ID.matcher(operation.controlId()).matches()) {
                    violations.add(schema.pageKey() + " -> controlId=" + operation.controlId());
                }
                if (operation.operationId() == null || !OPERATION_ID.matcher(operation.operationId()).matches()) {
                    violations.add(schema.pageKey() + " -> operationId=" + operation.operationId());
                }
                if (operation.controlId() != null && operation.controlId().equals(operation.operationId())) {
                    violations.add(schema.pageKey() + " -> controlId equals operationId");
                }
            }
        }
        assertTrue(violations.isEmpty(), "page operations violate the controlId/operationId contract: " + violations);
    }

    @Test
    void catalogCoversPagesThatDriveServerSideOperationGates() throws Exception {
        Set<String> pageKeys = catalog().keySet();
        List<String> missing = REQUIRED_PAGE_KEYS.stream().filter(key -> !pageKeys.contains(key)).sorted().toList();
        assertTrue(missing.isEmpty(), "missing page schemas for gated pages: " + missing);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, PageSchema> catalog() throws Exception {
        Field field = PageSchemaCatalog.class.getDeclaredField("PAGE_CATALOG");
        field.setAccessible(true);
        return (Map<String, PageSchema>) field.get(null);
    }
}
