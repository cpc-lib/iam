package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.ChangePasswordCommand;
import cc.ivera.iam.auth.application.port.out.PasswordHasher;
import cc.ivera.iam.auth.domain.exception.PasswordChangeRejectedException;
import cc.ivera.iam.auth.domain.exception.PasswordPolicyViolationException;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedCredentialRow;

import java.util.Arrays;
import java.util.Objects;

/**
 * 凭据口令校验与编码：当前口令核验、未知主体等时工作、新口令复用检测与 Argon2id PHC 校验。
 */
public final class PasswordChangeCredentialValidator {

    private static final String ARGON2ID_PREFIX = "$argon2id$";
    private static final int ARGON2ID_PHC_MAX_LENGTH = 255;

    private final PasswordHasher passwordHasher;

    public PasswordChangeCredentialValidator(PasswordHasher passwordHasher) {
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher must not be null");
    }

    public void verifyCurrentPassword(
            ChangePasswordCommand command,
            LockedCredentialRow credential) {
        char[] currentPassword = command.currentPasswordCopy();
        try {
            if (!passwordHasher.verify(currentPassword, credential.passwordPhc())) {
                throw new PasswordChangeRejectedException();
            }
        } finally {
            Arrays.fill(currentPassword, '\0');
        }
    }

    /**
     * 未知或不匹配的令牌也要执行等量哈希工作，避免通过耗时差异枚举令牌。
     */
    public void verifyCurrentPasswordAgainstDummy(ChangePasswordCommand command) {
        char[] currentPassword = command.currentPasswordCopy();
        try {
            passwordHasher.verifyAgainstDummy(currentPassword);
        } finally {
            Arrays.fill(currentPassword, '\0');
        }
    }

    /**
     * 新口令不得与当前口令相同，编码结果必须是 Argon2id PHC。
     */
    public String encodeNewPassword(char[] policyApproved, String currentPasswordPhc) {
        if (passwordHasher.verify(policyApproved, currentPasswordPhc)) {
            throw new PasswordPolicyViolationException();
        }
        String newPasswordPhc = passwordHasher.encode(policyApproved);
        requireArgon2idPhc(newPasswordPhc);
        return newPasswordPhc;
    }

    private static void requireArgon2idPhc(String passwordPhc) {
        if (passwordPhc == null
                || !passwordPhc.startsWith(ARGON2ID_PREFIX)
                || passwordPhc.length() > ARGON2ID_PHC_MAX_LENGTH) {
            throw new PasswordChangeException("password hasher returned an invalid PHC");
        }
    }
}
