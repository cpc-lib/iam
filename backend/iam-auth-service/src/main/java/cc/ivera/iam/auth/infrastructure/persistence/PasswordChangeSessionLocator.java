package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.ChangePasswordCommand;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredRefreshTokenRow;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 定位当前刷新令牌：令牌哈希计算、数据库读取，以及与受信 Gateway 主体的一致性校验。
 */
public final class PasswordChangeSessionLocator {

    private final AuthPersistenceMapper mapper;
    private final HmacSha256RefreshTokenHasher refreshTokenHasher;
    private final Clock clock;

    public PasswordChangeSessionLocator(
            AuthPersistenceMapper mapper,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.refreshTokenHasher = Objects.requireNonNull(
                refreshTokenHasher, "refreshTokenHasher must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public byte[] hashPresentedToken(ChangePasswordCommand command) {
        char[] presented = command.presentedRefreshTokenCopy();
        try (SensitiveRefreshToken token = new SensitiveRefreshToken(presented)) {
            return refreshTokenHasher.hash(token);
        } finally {
            Arrays.fill(presented, '\0');
        }
    }

    public StoredRefreshTokenRow locateCurrentToken(byte[] tokenHash) {
        StoredRefreshTokenRow token = uniqueToken(mapper.findRefreshTokenByHash(tokenHash));
        Instant now = Instant.ofEpochMilli(clock.instant().toEpochMilli());
        if (token == null
                || !"ACTIVE".equals(token.status())
                || !token.expireAt().isAfter(now)) {
            return null;
        }
        return token;
    }

    public boolean matchesTrustedSession(
            ChangePasswordCommand command,
            StoredRefreshTokenRow token) {
        return token.tenantId() == command.expectedTenantId()
                && token.userId() == command.expectedUserId()
                && token.sessionId() == command.expectedSessionId();
    }

    static StoredRefreshTokenRow uniqueToken(List<StoredRefreshTokenRow> rows) {
        if (rows.size() > 1) {
            throw new PasswordChangeException("refresh token hash is not unique");
        }
        return rows.isEmpty() ? null : rows.get(0);
    }
}
