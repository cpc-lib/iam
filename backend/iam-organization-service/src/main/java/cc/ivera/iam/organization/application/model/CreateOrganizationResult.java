package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.OrganizationStatus;

public record CreateOrganizationResult(
        long organizationId,
        OrganizationStatus status,
        long version) {
}
