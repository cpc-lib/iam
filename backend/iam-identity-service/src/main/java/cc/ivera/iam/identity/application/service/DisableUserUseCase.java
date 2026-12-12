package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.DisableUserCommand;
import cc.ivera.iam.identity.application.model.CreateUserResult;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class DisableUserUseCase {

    private final UserRepository userRepository;
    private final UserSessionRevocationPort sessionRevocationPort;

    public DisableUserUseCase(UserRepository userRepository) {
        this(userRepository, null);
    }

    public DisableUserUseCase(
            UserRepository userRepository,
            UserSessionRevocationPort sessionRevocationPort) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.sessionRevocationPort = sessionRevocationPort;
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateUserResult disable(DisableUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var existingUser = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalArgumentException("用户不存在 (ID: " + command.userId() + ")"));
        if ((command.tenantId() == 10001L && command.userId() == 100001L)
                || "superadmin".equalsIgnoreCase(existingUser.username())) {
            throw new IllegalArgumentException("超级系统管理员账号受系统核心安全保护，不可进行禁用操作");
        }
        if (existingUser.status() == UserStatus.DISABLED) {
            return new CreateUserResult(existingUser.id(), existingUser.status(), existingUser.version());
        }
        long version = (command.version() > 0) ? command.version() : existingUser.version();
        userRepository.updateStatus(
                command.tenantId(), command.userId(), UserStatus.DISABLED, version);
        if (sessionRevocationPort != null) {
            sessionRevocationPort.kickUserSessions(command.tenantId(), command.userId());
        }
        var user = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalStateException("user not found after disable"));
        return new CreateUserResult(user.id(), user.status(), user.version());
    }
}
