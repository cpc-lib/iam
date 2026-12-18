package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.TenantBootstrapUseCase;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security & error-contract regression suite for iam-identity-service (DEF-045 / DEF-049 / DEF-069).
 */
class IdentitySecurityRegressionTest {

    @Test
    void userControllerMissingTenantReturns400ViaUnifiedExceptionHandler() throws Exception {
        UserController userController = new UserController(
                Mockito.mock(CreateUserUseCase.class),
                Mockito.mock(DisableUserUseCase.class));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new IdentityExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        mockMvc.perform(get("/admin/v1/users/99")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void tenantBootstrapRejectsMissingBootstrapTokenWith403() throws Exception {
        TenantController tenantController = new TenantController(Mockito.mock(TenantBootstrapUseCase.class));
        tenantController.setBootstrapToken("0123456789abcdef0123456789abcdef");
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(tenantController)
                .setControllerAdvice(new IdentityExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        mockMvc.perform(post("/admin/v1/tenants/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantCode": "acme-corp",
                                  "tenantName": "Acme Corp",
                                  "initialAdmin": {
                                    "identityType": "USERNAME",
                                    "identity": "admin",
                                    "displayName": "Admin",
                                    "initialPassword": "StrongPassword!2026"
                                  }
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_BOOTSTRAP_TOKEN_REQUIRED"));
    }

    @Test
    void nonPlatformAdminCrossTenantSpoofingRejectedWith403() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                20001L, 200002L, 30001L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        UserController userController = new UserController(
                Mockito.mock(CreateUserUseCase.class),
                Mockito.mock(DisableUserUseCase.class));
        MockMvc userMvc = MockMvcBuilders.standaloneSetup(userController)
                .setControllerAdvice(new IdentityExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        userMvc.perform(get("/admin/v1/users/99")
                        .param("tenantId", "10001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        TenantController tenantController = new TenantController(
                Mockito.mock(TenantBootstrapUseCase.class),
                null, null, null, null,
                Mockito.mock(TenantRepository.class),
                Mockito.mock(UserRepository.class));
        MockMvc tenantMvc = MockMvcBuilders.standaloneSetup(tenantController)
                .setControllerAdvice(new IdentityExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        tenantMvc.perform(get("/admin/v1/tenants/99999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }
}
