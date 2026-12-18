package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.authorization.application.service.PermissionCatalogUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionsUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DEF-174 contract tests: read-only permission catalog and role-permission views.
 */
class RolePermissionControllerReadTest {

    private PermissionCatalogUseCase catalogUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        catalogUseCase = Mockito.mock(PermissionCatalogUseCase.class);
        ReplaceRolePermissionsUseCase replaceUseCase = Mockito.mock(ReplaceRolePermissionsUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new RolePermissionController(replaceUseCase, catalogUseCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    private TrustedRequestContext trustedContext() {
        return new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
    }

    @Test
    void permissionCatalogReturnsStringifiedPermissionIds() throws Exception {
        when(catalogUseCase.catalog(1001L)).thenReturn(List.of(
                new RolePermissionRepository.CatalogEntry(
                        900001L, "user", "用户", "read", "查看用户"),
                new RolePermissionRepository.CatalogEntry(
                        900002L, "user", "用户", "create", "创建用户")));

        mockMvc.perform(get("/admin/v1/roles/permissions/catalog")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].permissionId").value("900001"))
                .andExpect(jsonPath("$.data[0].resourceCode").value("user"))
                .andExpect(jsonPath("$.data[0].operationCode").value("read"))
                .andExpect(jsonPath("$.data[1].permissionId").value("900002"));
    }

    @Test
    void rolePermissionsReturnsBoundEntriesForRequestedRole() throws Exception {
        when(catalogUseCase.rolePermissions(1001L, 77L)).thenReturn(List.of(
                new RolePermissionRepository.CatalogEntry(
                        900003L, "role", "角色", "bind", "绑定角色")));

        mockMvc.perform(get("/admin/v1/roles/77/permissions")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].permissionId").value("900003"))
                .andExpect(jsonPath("$.data[0].operationCode").value("bind"));
    }

    @Test
    void permissionCatalogWithoutTenantContextReturns400() throws Exception {
        mockMvc.perform(get("/admin/v1/roles/permissions/catalog")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }
}
