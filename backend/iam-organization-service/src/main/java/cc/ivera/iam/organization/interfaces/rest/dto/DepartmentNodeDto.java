package cc.ivera.iam.organization.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;

import java.time.Instant;
import java.util.List;

public record DepartmentNodeDto(
        long id,
        String orgCode,
        String orgName,
        Long parentId,
        Long leaderUserId,
        String materializedPath,
        int depth,
        String status,
        @NumericLong long version,
        int memberCount,
        Instant createdAt,
        Instant updatedAt,
        List<DepartmentNodeDto> children
) {}
