package cc.ivera.iam.gateway.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the gateway routing table against silent omissions (DEF-148).
 *
 * <p>Every admin endpoint lives behind the gateway: if a service exposes a route the
 * gateway does not know about, the UI silently receives 404 while the service itself
 * looks healthy. The routing table is plain YAML, so nothing fails at build time when a
 * new endpoint family (for example a new Outbox consumer) is added without a
 * {@code Path=} predicate. This test pins the route ids and the paths that must stay
 * reachable.</p>
 */
class GatewayRouteCoverageTest {

    private static final Path GATEWAY_YML = Path.of("src/main/resources/application.yml");

    /** Route ids the UI depends on; dropping one breaks a whole admin module. */
    private static final List<String> REQUIRED_ROUTE_IDS = List.of(
            "iam-auth-login",
            "iam-auth-public",
            "iam-identity-bootstrap",
            "iam-auth",
            "iam-authorization-role-permissions",
            "iam-identity",
            "iam-organization",
            "iam-authorization",
            "iam-sharing",
            "iam-file",
            "iam-audit",
            "iam-job",
            "iam-workflow");

    /** Representative endpoints (including sub-paths) that must be routable. */
    private static final List<String> REQUIRED_PATHS = List.of(
            "/api/v1/auth/login",
            "/.well-known/jwks.json",
            "/admin/v1/tenants/bootstrap",
            "/admin/v1/sessions/9001/revoke",
            "/admin/v1/auth/outbox-events",
            "/admin/v1/auth/outbox-events/9001/replay",
            "/admin/v1/auth/outbox-events/9001/budget-grant",
            "/admin/v1/auth/outbox-events/9001/discard",
            "/admin/v1/sharing/outbox-events",
            "/admin/v1/sharing/outbox-events/9001/discard",
            "/admin/v1/audit/dead-letters",
            "/admin/v1/audit/dead-letters/9001/replay",
            "/admin/v1/navigation/page-schemas/system-dicts",
            "/admin/v1/dicts",
            "/admin/v1/teams/9001/members",
            "/admin/v1/data-scopes",
            "/admin/v1/field-policies",
            "/admin/v1/role-permissions/9001/data-scopes",
            "/admin/v1/workflow/models",
            "/admin/v1/jobs/9001/pause",
            "/api/v1/shares/9001",
            "/api/v1/files/9001");

    @Test
    void routingTableDeclaresEveryServiceRoute() throws IOException {
        List<String> lines = Files.readAllLines(GATEWAY_YML, StandardCharsets.UTF_8);
        List<String> missing = new ArrayList<>();
        for (String routeId : REQUIRED_ROUTE_IDS) {
            boolean present = lines.stream().anyMatch(line -> line.trim().equals("- id: " + routeId));
            if (!present) {
                missing.add(routeId);
            }
        }
        assertTrue(missing.isEmpty(), "gateway routes missing from application.yml: " + missing);
    }

    @Test
    void everyAdminEndpointFamilyIsCoveredByAPathPredicate() throws IOException {
        List<String> patterns = pathPatterns();
        assertFalse(patterns.isEmpty(), "no Path= predicate found in application.yml");

        List<String> uncovered = REQUIRED_PATHS.stream()
                .filter(path -> !isCovered(patterns, path))
                .toList();
        assertTrue(uncovered.isEmpty(),
                "gateway Path predicates do not cover: " + uncovered + " (declared: " + patterns + ")");
    }

    /**
     * Collects every comma separated entry of all {@code Path=} predicates, honouring the
     * multi-line YAML continuation used by the long route definitions.
     */
    private static List<String> pathPatterns() throws IOException {
        List<String> lines = Files.readAllLines(GATEWAY_YML, StandardCharsets.UTF_8);
        List<String> patterns = new ArrayList<>();
        boolean inPath = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("- Path=")) {
                inPath = true;
                addPatterns(patterns, line.substring("- Path=".length()));
                continue;
            }
            if (inPath) {
                boolean continuation = raw.startsWith("   ") && !line.startsWith("- ") && !line.isEmpty();
                if (continuation && !line.contains(":")) {
                    addPatterns(patterns, line);
                    continue;
                }
                inPath = false;
            }
        }
        return patterns;
    }

    private static void addPatterns(List<String> patterns, String value) {
        for (String candidate : value.split(",")) {
            String pattern = candidate.trim();
            if (!pattern.isEmpty()) {
                patterns.add(pattern);
            }
        }
    }

    private static boolean isCovered(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (pattern.equals(path)) {
                return true;
            }
            if (pattern.endsWith("/**") && path.startsWith(pattern.substring(0, pattern.length() - 3))) {
                return true;
            }
        }
        return false;
    }
}
