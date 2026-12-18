package cc.ivera.iam.security.delegation;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import cc.ivera.iam.security.autoconfigure.IamInternalTokenSecurityAutoConfiguration;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Security tests for scoped internal service authentication and tenant authorization (DEF-019 / DEF-164). */
class InternalServiceTokenFilterTest {

    private static final String SECRET = "prod-internal-service-secret-2026";
    private static final String TENANT_BODY = "{\"tenantId\":20001,\"userId\":30001}";

    private final InternalServiceTokenCodec codec = new InternalServiceTokenCodec(SECRET);

    @Test
    void rejectsMissingWrongOrMasterTokenAndAllowsValidScopedToken() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of("iam-identity-service", List.of("20001")));

        MockHttpServletRequest missingReq = internalRequest(TENANT_BODY);
        MockHttpServletResponse missingResp = new MockHttpServletResponse();
        MockFilterChain missingChain = new MockFilterChain();
        filter.doFilter(missingReq, missingResp, missingChain);

        assertThat(missingResp.getStatus()).isEqualTo(401);
        assertThat(missingResp.getContentAsString()).contains("IAM_INTERNAL_AUTH_REQUIRED");
        assertThat(missingChain.getRequest()).isNull();

        MockHttpServletRequest wrongReq = internalRequest(TENANT_BODY);
        wrongReq.addHeader("X-IAM-Internal-Token", "wrong-secret-value-12345");
        MockHttpServletResponse wrongResp = new MockHttpServletResponse();
        filter.doFilter(wrongReq, wrongResp, new MockFilterChain());
        assertThat(wrongResp.getStatus()).isEqualTo(401);

        MockHttpServletRequest masterReq = internalRequest(TENANT_BODY);
        masterReq.addHeader("X-IAM-Internal-Token", SECRET);
        MockHttpServletResponse masterResp = new MockHttpServletResponse();
        filter.doFilter(masterReq, masterResp, new MockFilterChain());
        assertThat(masterResp.getStatus()).isEqualTo(401);

        MockHttpServletRequest validReq = internalRequest(TENANT_BODY);
        validReq.addHeader("X-IAM-Internal-Token", codec.issue("iam-identity-service", 20001L));
        MockHttpServletResponse validResp = new MockHttpServletResponse();
        MockFilterChain validChain = new MockFilterChain();
        filter.doFilter(validReq, validResp, validChain);

        assertThat(validChain.getRequest()).isNotNull();
        assertThat(validReq.getAttribute(InternalServiceTokenFilter.AUTHENTICATED_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
        assertThat(validReq.getAttribute(InternalServiceTokenFilter.SERVICE_ATTRIBUTE))
                .isEqualTo("iam-identity-service");
        assertThat(validReq.getAttribute(InternalServiceTokenFilter.TENANT_ID_ATTRIBUTE))
                .isEqualTo(20001L);
        assertThat(validResp.getStatus()).isEqualTo(200);
        assertThat(validChain.getRequest().getInputStream().readAllBytes())
                .isEqualTo(TENANT_BODY.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rejectsUnregisteredServiceAndTenantOutsideCallerScope() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of("iam-identity-service", List.of("20001")));

        MockHttpServletRequest otherService = internalRequest(TENANT_BODY);
        otherService.addHeader("X-IAM-Internal-Token", codec.issue("iam-workflow-service", 20001L));
        MockHttpServletResponse otherServiceResp = new MockHttpServletResponse();
        filter.doFilter(otherService, otherServiceResp, new MockFilterChain());
        assertThat(otherServiceResp.getStatus()).isEqualTo(403);
        assertThat(otherServiceResp.getContentAsString()).contains("IAM_INTERNAL_SCOPE_DENIED");

        String otherTenantBody = TENANT_BODY.replace("20001", "20002");
        MockHttpServletRequest otherTenant = internalRequest(otherTenantBody);
        otherTenant.addHeader("X-IAM-Internal-Token", codec.issue("iam-identity-service", 20002L));
        MockHttpServletResponse otherTenantResp = new MockHttpServletResponse();
        filter.doFilter(otherTenant, otherTenantResp, new MockFilterChain());
        assertThat(otherTenantResp.getStatus()).isEqualTo(403);
        assertThat(otherTenantResp.getContentAsString()).contains("IAM_INTERNAL_SCOPE_DENIED");
    }

    @Test
    void rejectsTokenTenantDifferentFromActualRequestTenant() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of("iam-identity-service", List.of("*")));
        MockHttpServletRequest request = internalRequest(TENANT_BODY.replace("20001", "20002"));
        request.addHeader("X-IAM-Internal-Token", codec.issue("iam-identity-service", 20001L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("IAM_INTERNAL_SCOPE_DENIED");
    }

    @Test
    void permitsPlatformScopeOnlyOnRegisteredGlobalReconciliationPath() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of("iam-job-service", List.of("0")));
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/v1/auth/sessions/reconcile-orphans");
        request.addHeader("X-Trace-Id", "trace-platform-1234");
        request.addHeader("X-IAM-Internal-Token", codec.issue("iam-job-service", 0L));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(request.getAttribute(InternalServiceTokenFilter.TENANT_ID_ATTRIBUTE)).isEqualTo(0L);
    }

    @Test
    void logsAllowedAndDeniedAttemptsWithoutLoggingCredentials() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of("iam-identity-service", List.of("20001")));
        ch.qos.logback.classic.Logger logger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(InternalServiceTokenFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            MockHttpServletRequest allowed = internalRequest(TENANT_BODY);
            allowed.addHeader("X-IAM-Internal-Token", codec.issue("iam-identity-service", 20001L));
            filter.doFilter(allowed, new MockHttpServletResponse(), new MockFilterChain());

            MockHttpServletRequest denied = internalRequest(TENANT_BODY.replace("20001", "20002"));
            denied.addHeader("X-IAM-Internal-Token", codec.issue("iam-identity-service", 20002L));
            filter.doFilter(denied, new MockHttpServletResponse(), new MockFilterChain());
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("service=iam-identity-service", "tenantId=20001",
                        "path=/internal/v1/auth/sessions/revoke-user", "traceId=trace-12345678"));
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("tenantId=20002", "requestedTenantId=20002", "reason=tenant-not-allowed"));
        assertThat(appender.list).noneSatisfy(event -> assertThat(event.getFormattedMessage()).contains(SECRET));
    }

    @Test
    void doesNotBlockNonInternalPaths() throws Exception {
        InternalServiceTokenFilter filter = filter(Map.of());
        MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/api/v1/approvals");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(publicReq, resp, chain);

        assertThat(chain.getRequest()).isSameAs(publicReq);
    }

    @Test
    void autoConfigurationFailsFastWhenEnabledWithoutSecretAndWiresWhenValid() {
        WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(IamInternalTokenSecurityAutoConfiguration.class));

        runner.withPropertyValues("iam.security.internal-token.enabled=true")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "iam.security.internal-token.enabled=true",
                        "iam.security.internal-token.secret=" + SECRET,
                        "iam.security.internal-token.allowed-callers.iam-identity-service[0]=20001")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasBean("iamInternalServiceTokenFilterRegistration");
                });
    }

    private InternalServiceTokenFilter filter(Map<String, List<String>> allowedCallers) {
        return new InternalServiceTokenFilter(
                SECRET,
                "X-IAM-Internal-Token",
                new PathPatternDelegationRequestMatcher(List.of("/internal/**")),
                allowedCallers,
                req -> req.getHeader("X-Trace-Id"));
    }

    private static MockHttpServletRequest internalRequest(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/v1/auth/sessions/revoke-user");
        request.addHeader("X-Trace-Id", "trace-12345678");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }
}
