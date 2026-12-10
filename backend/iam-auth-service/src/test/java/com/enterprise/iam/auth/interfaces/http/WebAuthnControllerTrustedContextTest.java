package com.enterprise.iam.auth.interfaces.http;

import com.enterprise.iam.auth.application.service.WebAuthnPasskeyUseCase;
import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DEF-033: WebAuthn ceremony endpoints must derive tenant/user identity from the
 * gateway-signed delegation context instead of trusting client-supplied values.
 */
class WebAuthnControllerTrustedContextTest {

    private static final TrustedRequestContext TRUSTED =
            new TrustedRequestContext(10001L, 100001L, 99L,
                    "token-0001", "request-0001", Instant.now().plusSeconds(30));

    private WebAuthnPasskeyUseCase useCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = mock(WebAuthnPasskeyUseCase.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new WebAuthnController(useCase)).build();
    }

    @Test
    void registrationOptionsRejectMismatchedTenant() throws Exception {
        mockMvc.perform(post("/api/v1/auth/webauthn/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED)
                        .content("{\"tenantId\":20002,\"userId\":100001,\"username\":\"bob\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(useCase);
    }

    @Test
    void registrationOptionsRejectMismatchedUser() throws Exception {
        mockMvc.perform(post("/api/v1/auth/webauthn/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED)
                        .content("{\"tenantId\":10001,\"userId\":200002,\"username\":\"bob\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(useCase);
    }

    @Test
    void registrationOptionsUseTrustedContext() throws Exception {
        mockMvc.perform(post("/api/v1/auth/webauthn/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED)
                        .content("{\"tenantId\":10001,\"userId\":100001,\"username\":\"bob\"}"))
                .andExpect(status().isOk());

        org.mockito.Mockito.verify(useCase)
                .createRegistrationOptions(eq(10001L), eq(100001L), eq("bob"), eq(null));
    }

    @Test
    void credentialsListIgnoresClientSuppliedIdentity() throws Exception {
        when(useCase.listCredentials(anyLong(), anyLong())).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/auth/webauthn/credentials")
                        .param("tenantId", "20002")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED))
                .andExpect(status().isForbidden());
    }

    @Test
    void credentialRevocationRejectsMismatchedUser() throws Exception {
        mockMvc.perform(delete("/api/v1/auth/webauthn/credentials/5")
                        .param("tenantId", "10001")
                        .param("userId", "200002")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, TRUSTED))
                .andExpect(status().isForbidden());

        verifyNoInteractions(useCase);
    }
}
