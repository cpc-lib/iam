package cc.ivera.iam.audit.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Archived dead-letter message awaiting manual intervention.
 *
 * <p>Messages land here after the broker dead-letters them from a business queue
 * (exhausted listener retries or explicitly rejected poison messages). The archive
 * keeps the raw payload plus the original exchange/routing key taken from the
 * broker {@code x-death} header so that a replay can re-enter the exact same
 * routing path instead of silently changing the consumer-visible routing key.</p>
 */
public final class DeadLetterMessage {

    /**
     * Platform/operations scope sentinel (DEF-153): a dead-lettered message that carries no
     * {@code iam-tenant-id} header belongs to no business tenant. It is routed
     * deterministically to {@code ds0} ({@code 0 % N = 0}) so it stays shardable by
     * {@code TENANT_HASH} while remaining a single, queryable operations scope.
     */
    public static final long SYSTEM_TENANT_ID = 0L;

    private final long id;
    private final Long tenantId;
    private final String queueName;
    private final String messageId;
    private final String originalQueue;
    private final String originalExchange;
    private final String routingKey;
    private final String eventType;
    private final String payload;
    private final String headersJson;
    private final String errorCode;
    private final String errorMessage;
    private final DeadLetterStatus status;
    private final int replayCount;
    private final String resolutionNote;
    private final Instant firstSeenAt;
    private final Instant lastSeenAt;
    private final Instant resolvedAt;
    private final Long resolvedBy;
    private final int version;

    public DeadLetterMessage(
            long id,
            Long tenantId,
            String queueName,
            String messageId,
            String originalQueue,
            String originalExchange,
            String routingKey,
            String eventType,
            String payload,
            String headersJson,
            String errorCode,
            String errorMessage,
            DeadLetterStatus status,
            int replayCount,
            String resolutionNote,
            Instant firstSeenAt,
            Instant lastSeenAt,
            Instant resolvedAt,
            Long resolvedBy,
            int version) {
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        if (tenantId != null && tenantId < SYSTEM_TENANT_ID) {
            throw new IllegalArgumentException("tenantId must be non-negative when present");
        }
        this.queueName = requireText(queueName, "queueName", 128);
        this.messageId = requireText(messageId, "messageId", 128);
        this.originalQueue = optionalText(originalQueue, 128);
        this.originalExchange = optionalText(originalExchange, 128);
        this.routingKey = optionalText(routingKey, 255);
        this.eventType = optionalText(eventType, 128);
        this.payload = Objects.requireNonNull(payload, "payload must not be null");
        this.headersJson = headersJson;
        this.errorCode = optionalText(errorCode, 128);
        this.errorMessage = truncate(errorMessage, 1024);
        this.status = Objects.requireNonNull(status, "status must not be null");
        if (replayCount < 0) {
            throw new IllegalArgumentException("replayCount must not be negative");
        }
        this.replayCount = replayCount;
        this.resolutionNote = truncate(resolutionNote, 512);
        this.firstSeenAt = Objects.requireNonNull(firstSeenAt, "firstSeenAt must not be null");
        this.lastSeenAt = Objects.requireNonNull(lastSeenAt, "lastSeenAt must not be null");
        this.resolvedAt = resolvedAt;
        this.resolvedBy = resolvedBy;
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        this.version = version;
        this.id = id;
        this.tenantId = tenantId;
    }

    /**
     * Marks the message as replayed. Only pending records may transition; repeated
     * decisions on a terminal record surface as {@link DeadLetterStateException}
     * so the API can answer 409 instead of silently double-publishing.
     */
    public DeadLetterMessage replay(long operatorId, String note, Instant resolvedAt) {
        if (operatorId <= 0) {
            throw new IllegalArgumentException("operatorId must be positive");
        }
        requirePending("replay");
        return new DeadLetterMessage(
                id, tenantId, queueName, messageId, originalQueue, originalExchange, routingKey,
                eventType, payload, headersJson, errorCode, errorMessage,
                DeadLetterStatus.REPLAYED, replayCount + 1, note,
                firstSeenAt, Objects.requireNonNull(resolvedAt, "resolvedAt must not be null"),
                resolvedAt, operatorId, version);
    }

    /** Marks the message as discarded without republishing it. */
    public DeadLetterMessage discard(long operatorId, String note, Instant resolvedAt) {
        if (operatorId <= 0) {
            throw new IllegalArgumentException("operatorId must be positive");
        }
        requirePending("discard");
        return new DeadLetterMessage(
                id, tenantId, queueName, messageId, originalQueue, originalExchange, routingKey,
                eventType, payload, headersJson, errorCode, errorMessage,
                DeadLetterStatus.DISCARDED, replayCount, note,
                firstSeenAt, Objects.requireNonNull(resolvedAt, "resolvedAt must not be null"),
                resolvedAt, operatorId, version);
    }

    public boolean isPending() {
        return status == DeadLetterStatus.PENDING;
    }

    /**
     * Whether the archived metadata is sufficient to republish on the original path.
     * Without the original exchange + routing key a replay would reach the consumer
     * with a mutated routing key and be rejected again, so it is refused instead.
     */
    public boolean isReplayable() {
        return originalExchange != null && routingKey != null;
    }

    private void requirePending(String action) {
        if (status != DeadLetterStatus.PENDING) {
            throw new DeadLetterStateException(id, status, action);
        }
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(field + " must not exceed " + maxLength + " characters");
        }
        return value;
    }

    private static String optionalText(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return truncate(value, maxLength);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    public long id() {
        return id;
    }

    public Long tenantId() {
        return tenantId;
    }

    public String queueName() {
        return queueName;
    }

    public String messageId() {
        return messageId;
    }

    public String originalQueue() {
        return originalQueue;
    }

    public String originalExchange() {
        return originalExchange;
    }

    public String routingKey() {
        return routingKey;
    }

    public String eventType() {
        return eventType;
    }

    public String payload() {
        return payload;
    }

    public String headersJson() {
        return headersJson;
    }

    public String errorCode() {
        return errorCode;
    }

    public String errorMessage() {
        return errorMessage;
    }

    public DeadLetterStatus status() {
        return status;
    }

    public int replayCount() {
        return replayCount;
    }

    public String resolutionNote() {
        return resolutionNote;
    }

    public Instant firstSeenAt() {
        return firstSeenAt;
    }

    public Instant lastSeenAt() {
        return lastSeenAt;
    }

    public Instant resolvedAt() {
        return resolvedAt;
    }

    public Long resolvedBy() {
        return resolvedBy;
    }

    public int version() {
        return version;
    }
}
