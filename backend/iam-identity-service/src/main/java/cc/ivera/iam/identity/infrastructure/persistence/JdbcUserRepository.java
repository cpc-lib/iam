package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserIdentity;
import cc.ivera.iam.identity.domain.model.UserStatus;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcUserRepository implements UserRepository {

    private final IdentityPersistenceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final UserSessionRevocationPort authCredentialPort;
    private final Argon2PasswordEncoder passwordEncoder;
    private final long rootTenantId;

    public JdbcUserRepository(IdentityPersistenceMapper mapper) {
        this(mapper, null, null, 0L);
    }

    public JdbcUserRepository(IdentityPersistenceMapper mapper, PositiveIdGenerator idGenerator) {
        this(mapper, idGenerator, null, 0L);
    }

    public JdbcUserRepository(
            IdentityPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            UserSessionRevocationPort authCredentialPort) {
        this(mapper, idGenerator, authCredentialPort, 0L);
    }

    public JdbcUserRepository(
            IdentityPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            UserSessionRevocationPort authCredentialPort,
            long rootTenantId) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.idGenerator = idGenerator;
        this.authCredentialPort = authCredentialPort;
        this.passwordEncoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
        this.rootTenantId = rootTenantId;
    }

    @Override
    public User save(User user) {
        int updated = mapper.insertUser(
                user.id(),
                user.tenantId(),
                user.username(),
                user.displayName(),
                user.email(),
                user.phone(),
                user.departmentId(),
                user.positionId(),
                user.status().name(),
                user.version(),
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("user insert did not affect exactly one row");
        }
        return user;
    }

    @Override
    public Optional<User> findById(long tenantId, long userId) {
        return Optional.ofNullable(mapper.selectUserById(tenantId, userId));
    }

    @Override
    public void updateStatus(long tenantId, long userId, UserStatus status, long expectedVersion) {
        int updated = mapper.updateUserStatus(
                tenantId,
                userId,
                status.name(),
                expectedVersion,
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("user status update conflict");
        }
    }

    @Override
    public boolean updateUser(
            long tenantId,
            long userId,
            String displayName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            long expectedVersion) {
        int updated = mapper.updateUser(
                tenantId,
                userId,
                displayName,
                email,
                phone,
                departmentId,
                positionId,
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    @Override
    public boolean syncPrimaryDepartmentMirror(
            long tenantId,
            long userId,
            Long departmentId,
            Long positionId,
            Long expectedVersion) {
        int updated = mapper.syncUserPrimaryDepartmentMirror(
                tenantId,
                userId,
                departmentId,
                positionId,
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    @Override
    public List<User> listUsers(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status,
            int offset,
            int limit) {
        String statusStr = status == null ? null : status.name();
        return mapper.listUsers(tenantId, keyword, departmentId, positionId, statusStr, offset, limit);
    }

    @Override
    public List<User> listUsersByCursor(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status,
            Long cursorId,
            int limit) {
        String statusStr = status == null ? null : status.name();
        return mapper.listUsersByCursor(tenantId, keyword, departmentId, positionId, statusStr, cursorId, limit);
    }

    @Override
    public long countUsers(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status) {
        String statusStr = status == null ? null : status.name();
        return mapper.countUsers(tenantId, keyword, departmentId, positionId, statusStr);
    }

    @Override
    public List<User> listUsersByRoleId(Long tenantId, long roleId) {
        return mapper.selectUsersByRoleId(tenantId, roleId);
    }

    @Override
    public List<User> listActiveUsersByPositionId(long tenantId, long positionId) {
        return mapper.selectActiveUsersByPositionId(tenantId, positionId);
    }

    @Override
    public List<User> listActiveUsersByIds(long tenantId, List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return mapper.selectActiveUsersByIds(tenantId, userIds);
    }

    @Override
    public boolean isTenantAdmin(long tenantId, long userId) {
        // DEF-167: administrator status derives solely from the active TENANT_ADMIN role
        // binding; username matching and MIN(user_id) heuristics were removed because they
        // granted authority without any auditable, revocable assignment.
        return mapper.countTenantAdminRolesByUser(tenantId, userId) > 0;
    }

    @Override
    public boolean isPlatformAdmin(long tenantId, long userId) {
        // DEF-167: the SUPER_ADMIN role code grants platform authority only inside the
        // configured root tenant; any other tenant holding the same code stays tenant-scoped.
        return rootTenantId > 0
                && tenantId == rootTenantId
                && hasRoleCode(tenantId, userId, "SUPER_ADMIN");
    }

    @Override
    public boolean hasRoleCode(long tenantId, long userId, String roleCode) {
        return roleCode != null
                && !roleCode.isBlank()
                && mapper.countUserRolesByCode(tenantId, userId, roleCode.trim()) > 0;
    }

    @Override
    public void resetPassword(long tenantId, long userId, String passwordPhc) {
        resetPassword(tenantId, userId, passwordPhc, false);
    }

    @Override
    public void resetPassword(long tenantId, long userId, String passwordPhc, boolean requireReset) {
        if (authCredentialPort != null) {
            authCredentialPort.resetPasswordCredential(tenantId, userId, passwordPhc, requireReset);
        }
    }

    @Override
    public void saveUserIdentity(
            long id,
            long tenantId,
            long userId,
            String identityType,
            String identityKey,
            Long credentialRef,
            String status) {
        mapper.insertUserIdentity(
                id,
                tenantId,
                userId,
                identityType,
                identityKey,
                credentialRef,
                status != null ? status : "ACTIVE",
                Instant.now());
    }

    @Override
    public List<UserIdentity> findIdentitiesByUser(long tenantId, long userId) {
        return mapper.selectIdentitiesByUser(tenantId, userId);
    }

    @Override
    public void initUserPassword(long tenantId, long userId, String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            return;
        }
        String normalized = Normalizer.normalize(rawPassword.trim(), Normalizer.Form.NFC);
        String passwordPhc = passwordEncoder.encode(normalized);
        resetPassword(tenantId, userId, passwordPhc);
    }

    @Override
    public Long findTenantIdByUserId(long userId) {
        return mapper.selectTenantIdByUserId(userId);
    }
}
