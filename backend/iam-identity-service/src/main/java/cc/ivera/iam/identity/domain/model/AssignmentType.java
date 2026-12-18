package cc.ivera.iam.identity.domain.model;

/**
 * Type of user department-position assignment (SPEC §2.2).
 */
public enum AssignmentType {
    /** Primary administrative department (at most one active per user). */
    PRIMARY,
    /** Concurrent secondary department/position assignment. */
    SECONDARY,
    /** Time-bounded temporary secondment (requires effectiveTo > effectiveFrom). */
    TEMPORARY
}
