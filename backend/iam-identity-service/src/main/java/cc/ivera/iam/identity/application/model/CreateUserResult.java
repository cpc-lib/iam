package cc.ivera.iam.identity.application.model;

import cc.ivera.iam.identity.domain.model.UserStatus;

public record CreateUserResult(
        long userId,
        UserStatus status,
        long version) {
}
