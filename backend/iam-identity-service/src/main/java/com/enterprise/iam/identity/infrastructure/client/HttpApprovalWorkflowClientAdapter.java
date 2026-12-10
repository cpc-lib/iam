package com.enterprise.iam.identity.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class HttpApprovalWorkflowClientAdapter implements ApprovalWorkflowClientPort {

    private static final Logger log = LoggerFactory.getLogger(HttpApprovalWorkflowClientAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpApprovalWorkflowClientAdapter(String baseUrl, ObjectMapper objectMapper) {
        this.restClient = InternalRestClientFactory.create(baseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public WorkflowStartResult startWorkflow(WorkflowStartCommand command) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", Long.toUnsignedString(command.tenantId()));
        body.put("requestId", Long.toUnsignedString(command.requestId()));
        body.put("applicantUserId", Long.toUnsignedString(command.applicantUserId()));
        if (command.applicantDepartmentId() != null) {
            body.put("applicantDepartmentId", Long.toUnsignedString(command.applicantDepartmentId()));
        }
        if (command.applicantPositionId() != null) {
            body.put("applicantPositionId", Long.toUnsignedString(command.applicantPositionId()));
        }
        body.put("requestType", command.requestType().name());
        body.put("targetId", Long.toUnsignedString(command.targetId()));
        body.put("targetName", command.targetName());
        body.put("justification", command.justification());
        body.put("durationHours", command.durationHours());

        try {
            String raw = restClient.post()
                    .uri("/internal/v1/workflow/instances")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.path("data");
            String processInstanceId = data.path("processInstanceId").asText(null);
            String workflowKey = data.path("workflowKey").asText(null);
            int workflowVersion = data.path("workflowVersion").asInt(1);
            if (processInstanceId == null || processInstanceId.isBlank()) {
                throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: missing processInstanceId from workflow service");
            }
            return new WorkflowStartResult(processInstanceId, workflowKey, workflowVersion);
        } catch (RestClientResponseException ex) {
            String errorCode = extractErrorCode(ex.getResponseBodyAsString());
            if (errorCode != null) {
                throw new IllegalStateException(errorCode + ": " + ex.getResponseBodyAsString(), ex);
            }
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: workflow service returned HTTP " + ex.getStatusCode().value(), ex);
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Unable to reach iam-workflow-service for startWorkflow: tenantId={}, requestId={}",
                    command.tenantId(), command.requestId(), ex);
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: unable to reach workflow service", ex);
        }
    }

    @Override
    public void resubmitWorkflow(long tenantId, long requestId, long applicantUserId, String justification, int durationHours) {
        Map<String, Object> body = Map.of(
                "tenantId", Long.toUnsignedString(tenantId),
                "applicantUserId", Long.toUnsignedString(applicantUserId),
                "justification", justification,
                "durationHours", durationHours);
        try {
            restClient.post()
                    .uri("/internal/v1/workflow/instances/{requestId}/resubmit", Long.toUnsignedString(requestId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            String errorCode = extractErrorCode(ex.getResponseBodyAsString());
            throw new IllegalStateException(
                    (errorCode != null ? errorCode : "IAM_WORKFLOW_ENGINE_UNAVAILABLE") + ": " + ex.getResponseBodyAsString(), ex);
        } catch (Exception ex) {
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: unable to resubmit workflow", ex);
        }
    }

    @Override
    public void cancelWorkflow(long tenantId, long requestId, long applicantUserId, String reason) {
        Map<String, Object> body = Map.of(
                "tenantId", Long.toUnsignedString(tenantId),
                "applicantUserId", Long.toUnsignedString(applicantUserId),
                "reason", reason == null ? "" : reason);
        try {
            restClient.post()
                    .uri("/internal/v1/workflow/instances/{requestId}/cancel", Long.toUnsignedString(requestId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            String errorCode = extractErrorCode(ex.getResponseBodyAsString());
            throw new IllegalStateException(
                    (errorCode != null ? errorCode : "IAM_WORKFLOW_ENGINE_UNAVAILABLE") + ": " + ex.getResponseBodyAsString(), ex);
        } catch (Exception ex) {
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: unable to cancel workflow", ex);
        }
    }

    private String extractErrorCode(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            String code = node.path("code").asText(null);
            if (code != null && !code.isBlank() && !"OK".equals(code)) {
                return code;
            }
        } catch (Exception ignored) {
            // Fall through to default error handling
        }
        return null;
    }
}
