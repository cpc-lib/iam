package com.enterprise.iam.organization.interfaces.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateOrganizationRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]{1,63}$") String orgCode,
        @NotBlank @Size(max = 128) String orgName,
        Long parentId,
        Long leaderUserId) {
}
