package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.service.CreateDataScopeUseCase;
import cc.ivera.iam.authorization.application.service.CreateFieldPolicyUseCase;
import cc.ivera.iam.authorization.application.service.ListDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ListFieldPoliciesUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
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
 * DEF-178 contract tests: data scope and field policy persistent listings.
 */
class AuthorizationConfigListReadTest {

    private TrustedRequestContext trustedContext() {
        return new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
    }

    @Test
    void dataScopeListReturnsPersistentEntriesWithStringIds() throws Exception {
        var repository = Mockito.mock(DataScopeRepository.class);
        when(repository.listByTenant(1001L)).thenReturn(List.of(
                new DataScopeRepository.DataScopeSummary(
                        700001L, "SELF_ONLY", "仅本人", "SELF", null, 2L,
                        Instant.parse("2026-12-01T00:00:00Z"))));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DataScopeController(
                        new CreateDataScopeUseCase(repository), new ListDataScopesUseCase(repository)))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        mockMvc.perform(get("/admin/v1/data-scopes")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value("700001"))
                .andExpect(jsonPath("$.data[0].scopeCode").value("SELF_ONLY"))
                .andExpect(jsonPath("$.data[0].scopeType").value("SELF"))
                .andExpect(jsonPath("$.data[0].version").value(2));
    }

    @Test
    void fieldPolicyListJoinsResourceOperationAndFieldCodes() throws Exception {
        var repository = Mockito.mock(FieldPolicyRepository.class);
        when(repository.listByTenant(1001L)).thenReturn(List.of(
                new FieldPolicyRepository.FieldPolicySummary(
                        800001L, 11L, "user", 12L, "read", 13L, "phone",
                        true, false, false, null, 10, 1L)));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new FieldPolicyController(
                        new CreateFieldPolicyUseCase(repository), new ListFieldPoliciesUseCase(repository)))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        mockMvc.perform(get("/admin/v1/field-policies")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("800001"))
                .andExpect(jsonPath("$.data[0].resourceCode").value("user"))
                .andExpect(jsonPath("$.data[0].operationCode").value("read"))
                .andExpect(jsonPath("$.data[0].fieldCode").value("phone"))
                .andExpect(jsonPath("$.data[0].readable").value(true))
                .andExpect(jsonPath("$.data[0].hidden").value(false));
    }
}
