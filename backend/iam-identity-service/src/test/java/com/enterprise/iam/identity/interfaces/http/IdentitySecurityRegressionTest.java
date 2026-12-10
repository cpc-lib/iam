package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.identity.application.service.CreateUserUseCase;
import com.enterprise.iam.identity.application.service.DisableUserUseCase;
import com.enterprise.iam.identity.application.service.TenantBootstrapUseCase;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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
                .build();

        mockMvc.perform(get("/admin/v1/users/99"))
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
}
