package cc.ivera.iam.sharing.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;

import java.util.List;

/** Read-model for the caller's share list (DEF-178). */
public record ShareListResponse(
        String shareId,
        String resourceId,
        String resourceInstanceKey,
        String targetType,
        String targetId,
        String creatorUserId,
        String status,
        @NumericLong long version,
        String scopeType,
        String folderPath,
        List<String> collectionResourceIds,
        String expireTime) {
}
