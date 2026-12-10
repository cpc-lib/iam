package com.enterprise.iam.authorization.interfaces.http.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Code-based authorization check request (SPEC 6.3) used by the server-side
 * PEP starter, so business services do not need to know internal numeric IDs.
 */
public record AuthorizationCodeCheckRequest(
        @NotNull Long tenantId,
        @NotNull Long subjectId,
        @NotNull Long sessionId,
        @NotBlank @Size(max = 128) String resourceCode,
        @NotBlank @Size(max = 128) String operationCode,
        @Size(max = 128) String resourceInstanceId,
        @NotNull @Size(min = 8, max = 128) String requestId,
        Map<String, Object> context) {
}
