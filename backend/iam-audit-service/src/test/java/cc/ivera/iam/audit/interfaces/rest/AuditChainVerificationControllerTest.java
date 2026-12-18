package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.model.AuditChainVerificationResult;
import cc.ivera.iam.audit.application.service.VerifyAuditChainUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.json.IamWebJacksonAutoConfiguration;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditChainVerificationControllerTest {

    private VerifyAuditChainUseCase verifyUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        verifyUseCase = Mockito.mock(VerifyAuditChainUseCase.class);
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new IamWebJacksonAutoConfiguration().iamIdAsStringCustomizer().customize(builder);
        builder.configure(objectMapper);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuditChainVerificationController(verifyUseCase))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .setControllerAdvice(new AuditExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void verifiesChainForTrustedTenantAndStringifiesIds() throws Exception {
        when(verifyUseCase.verify(eq(1001L), anyLong(), anyInt()))
                .thenReturn(new AuditChainVerificationResult(5, null, true));

        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value("1001"))
                .andExpect(jsonPath("$.data.verifiedCount").value(5))
                .andExpect(jsonPath("$.data.consistent").value(true))
                .andExpect(jsonPath("$.data.firstBrokenLogId").isEmpty());
    }

    @Test
    void reportsFirstBrokenRowAsStringId() throws Exception {
        when(verifyUseCase.verify(eq(1001L), anyLong(), anyInt()))
                .thenReturn(new AuditChainVerificationResult(2, 9003L, false));

        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verifiedCount").value(2))
                .andExpect(jsonPath("$.data.consistent").value(false))
                .andExpect(jsonPath("$.data.firstBrokenLogId").value("9003"));
    }

    @Test
    void forwardsAfterIdAndLimitToUseCase() throws Exception {
        when(verifyUseCase.verify(anyLong(), anyLong(), anyInt()))
                .thenReturn(new AuditChainVerificationResult(0, null, true));

        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .param("afterId", "42")
                        .param("limit", "500")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk());

        ArgumentCaptor<Long> afterId = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Integer> limit = ArgumentCaptor.forClass(Integer.class);
        verify(verifyUseCase).verify(eq(1001L), afterId.capture(), limit.capture());
        assertThat(afterId.getValue()).isEqualTo(42L);
        assertThat(limit.getValue()).isEqualTo(500);
    }

    @Test
    void defaultsAfterIdToZeroAndLimitToDefault() throws Exception {
        when(verifyUseCase.verify(anyLong(), anyLong(), anyInt()))
                .thenReturn(new AuditChainVerificationResult(0, null, true));

        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isOk());

        verify(verifyUseCase).verify(1001L, 0L, 200);
    }

    @Test
    void rejectsCrossTenantSpoofingWith403ErrorEnvelope() throws Exception {
        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }

    @Test
    void rejectsMissingTenantWithoutDelegationWith400ErrorEnvelope() throws Exception {
        mockMvc.perform(get("/admin/v1/audit/chain-verification")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    private static TrustedRequestContext trustedContext() {
        return new TrustedRequestContext(
                1001L, 2001L, 3001L, "iam-audit-service", "jti-1", Instant.now().plusSeconds(30));
    }
}
