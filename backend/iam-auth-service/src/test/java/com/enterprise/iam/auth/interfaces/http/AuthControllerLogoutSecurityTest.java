package com.enterprise.iam.auth.interfaces.http;

import com.enterprise.iam.auth.application.port.in.ChangePasswordUseCase;
import com.enterprise.iam.auth.application.port.out.LoginDeliveryConfirmer;
import com.enterprise.iam.auth.application.port.out.RefreshTokenRotator;
import com.enterprise.iam.auth.application.port.out.SessionRevoker;
import com.enterprise.iam.auth.application.service.AuthenticateLoginUseCase;
import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security regression tests for AuthController#logout blocking cross-session IDOR (DEF-070).
 */
class AuthControllerLogoutSecurityTest {

    private SessionRevoker sessionRevoker;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        sessionRevoker = Mockito.mock(SessionRevoker.class);
        AuthController controller = new AuthController(
                Mockito.mock(AuthenticateLoginUseCase.class),
                Mockito.mock(RefreshTokenRotator.class),
                sessionRevoker,
                Mockito.mock(LoginDeliveryConfirmer.class),
                Mockito.mock(ChangePasswordUseCase.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void logoutRejectsSpoofedOtherUsersSessionIdWith403() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("X-Tenant-Id", "1001")
                        .header("X-Session-Id", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SESSION_CONTEXT_MISMATCH"));

        verify(sessionRevoker, never()).revokeSession(1001L, 9999L);
    }

    @Test
    void logoutUsesAuthoritativeTrustedSessionEvenWithoutExplicitHeader() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isNoContent());

        verify(sessionRevoker).revokeSession(1001L, 3001L);
    }

    @Test
    void logoutWithoutTrustedContextOrHeadersReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void refreshCookieRespectsConfigurableSecureAndSameSitePolicy() throws Exception {
        AuthController configurable = new AuthController(
                Mockito.mock(AuthenticateLoginUseCase.class),
                Mockito.mock(RefreshTokenRotator.class),
                sessionRevoker,
                Mockito.mock(LoginDeliveryConfirmer.class),
                Mockito.mock(ChangePasswordUseCase.class));
        configurable.setCookieSecure(false);
        configurable.setCookieSameSite("Lax");
        MockMvc customMvc = MockMvcBuilders.standaloneSetup(configurable).build();

        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        customMvc.perform(post("/api/v1/auth/logout")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        allOf(containsString("SameSite=Lax"), not(containsString("Secure")))));
    }
}
