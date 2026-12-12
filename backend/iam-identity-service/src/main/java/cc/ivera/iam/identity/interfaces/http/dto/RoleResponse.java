package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.identity.domain.model.RoleStatus;

public record RoleResponse(long roleId, RoleStatus status, @NumericLong long version) {
}
