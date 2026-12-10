package com.enterprise.iam.security.permission;

import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PermissionEnforcementInterceptorTest {

    private static final TrustedRequestContext TRUSTED =
            new TrustedRequestContext(10001L, 100001L, 99L,
                    "token-0001", "request-0001", Instant.now().plusSeconds(30));

    private final PermissionDecisionClient client = mock(PermissionDecisionClient.class);
    private final PermissionEnforcementInterceptor interceptor =
            new PermissionEnforcementInterceptor(client);

    @Test
    void handlerWithoutAnnotationIsAllowed() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/v1/users");
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);

        boolean allowed = interceptor.preHandle(request, new MockHttpServletResponse(),
                new HandlerMethod(new Handler(), Handler.class.getMethod("open")));

        assertThat(allowed).isTrue();
        verify(client, never()).decide(any());
    }

    @Test
    void allowDecisionContinues() throws Exception {
        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.ALLOW);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/v1/users");
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);

        boolean allowed = interceptor.preHandle(request, new MockHttpServletResponse(),
                new HandlerMethod(new Handler(), Handler.class.getMethod("secured")));

        assertThat(allowed).isTrue();
    }

    @Test
    void denyDecisionReturnsForbidden() throws Exception {
        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.DENY);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/v1/users");
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response,
                new HandlerMethod(new Handler(), Handler.class.getMethod("secured")));

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("IAM_AUTHORIZATION_DENIED");
    }

    @Test
    void unavailableDecisionReturnsServiceUnavailable() throws Exception {
        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.UNAVAILABLE);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/v1/users");
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response,
                new HandlerMethod(new Handler(), Handler.class.getMethod("secured")));

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("IAM_AUTHORIZATION_UNAVAILABLE");
    }

    @Test
    void missingTrustedContextReturnsUnauthorized() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(new MockHttpServletRequest("POST", "/admin/v1/users"),
                response,
                new HandlerMethod(new Handler(), Handler.class.getMethod("secured")));

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        verify(client, never()).decide(any());
    }

    @Test
    void propagatesResourceInstanceIdClientIpAndTeamIdsInContext() throws Exception {
        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.ALLOW);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/v1/users/88001");
        request.setRemoteAddr("10.20.30.40");
        request.addHeader("X-Team-Ids", "7001, 7002, invalid");
        request.addHeader("X-Request-Id", "req-trace-12345678");
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("userId", "88001"));

        boolean allowed = interceptor.preHandle(request, new MockHttpServletResponse(),
                new HandlerMethod(new Handler(), Handler.class.getMethod("secured")));

        assertThat(allowed).isTrue();
        ArgumentCaptor<PermissionCheckCommand> captor = ArgumentCaptor.forClass(PermissionCheckCommand.class);
        verify(client).decide(captor.capture());
        PermissionCheckCommand cmd = captor.getValue();
        assertThat(cmd.resourceInstanceId()).isEqualTo("88001");
        assertThat(cmd.requestId()).isEqualTo("req-trace-12345678");
        assertThat(cmd.context()).containsEntry("clientIp", "10.20.30.40");
        assertThat(cmd.context()).containsEntry("teamIds", List.of(7001L, 7002L));
    }

    @Test
    void recordsDecisionMetricsForAllowDenyUnavailableAndUnauthenticated() throws Exception {
        List<String> recordedOutcomes = new ArrayList<>();
        PermissionEnforcementInterceptor metered = new PermissionEnforcementInterceptor(
                client,
                (resource, operation, outcome, duration) -> {
                    assertThat(resource).isEqualTo("user");
                    assertThat(operation).isEqualTo("create");
                    assertThat(duration).isGreaterThanOrEqualTo(Duration.ZERO);
                    recordedOutcomes.add(outcome);
                });

        HandlerMethod secured = new HandlerMethod(new Handler(), Handler.class.getMethod("secured"));
        metered.preHandle(new MockHttpServletRequest("POST", "/admin/v1/users"), new MockHttpServletResponse(), secured);

        MockHttpServletRequest authed = new MockHttpServletRequest("POST", "/admin/v1/users");
        authed.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED);

        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.ALLOW);
        metered.preHandle(authed, new MockHttpServletResponse(), secured);

        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.DENY);
        metered.preHandle(authed, new MockHttpServletResponse(), secured);

        when(client.decide(any())).thenReturn(PermissionDecisionClient.Decision.UNAVAILABLE);
        metered.preHandle(authed, new MockHttpServletResponse(), secured);

        assertThat(recordedOutcomes).containsExactly("UNAUTHENTICATED", "ALLOW", "DENY", "UNAVAILABLE");
    }

    static class Handler {

        public void open() {
        }

        @RequirePermission(resource = "user", operation = "create")
        public void secured() {
        }
    }
}
