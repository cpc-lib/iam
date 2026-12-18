package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.command.AuditArchiveExportCommand;
import cc.ivera.iam.audit.application.service.AuditAnalyticsUseCase;
import cc.ivera.iam.audit.application.service.AuditArchiveExportUseCase;
import cc.ivera.iam.audit.domain.model.AuditAnalyticsSummary;
import cc.ivera.iam.audit.domain.model.AuditArchiveExportSummary;
import cc.ivera.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import cc.ivera.iam.audit.domain.model.AuditArchiveWindowExceededException;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.json.IdAsStringSerializer;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.security.permission.RequirePermission;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies Fail-Closed tenant context enforcement, PEP annotations, and the real
 * archive-export contract (503 when disabled / 200 when enabled) on
 * {@link AuditAnalyticsController} (DEF-052 / DEF-065 / DEF-066).
 */
class AuditAnalyticsControllerTest {

    private AuditAnalyticsUseCase analyticsUseCase;
    private AuditArchiveExportUseCase archiveExportUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        analyticsUseCase = Mockito.mock(AuditAnalyticsUseCase.class);
        archiveExportUseCase = Mockito.mock(AuditArchiveExportUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuditAnalyticsController(analyticsUseCase, archiveExportUseCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void getSummaryDeclaresReadPermission() throws Exception {
        Method method = AuditAnalyticsController.class.getMethod(
                "getSummary", Long.class, Long.class, HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("audit-analytics");
        assertThat(perm.operation()).isEqualTo("read");
    }

    @Test
    void getSummaryRejectsMissingTenantAndCrossTenantSpoofing() throws Exception {
        mockMvc.perform(get("/api/v1/audit/analytics/summary")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/audit/analytics/summary")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        when(analyticsUseCase.summarize(1001L)).thenReturn(new AuditAnalyticsSummary(
                1001L, 10L, 9L, 1L, 0L, Map.of(), Map.of(), List.of(), List.of(), "RELATIONAL_OLAP"));
        mockMvc.perform(get("/api/v1/audit/analytics/summary")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value("1001"));
    }

    @Test
    void summaryKeepsCountsNumericUnderTheGlobalIdAsStringSerializer() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        SimpleModule idAsStringModule = new SimpleModule("iam-id-as-string");
        IdAsStringSerializer idAsStringSerializer = new IdAsStringSerializer();
        idAsStringModule.addSerializer(Long.class, idAsStringSerializer);
        idAsStringModule.addSerializer(Long.TYPE, idAsStringSerializer);
        objectMapper.registerModule(idAsStringModule);
        assertThat(objectMapper.writeValueAsString(Map.of("probe", 7L))).isEqualTo("{\"probe\":\"7\"}");

        AuditAnalyticsController.AuditAnalyticsSummaryResponse response =
                new AuditAnalyticsController.AuditAnalyticsSummaryResponse(
                        "1001", 10L, 9L, 1L, 0L,
                        Map.of("user.login", 7L),
                        Map.of("USER", 7L),
                        List.of(new AuditAnalyticsController.AuditBucketCountDto("user.login", 7L)),
                        List.of(new AuditAnalyticsController.AuditBucketCountDto("USER", 7L)),
                        "RELATIONAL_OLAP");
        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));

        assertThat(json.get("tenantId").asText()).isEqualTo("1001");
        assertThat(json.get("totalEvents").isNumber()).isTrue();
        assertThat(json.get("actionDistribution").get("user.login").isNumber()).isTrue();
        assertThat(json.get("resourceDistribution").get("USER").isNumber()).isTrue();
        assertThat(json.get("topActions").get(0).get("count").isNumber()).isTrue();
    }

    @Test
    void archiveExportDeclaresArchivePermission() throws Exception {
        Method method = AuditAnalyticsController.class.getMethod(
                "exportArchive", Long.class, Long.class, Instant.class, Instant.class,
                HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("audit-analytics");
        assertThat(perm.operation()).isEqualTo("archive-export");
    }

    @Test
    void archiveExportReturns503WhenPipelineNotConfigured() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        when(archiveExportUseCase.export(any())).thenThrow(new AuditArchiveNotConfiguredException());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/audit/archive-export")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_AUDIT_ARCHIVE_NOT_CONFIGURED"));
    }

    @Test
    void archiveExportReturns400WhenWindowExceedsCap() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        when(archiveExportUseCase.export(any()))
                .thenThrow(new AuditArchiveWindowExceededException(100_000));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/audit/archive-export")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED"));
    }

    @Test
    void archiveExportReturns200SummaryWhenPipelineEnabled() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        Instant exportedAt = Instant.parse("2026-01-02T03:04:05Z");
        when(archiveExportUseCase.export(any())).thenReturn(new AuditArchiveExportSummary(
                1001L, 7L, "s3://bucket/parquet/tenant=1001/dt=2026-01-01/audit-1-2-abc.parquet",
                "parquet", exportedAt));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/audit/archive-export")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-02T00:00:00Z")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value("1001"))
                .andExpect(jsonPath("$.data.exportedCount").value(7))
                .andExpect(jsonPath("$.data.olapEngine").value("parquet"))
                .andExpect(jsonPath("$.data.storageTarget").value(
                        "s3://bucket/parquet/tenant=1001/dt=2026-01-01/audit-1-2-abc.parquet"));

        ArgumentCaptor<AuditArchiveExportCommand> captor =
                ArgumentCaptor.forClass(AuditArchiveExportCommand.class);
        verify(archiveExportUseCase).export(captor.capture());
        AuditArchiveExportCommand command = captor.getValue();
        assertThat(command.tenantId()).isEqualTo(1001L);
        assertThat(command.from()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(command.to()).isEqualTo(Instant.parse("2026-01-02T00:00:00Z"));
    }

    @Test
    void archiveExportRejectsCrossTenantSpoofingBeforeExporting() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/audit/archive-export")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
        verify(archiveExportUseCase, Mockito.never()).export(any());
    }
}
