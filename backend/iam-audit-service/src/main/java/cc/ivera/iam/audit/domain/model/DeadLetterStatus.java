package cc.ivera.iam.audit.domain.model;

/**
 * Lifecycle of an archived dead-letter message. Only {@link #PENDING} records may
 * be replayed or discarded; terminal states are recorded for audit traceability.
 */
public enum DeadLetterStatus {

    PENDING("PENDING"),
    REPLAYED("REPLAYED"),
    DISCARDED("DISCARDED");

    private final String code;

    DeadLetterStatus(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static DeadLetterStatus fromCode(String code) {
        if (code == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        for (DeadLetterStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("unsupported dead letter status: " + code);
    }
}
