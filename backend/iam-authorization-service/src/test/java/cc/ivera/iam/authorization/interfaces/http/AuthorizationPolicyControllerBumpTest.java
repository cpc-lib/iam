package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.BumpTenantPermissionVersionUseCase;
import cc.ivera.iam.authorization.application.service.ResolveEffectivePoliciesUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DEF-174 contract test: identity service invalidates cached authorization decisions after
 * role deletion/disable through the internal permission version bump endpoint.
 */
class AuthorizationPolicyControllerBumpTest {

    private BumpTenantPermissionVersionUseCase bumpUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        bumpUseCase = Mockito.mock(BumpTenantPermissionVersionUseCase.class);
        ResolveEffectivePoliciesUseCase resolveUseCase = Mockito.mock(ResolveEffectivePoliciesUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthorizationPolicyController(resolveUseCase, bumpUseCase))
                .defaultRequest(post("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void bumpEndpointIncrementsTenantPermissionVersion() throws Exception {
        when(bumpUseCase.bump(eq(1001L), eq("ROLE_DELETED"))).thenReturn(42L);

        mockMvc.perform(post("/internal/v1/authorization/tenants/1001/permission-version-bump")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"ROLE_DELETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value("1001"))
                .andExpect(jsonPath("$.data.permissionVersion").value(42));

        verify(bumpUseCase).bump(1001L, "ROLE_DELETED");
    }

    @Test
    void bumpEndpointRejectsMissingReason() throws Exception {
        mockMvc.perform(post("/internal/v1/authorization/tenants/1001/permission-version-bump")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
