package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.identity.domain.model.UserStatus;

public record UserResponse(long userId, UserStatus status, @NumericLong long version) {
}
