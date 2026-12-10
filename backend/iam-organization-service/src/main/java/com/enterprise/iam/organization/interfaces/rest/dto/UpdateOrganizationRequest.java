package com.enterprise.iam.organization.interfaces.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UpdateOrganizationRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]{1,63}$") String orgCode,
        @NotBlank String orgName,
        Long parentId,
        Long leaderUserId,
        @NotNull Long version
) {}
