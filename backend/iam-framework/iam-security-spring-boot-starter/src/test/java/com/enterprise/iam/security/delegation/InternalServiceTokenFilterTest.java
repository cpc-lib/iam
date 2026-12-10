package com.enterprise.iam.security.delegation;

import com.enterprise.iam.security.autoconfigure.IamInternalTokenSecurityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security tests for {@link InternalServiceTokenFilter} and auto-configuration (DEF-019).
 */
class InternalServiceTokenFilterTest {

    private static final String SECRET = "prod-internal-service-secret-2026";

    @Test
    void rejectsMissingOrWrongInternalTokenWith401AndAllowsValidToken() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(
                SECRET,
                "X-IAM-Internal-Token",
                new PathPatternDelegationRequestMatcher(List.of("/internal/**")),
                req -> req.getHeader("X-Trace-Id"));

        MockHttpServletRequest missingReq = new MockHttpServletRequest("POST", "/internal/v1/auth/sessions/revoke-user");
        missingReq.addHeader("X-Trace-Id", "trace-12345678");
        MockHttpServletResponse missingResp = new MockHttpServletResponse();
        MockFilterChain missingChain = new MockFilterChain();
        filter.doFilter(missingReq, missingResp, missingChain);

        assertThat(missingResp.getStatus()).isEqualTo(401);
        assertThat(missingResp.getContentAsString()).contains("IAM_INTERNAL_AUTH_REQUIRED");
        assertThat(missingChain.getRequest()).isNull();

        MockHttpServletRequest wrongReq = new MockHttpServletRequest("POST", "/internal/v1/auth/sessions/revoke-user");
        wrongReq.addHeader("X-IAM-Internal-Token", "wrong-secret-value-12345");
        MockHttpServletResponse wrongResp = new MockHttpServletResponse();
        MockFilterChain wrongChain = new MockFilterChain();
        filter.doFilter(wrongReq, wrongResp, wrongChain);

        assertThat(wrongResp.getStatus()).isEqualTo(401);
        assertThat(wrongChain.getRequest()).isNull();

        MockHttpServletRequest validReq = new MockHttpServletRequest("POST", "/internal/v1/auth/sessions/revoke-user");
        validReq.addHeader("X-IAM-Internal-Token", SECRET);
        MockHttpServletResponse validResp = new MockHttpServletResponse();
        MockFilterChain validChain = new MockFilterChain();
        filter.doFilter(validReq, validResp, validChain);

        assertThat(validChain.getRequest()).isSameAs(validReq);
        assertThat(validResp.getStatus()).isEqualTo(200);
    }

    @Test
    void doesNotBlockNonInternalPaths() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(
                SECRET,
                "X-IAM-Internal-Token",
                new PathPatternDelegationRequestMatcher(List.of("/internal/**")),
                req -> req.getHeader("X-Trace-Id"));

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
                        "iam.security.internal-token.secret=" + SECRET)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasBean("iamInternalServiceTokenFilterRegistration");
                });
    }
}
