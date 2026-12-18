package cc.ivera.iam.audit.interfaces.rest.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UpdateAuditRetentionPolicyRequest(
        @NotNull
        @Min(180)
        @Max(3650)
        Integer retentionDays) {
}
