package cc.ivera.iam.authorization.application.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cross-module architectural & production security guardrail test:
 * 1. Verifies every {@code @RequirePermission(resource, operation)} declared in any backend
 *    microservice is seeded in {@link BootstrapTenantPermissionsUseCase#builtinCatalog()}.
 * 2. Verifies every service's {@code application-prod.yml} enforces Fail-Closed delegation,
 *    PEP authorization, internal-token (where applicable), and non-HTTP JWKS defaults.
 * 3. Verifies {@code deploy/docker-compose.yml} binds infrastructure ports to 127.0.0.1 and
 *    contains zero Fail-Open default credentials.
 */
class PermissionCatalogAndProdBaselineTest {

    private static final Pattern REQUIRE_PERMISSION_PATTERN = Pattern.compile(
            "@RequirePermission\\(\\s*resource\\s*=\\s*\"([^\"]+)\"\\s*,\\s*operation\\s*=\\s*\"([^\"]+)\"\\s*\\)");

    private static final List<String> ALL_BUSINESS_SERVICES = List.of(
            "iam-auth-service",
            "iam-identity-service",
            "iam-organization-service",
            "iam-authorization-service",
            "iam-sharing-service",
            "iam-file-service",
            "iam-audit-service",
            "iam-job-service",
            "iam-workflow-service");

    private static final List<String> INTERNAL_ENDPOINT_SERVICES = List.of(
            "iam-auth-service",
            "iam-identity-service",
            "iam-organization-service",
            "iam-authorization-service",
            "iam-sharing-service",
            "iam-file-service",
            "iam-audit-service",
            "iam-workflow-service");

    private static final List<String> IDEMPOTENT_SERVICES = List.of(
            "iam-auth-service",
            "iam-identity-service",
            "iam-organization-service",
            "iam-authorization-service",
            "iam-sharing-service",
            "iam-file-service",
            "iam-workflow-service");

    @Test
    void everyRequirePermissionAnnotationAcrossAllServicesExistsInBootstrapCatalog() throws IOException {
        Path backendRoot = resolveBackendRoot();
        Map<String, List<String>> catalog = BootstrapTenantPermissionsUseCase.builtinCatalog();

        Set<String> declaredPairs = new TreeSet<>();
        List<String> missingPairs = new ArrayList<>();

        for (String service : ALL_BUSINESS_SERVICES) {
            Path srcMain = backendRoot.resolve(service).resolve("src/main/java");
            assertThat(srcMain).exists();
            try (Stream<Path> walk = Files.walk(srcMain)) {
                List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
                for (Path file : javaFiles) {
                    String content = Files.readString(file, StandardCharsets.UTF_8);
                    Matcher matcher = REQUIRE_PERMISSION_PATTERN.matcher(content);
                    while (matcher.find()) {
                        String resource = matcher.group(1);
                        String operation = matcher.group(2);
                        String pair = resource + ":" + operation;
                        declaredPairs.add(pair);
                        List<String> catalogOps = catalog.get(resource);
                        if (catalogOps == null || !catalogOps.contains(operation)) {
                            missingPairs.add(pair + " (" + file.getFileName() + ")");
                        }
                    }
                }
            }
        }

        assertThat(declaredPairs)
                .as("Expected @RequirePermission annotations across backend services")
                .hasSizeGreaterThanOrEqualTo(115);
        assertThat(missingPairs)
                .as("All @RequirePermission pairs must be registered in BootstrapTenantPermissionsUseCase")
                .isEmpty();
    }

    @Test
    void platformDeadLetterPermissionsAreCatalogedButNotGrantedToTenantAdminByDefault() {
        assertThat(BootstrapTenantPermissionsUseCase.builtinCatalog().get("mq-dead-letter"))
                .contains("platform-read", "platform-replay", "platform-discard");
        assertThat(BootstrapTenantPermissionsUseCase.tenantAdminCatalog().get("mq-dead-letter"))
                .containsExactly("read", "replay", "discard")
                .doesNotContain("platform-read", "platform-replay", "platform-discard");
    }

    @Test
    void platformControlPlanePermissionsAreNotGrantedToTenantAdminByDefault() {
        // DEF-167: tenant lifecycle writes and scheduled-job management stay platform-only.
        assertThat(BootstrapTenantPermissionsUseCase.builtinCatalog().get("tenant"))
                .contains("update", "enable", "disable");
        assertThat(BootstrapTenantPermissionsUseCase.builtinCatalog().get("job"))
                .contains("read", "execute", "pause", "resume");
        assertThat(BootstrapTenantPermissionsUseCase.tenantAdminCatalog().get("tenant"))
                .containsExactly("read");
        assertThat(BootstrapTenantPermissionsUseCase.tenantAdminCatalog())
                .doesNotContainKey("job");
    }

    @Test
    void allProductionProfilesEnforceFailClosedSecurityDefaults() throws IOException {
        Path backendRoot = resolveBackendRoot();

        Path gatewayProd = backendRoot.resolve("iam-gateway/src/main/resources/application-prod.yml");
        assertThat(gatewayProd).exists();
        String gatewayYaml = Files.readString(gatewayProd, StandardCharsets.UTF_8);
        assertThat(gatewayYaml)
                .contains("access-authentication:")
                .contains("delegation:")
                .contains("enabled: true")
                .contains("jwks-allow-http: ${IAM_GATEWAY_ACCESS_AUTHENTICATION_JWKS_ALLOW_HTTP:false}")
                .doesNotContain("BEGIN PRIVATE KEY");

        for (String service : ALL_BUSINESS_SERVICES) {
            Path prodFile = backendRoot.resolve(service).resolve("src/main/resources/application-prod.yml");
            assertThat(prodFile).as(service + " application-prod.yml must exist").exists();
            String yaml = Files.readString(prodFile, StandardCharsets.UTF_8);

            assertThat(yaml)
                    .as(service + " prod profile must enable delegation & PEP authorization with Fail-Closed JWKS")
                    .contains("delegation:")
                    .contains("authorization:")
                    .contains("jwks-allow-http: ${IAM_DELEGATION_JWKS_ALLOW_HTTP:false}")
                    .doesNotContain("jwks-allow-http: true")
                    .doesNotContain("BEGIN PRIVATE KEY")
                    .doesNotContain("Admin@123456")
                    .doesNotContain("dev-internal-service-token");

            if (INTERNAL_ENDPOINT_SERVICES.contains(service)) {
                assertThat(yaml)
                        .as(service + " exposes /internal/** and must enable internal-token in prod")
                        .contains("internal-token:")
                        .contains("secret: ${IAM_INTERNAL_SERVICE_TOKEN:}");
            }
            if (IDEMPOTENT_SERVICES.contains(service)) {
                assertThat(yaml)
                        .as(service + " must configure distributed JDBC/Redis idempotency store in prod (DEF-077)")
                        .contains("store: ${IAM_IDEMPOTENCY_STORE:jdbc}");
            }
        }

        String authzProd = Files.readString(
                backendRoot.resolve("iam-authorization-service/src/main/resources/application-prod.yml"),
                StandardCharsets.UTF_8);
        assertThat(authzProd)
                .as("iam-authorization-service must enable RabbitMQ projection consumer in prod (DEF-076)")
                .contains("mq:")
                .contains("IAM_MQ_ENABLED:true");
    }

    @Test
    void dockerComposeBindsAllInfrastructurePortsToLoopbackWithoutWeakDefaults() throws IOException {
        Path repoRoot = resolveBackendRoot().getParent();
        Path infraCompose = repoRoot.resolve("deploy/docker-compose.yml");
        assertThat(infraCompose).exists();
        String yaml = Files.readString(infraCompose, StandardCharsets.UTF_8);

        assertThat(yaml)
                .contains("127.0.0.1:${RUSTFS_PORT:-9000}:9000")
                .contains("127.0.0.1:${RUSTFS_CONSOLE_PORT:-9001}:9001")
                .doesNotContain(":-root}")
                .doesNotContain(":-guest}")
                .doesNotContain(":-rustfsadmin}");
    }

    @Test
    void allServicesWireObservabilityAndGatewayNeverExposesActuatorExternally() throws IOException {
        Path backendRoot = resolveBackendRoot();
        List<String> allRuntimeModules = new ArrayList<>();
        allRuntimeModules.add("iam-gateway");
        allRuntimeModules.addAll(ALL_BUSINESS_SERVICES);

        for (String module : allRuntimeModules) {
            String pom = Files.readString(backendRoot.resolve(module).resolve("pom.xml"), StandardCharsets.UTF_8);
            assertThat(pom)
                    .as(module + " must include iam-common-observability")
                    .contains("<artifactId>iam-common-observability</artifactId>");

            String appYml = Files.readString(
                    backendRoot.resolve(module).resolve("src/main/resources/application.yml"),
                    StandardCharsets.UTF_8);
            assertThat(appYml)
                    .as(module + " must configure trace/tenant MDC log correlation and Fail-Closed actuator exposure")
                    .contains("include: ${IAM_ACTUATOR_EXPOSURE:health,info}")
                    .contains("trace=%X{traceId:-}");
        }

        String gatewayYml = Files.readString(
                backendRoot.resolve("iam-gateway/src/main/resources/application.yml"),
                StandardCharsets.UTF_8);
        assertThat(gatewayYml)
                .as("iam-gateway must never proxy /actuator/** externally")
                .doesNotContain("/actuator");
    }

    private static Path resolveBackendRoot() {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        for (int i = 0; i < 6 && dir != null; i++) {
            if (Files.exists(dir.resolve("iam-gateway/pom.xml"))) {
                return dir;
            }
            if (Files.exists(dir.resolve("backend/iam-gateway/pom.xml"))) {
                return dir.resolve("backend");
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("Could not locate backend root from " + System.getProperty("user.dir"));
    }
}
