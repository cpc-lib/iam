package cc.ivera.iam.security.delegation;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrustedRequestContextResolverTest {

    @Test
    void enforcesVerifiedTenantAndSubjectWhenDelegationContextPresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(
                TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE,
                new TrustedRequestContext(1001L, 2002L, 3003L, "tok-1", "req-1", Instant.now().plusSeconds(30)));

        assertThat(TrustedRequestContextResolver.resolveTenantId(request, null)).isEqualTo(1001L);
        assertThat(TrustedRequestContextResolver.resolveTenantId(request, 1001L)).isEqualTo(1001L);
        assertThat(TrustedRequestContextResolver.resolveSubjectId(request, null)).isEqualTo(2002L);
        assertThat(TrustedRequestContextResolver.resolveSubjectId(request, 2002L)).isEqualTo(2002L);

        assertThatThrownBy(() -> TrustedRequestContextResolver.resolveTenantId(request, 9999L))
                .isInstanceOf(TrustedContextViolationException.class)
                .hasMessageContaining("tenantId");
        assertThatThrownBy(() -> TrustedRequestContextResolver.resolveSubjectId(request, 8888L))
                .isInstanceOf(TrustedContextViolationException.class)
                .hasMessageContaining("operator/user");
    }

    @Test
    void fallsBackToClientParametersOnlyWithExplicitDevelopmentOptIn() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, Boolean.TRUE);
        assertThat(TrustedRequestContextResolver.resolveTenantId(request, 1001L)).isEqualTo(1001L);
        assertThat(TrustedRequestContextResolver.resolveSubjectId(request, 2002L)).isEqualTo(2002L);
    }

    @Test
    void rejectsClientParametersWithoutVerifiedContextOrExplicitOptIn() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThatThrownBy(() -> TrustedRequestContextResolver.resolveTenantId(request, 1001L))
                .isInstanceOf(TrustedContextViolationException.class)
                .hasMessageContaining("Verified delegation");
        assertThatThrownBy(() -> TrustedRequestContextResolver.resolveSubjectId(request, 2002L))
                .isInstanceOf(TrustedContextViolationException.class);
    }
}
