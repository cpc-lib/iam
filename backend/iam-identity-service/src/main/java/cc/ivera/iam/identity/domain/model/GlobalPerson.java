package cc.ivera.iam.identity.domain.model;

import java.time.Instant;

/**
 * Global natural person identity spanning multiple tenants (DEF-173 ①).
 */
public record GlobalPerson(
        long id,
        String primaryEmail,
        String primaryPhone,
        String fullName,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    public GlobalPerson {
        if (id <= 0) {
            throw new IllegalArgumentException("person id must be positive");
        }
        if (fullName == null || fullName.isBlank() || fullName.length() > 128) {
            throw new IllegalArgumentException("fullName must be 1..128 chars");
        }
    }
}
