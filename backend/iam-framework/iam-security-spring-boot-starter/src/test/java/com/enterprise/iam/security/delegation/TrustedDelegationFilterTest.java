package com.enterprise.iam.security.delegation;

import com.enterprise.iam.common.security.delegation.DelegationTokenDecoder;
import com.enterprise.iam.common.security.delegation.DelegationValidationFailure;
import com.enterprise.iam.common.security.delegation.DelegationValidationResult;
import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrustedDelegationFilterTest {

    @Test
    void rejectsMissingOrInvalidDelegationWithoutLeakingValidationReason() throws Exception {
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.invalid(
                DelegationValidationFailure.INVALID_SIGNATURE));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/resource");
        request.addHeader("X-Request-Id", "request-0001");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString()).contains("IAM_AUTHENTICATION_REQUIRED");
        assertThat(response.getContentAsString()).contains("request-0001");
        assertThat(response.getContentAsString()).doesNotContain("INVALID_SIGNATURE");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void publishesTrustedContextOnlyAfterDecoderSuccess() throws Exception {
        TrustedRequestContext context = new TrustedRequestContext(
                10, 20, 30, "token-0001", "request-0001", Instant.parse("2026-08-12T12:00:30Z"));
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.valid(context));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/v1/resource");
        request.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(request.getAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE))
                .isEqualTo(context);
    }

    @Test
    void reportsKeyResolutionOutageAsGenericServiceUnavailable() throws Exception {
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.invalid(
                DelegationValidationFailure.KEY_RESOLUTION_UNAVAILABLE));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/resource");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString())
                .contains("IAM_AUTHENTICATION_DEPENDENCY_UNAVAILABLE")
                .doesNotContain("KEY_RESOLUTION_UNAVAILABLE");
    }

    @Test
    void doesNotRequireDelegationForExplicitlyUnprotectedPath() throws Exception {
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.invalid(
                DelegationValidationFailure.MISSING_TOKEN));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void rejectsConflictingTenantHeaderOrQueryParamWith403() throws Exception {
        TrustedRequestContext context = new TrustedRequestContext(
                10, 20, 30, "token-0001", "request-0001", Instant.parse("2026-08-12T12:00:30Z"));
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.valid(context));

        MockHttpServletRequest spoofHeaderReq = new MockHttpServletRequest("GET", "/internal/v1/resource");
        spoofHeaderReq.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        spoofHeaderReq.addHeader("X-Tenant-Id", "999");
        MockHttpServletResponse spoofHeaderResp = new MockHttpServletResponse();
        MockFilterChain spoofHeaderChain = new MockFilterChain();
        filter.doFilter(spoofHeaderReq, spoofHeaderResp, spoofHeaderChain);

        assertThat(spoofHeaderResp.getStatus()).isEqualTo(403);
        assertThat(spoofHeaderResp.getContentAsString()).contains("IAM_TENANT_CONTEXT_MISMATCH");
        assertThat(spoofHeaderChain.getRequest()).isNull();

        MockHttpServletRequest spoofParamReq = new MockHttpServletRequest("GET", "/internal/v1/resource");
        spoofParamReq.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        spoofParamReq.setParameter("tenantId", "999");
        MockHttpServletResponse spoofParamResp = new MockHttpServletResponse();
        MockFilterChain spoofParamChain = new MockFilterChain();
        filter.doFilter(spoofParamReq, spoofParamResp, spoofParamChain);

        assertThat(spoofParamResp.getStatus()).isEqualTo(403);
        assertThat(spoofParamResp.getContentAsString()).contains("IAM_TENANT_CONTEXT_MISMATCH");
        assertThat(spoofParamChain.getRequest()).isNull();
    }

    @Test
    void rejectsConflictingUserIdentityHeaderWith403AndAllowsMatchingHeaders() throws Exception {
        TrustedRequestContext context = new TrustedRequestContext(
                10, 20, 30, "token-0001", "request-0001", Instant.parse("2026-08-12T12:00:30Z"));
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.valid(context));

        MockHttpServletRequest spoofUserReq = new MockHttpServletRequest("POST", "/internal/v1/resource");
        spoofUserReq.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        spoofUserReq.addHeader("X-Tenant-Id", "10");
        spoofUserReq.addHeader("X-User-Id", "888");
        MockHttpServletResponse spoofUserResp = new MockHttpServletResponse();
        MockFilterChain spoofUserChain = new MockFilterChain();
        filter.doFilter(spoofUserReq, spoofUserResp, spoofUserChain);

        assertThat(spoofUserResp.getStatus()).isEqualTo(403);
        assertThat(spoofUserResp.getContentAsString()).contains("IAM_SUBJECT_CONTEXT_MISMATCH");
        assertThat(spoofUserChain.getRequest()).isNull();

        MockHttpServletRequest validReq = new MockHttpServletRequest("POST", "/internal/v1/resource");
        validReq.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        validReq.addHeader("X-Tenant-Id", "10");
        validReq.setParameter("tenantId", "10");
        validReq.addHeader("X-User-Id", "20");
        MockHttpServletResponse validResp = new MockHttpServletResponse();
        MockFilterChain validChain = new MockFilterChain();
        filter.doFilter(validReq, validResp, validChain);

        assertThat(validChain.getRequest()).isSameAs(validReq);
        assertThat(validReq.getAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE)).isEqualTo(context);
    }

    @Test
    void rejectsConflictingSessionIdHeaderWith403() throws Exception {
        TrustedRequestContext context = new TrustedRequestContext(
                10, 20, 30, "token-0001", "request-0001", Instant.parse("2026-08-12T12:00:30Z"));
        TrustedDelegationFilter filter = filter(token -> DelegationValidationResult.valid(context));

        MockHttpServletRequest spoofSessionReq = new MockHttpServletRequest("POST", "/internal/v1/resource");
        spoofSessionReq.addHeader(TrustedDelegationFilter.DELEGATION_HEADER, "signed-token");
        spoofSessionReq.addHeader("X-Tenant-Id", "10");
        spoofSessionReq.addHeader("X-User-Id", "20");
        spoofSessionReq.addHeader("X-Session-Id", "99999");
        MockHttpServletResponse spoofResp = new MockHttpServletResponse();
        MockFilterChain spoofChain = new MockFilterChain();
        filter.doFilter(spoofSessionReq, spoofResp, spoofChain);

        assertThat(spoofResp.getStatus()).isEqualTo(403);
        assertThat(spoofResp.getContentAsString()).contains("IAM_SESSION_CONTEXT_MISMATCH");
        assertThat(spoofChain.getRequest()).isNull();
    }

    private TrustedDelegationFilter filter(DelegationTokenDecoder decoder) {
        return new TrustedDelegationFilter(
                decoder,
                new PathPatternDelegationRequestMatcher(List.of("/internal/**")),
                request -> request.getHeader("X-Request-Id"));
    }
}
