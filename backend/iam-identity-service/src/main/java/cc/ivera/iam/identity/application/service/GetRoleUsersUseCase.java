package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.User;

import java.util.List;
import java.util.Objects;

public final class GetRoleUsersUseCase {

    private final UserRepository userRepository;

    public GetRoleUsersUseCase(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository);
    }

    public List<User> getUsersByRoleId(Long tenantId, long roleId) {
        return userRepository.listUsersByRoleId(tenantId, roleId);
    }
}
