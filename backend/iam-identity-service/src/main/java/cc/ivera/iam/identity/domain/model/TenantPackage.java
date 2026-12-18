package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Standard tenant menu & quota subscription package (SPEC 48 §16.3.1).
 */
public record TenantPackage(
        long id,
        String packageCode,
        String packageName,
        String description,
        int defaultMaxUsers,
        long defaultMaxStorageBytes,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public TenantPackage {
        if (id <= 0) {
            throw new IllegalArgumentException("package id must be positive");
        }
        Objects.requireNonNull(packageCode, "packageCode must not be null");
        Objects.requireNonNull(packageName, "packageName must not be null");
        Objects.requireNonNull(status, "status must not be null");
        if (defaultMaxUsers <= 0) {
            throw new IllegalArgumentException("defaultMaxUsers must be positive");
        }
        if (defaultMaxStorageBytes <= 0) {
            throw new IllegalArgumentException("defaultMaxStorageBytes must be positive");
        }
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
