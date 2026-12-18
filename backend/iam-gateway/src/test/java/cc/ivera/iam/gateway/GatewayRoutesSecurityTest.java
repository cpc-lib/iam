package cc.ivera.iam.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security guardrails on {@code iam-gateway} configuration (DEF-001).
 */
class GatewayRoutesSecurityTest {

    @Test
    void gatewayRoutesNeverExposeInternalEndpointsAndConfigureExplicitRouteAudiences() throws Exception {
        String yaml = new ClassPathResource("application.yml")
                .getContentAsString(StandardCharsets.UTF_8)
                .replace("\r\n", "\n");

        assertThat(yaml).doesNotContain("/internal/v1/");
        assertThat(yaml).doesNotContain("/api/v1/auth/bootstrap");
        assertThat(yaml).contains("id: iam-identity-bootstrap");
        assertThat(yaml).contains("id: iam-identity-public-invitations");
        assertThat(yaml).contains("Path=/api/v1/invitations/activate");
        assertThat(yaml).contains("id: iam-sharing-public-guest");
        assertThat(yaml).contains("Path=/api/v1/public/guest-shares/verify");
        assertThat(yaml).contains("/api/v1/notifications, /api/v1/notifications/**");
        assertThat(yaml).contains("/admin/v1/notifications, /admin/v1/notifications/**");
        assertThat(yaml).contains("connect-timeout:");
        assertThat(yaml).contains("response-timeout:");
        assertThat(yaml).doesNotContain("allowedOriginPatterns: \"*\"");
        assertThat(yaml).contains("iam-auth: iam-auth-service");
        assertThat(yaml).contains("/.well-known/openid-configuration");
        assertThat(yaml).contains("/scim/v2/ServiceProviderConfig");
        assertThat(yaml).contains("/api/v1/oauth2/token");
        assertThat(yaml).contains("/api/v1/oauth2/authorize");
        assertThat(yaml).contains("/admin/v1/auth/oidc");
        assertThat(yaml).contains("/admin/v1/auth/identity-providers");
        assertThat(yaml).contains("/api/v1/memberships");
        assertThat(yaml).contains("/admin/v1/offboarding-handover");
        assertThat(yaml).contains("/admin/v1/auth/api-keys");
        assertThat(yaml).contains("iam-authorization-role-permissions: iam-authorization-service");
        assertThat(yaml).contains("Path=/admin/v1/roles/permissions/catalog, /admin/v1/roles/*/permissions");
        assertThat(yaml.indexOf("id: iam-authorization-role-permissions"))
                .isGreaterThan(-1)
                .isLessThan(yaml.indexOf("id: iam-identity\n"));
        assertThat(yaml).contains("iam-identity: iam-identity-service");
        assertThat(yaml).contains("/admin/v1/platform, /admin/v1/platform/**");
        assertThat(yaml).contains("iam-organization: iam-organization-service");
        assertThat(yaml).contains("iam-authorization: iam-authorization-service");
        assertThat(yaml).contains("iam-sharing: iam-sharing-service");
        assertThat(yaml).contains("iam-file: iam-file-service");
        assertThat(yaml).contains("iam-audit: iam-audit-service");
        assertThat(yaml).contains("iam-job: iam-job-service");
        assertThat(yaml).contains("iam-workflow: iam-workflow-service");
    }

    @Test
    void prodProfileEnforcesFailClosedAuthenticationAndDelegation() throws Exception {
        String prodYaml = new ClassPathResource("application-prod.yml").getContentAsString(StandardCharsets.UTF_8);
        assertThat(prodYaml).contains("enabled: true");
        assertThat(prodYaml).contains("jwks-allow-http: ${IAM_GATEWAY_ACCESS_AUTHENTICATION_JWKS_ALLOW_HTTP:false}");
    }
}
