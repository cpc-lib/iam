package cc.ivera.iam.identity.domain.model;

import java.util.Objects;

/** Active, non-deleted login identity snapshot used for login-projection events. */
public final class UserIdentity {

    private final long id;
    private final long tenantId;
    private final long userId;
    private final String identityType;
    private final String identityKey;
    private final String status;

    public UserIdentity(
            long id,
            long tenantId,
            long userId,
            String identityType,
            String identityKey,
            String status) {
        if (id <= 0 || tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("identityId, tenantId and userId must be positive");
        }
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.identityType = Objects.requireNonNull(identityType, "identityType must not be null");
        this.identityKey = Objects.requireNonNull(identityKey, "identityKey must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public long userId() {
        return userId;
    }

    public String identityType() {
        return identityType;
    }

    public String identityKey() {
        return identityKey;
    }

    public String status() {
        return status;
    }
}
