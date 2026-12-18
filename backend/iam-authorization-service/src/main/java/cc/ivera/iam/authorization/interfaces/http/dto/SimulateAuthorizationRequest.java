package cc.ivera.iam.authorization.interfaces.http.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Online policy simulation request (DEF-181 / SPEC §6.5).
 */
public record SimulateAuthorizationRequest(
        @NotNull @Positive Long subjectId,
        @NotBlank @Size(max = 64) String resourceCode,
        @NotBlank @Size(max = 64) String operationCode,
        @Size(max = 128) String resourceInstanceId,
        Map<String, Object> context) {
}
