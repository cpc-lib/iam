package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.service.GetAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.UpdateAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicyNotFoundException;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.json.IamWebJacksonAutoConfiguration;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditRetentionPolicyControllerTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-12-13T03:30:00Z");

    private GetAuditRetentionPolicyUseCase getUseCase;
    private UpdateAuditRetentionPolicyUseCase updateUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        getUseCase = Mockito.mock(GetAuditRetentionPolicyUseCase.class);
        updateUseCase = Mockito.mock(UpdateAuditRetentionPolicyUseCase.class);
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new IamWebJacksonAutoConfiguration().iamIdAsStringCustomizer().customize(builder);
        builder.configure(objectMapper);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuditRetentionPolicyController(getUseCase, updateUseCase))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .setControllerAdvice(new AuditExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void returnsConfiguredPolicyForTrustedTenant() throws Exception {
        when(getUseCase.get(1001L)).thenReturn(policy(180));

        mockMvc.perform(get("/admin/v1/audit/retention-policy")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value("1001"))
                .andExpect(jsonPath("$.data.retentionDays").value(180))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-12-13T03:30:00Z"));
    }

    @Test
    void returns404WhenTenantHasNoRetentionPolicy() throws Exception {
        when(getUseCase.get(1001L)).thenThrow(new AuditRetentionPolicyNotFoundException(1001L));

        mockMvc.perform(get("/admin/v1/audit/retention-policy")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_AUDIT_RETENTION_NOT_FOUND"));
    }

    @Test
    void updatesPolicyWithTrustedTenantAndOperator() throws Exception {
        when(updateUseCase.update(eq(1001L), eq(180), eq(2001L)))
                .thenReturn(policy(180));

        mockMvc.perform(put("/admin/v1/audit/retention-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\": 180}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value("1001"))
                .andExpect(jsonPath("$.data.retentionDays").value(180));

        verify(updateUseCase).update(1001L, 180, 2001L);
    }

    @Test
    void rejectsRetentionDaysOutsideTheFrozenBounds() throws Exception {
        mockMvc.perform(put("/admin/v1/audit/retention-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\": 0}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/admin/v1/audit/retention-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\": 3651}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCrossTenantSpoofingOnUpdate() throws Exception {
        mockMvc.perform(put("/admin/v1/audit/retention-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\": 180}")
                        .header("X-Tenant-Id", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }

    @Test
    void rejectsSpoofedOperatorOnUpdate() throws Exception {
        mockMvc.perform(put("/admin/v1/audit/retention-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\": 180}")
                        .header("X-User-Id", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SUBJECT_CONTEXT_MISMATCH"));
    }

    private static AuditRetentionPolicy policy(int retentionDays) {
        return new AuditRetentionPolicy(1001L, retentionDays, 2001L, UPDATED_AT, 1L);
    }

    private static TrustedRequestContext trustedContext() {
        return new TrustedRequestContext(
                1001L, 2001L, 3001L, "iam-audit-service", "jti-1", Instant.now().plusSeconds(30));
    }
}
