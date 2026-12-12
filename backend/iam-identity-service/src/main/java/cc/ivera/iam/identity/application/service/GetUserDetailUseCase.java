package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.User;

import java.util.Objects;
import java.util.Optional;

public class GetUserDetailUseCase {

    private final UserRepository userRepository;

    public GetUserDetailUseCase(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository);
    }

    public Optional<User> getDetail(long tenantId, long userId) {
        return userRepository.findById(tenantId, userId);
    }
}
