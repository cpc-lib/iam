package cc.ivera.iam.auth.application.port.in;

import cc.ivera.iam.auth.application.command.ChangePasswordCommand;

@FunctionalInterface
public interface ChangePasswordUseCase {

    void changePassword(ChangePasswordCommand command);
}
