package cc.ivera.iam.organization.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;

import java.time.Instant;

public record PositionResponse(
        long id,
        String positionCode,
        String positionName,
        Long organizationId,
        int sortOrder,
        String description,
        String status,
        @NumericLong long version,
        Instant createdAt,
        Instant updatedAt
) {}
