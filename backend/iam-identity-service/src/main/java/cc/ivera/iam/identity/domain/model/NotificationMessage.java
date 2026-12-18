package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Set;

/**
 * Pure domain model for a tenant-scoped notification message (DEF-177 ①).
 */
public record NotificationMessage(
        long id,
        long tenantId,
        long recipientUserId,
        String category,
        String severity,
        String title,
        String content,
        String actionUrl,
        String channelType,
        String deliveryStatus,
        Instant readAt,
        Long createdBy,
        Instant createdAt) {

    public static final Set<String> VALID_CATEGORIES =
            Set.of("SECURITY", "APPROVAL", "SYSTEM", "GOVERNANCE", "SHARE");
    public static final Set<String> VALID_SEVERITIES =
            Set.of("INFO", "WARNING", "CRITICAL");

    public NotificationMessage {
        if (id <= 0) {
            throw new IllegalArgumentException("notification id must be positive");
        }
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (recipientUserId <= 0) {
            throw new IllegalArgumentException("recipientUserId must be positive");
        }
        if (title == null || title.isBlank() || title.length() > 160) {
            throw new IllegalArgumentException("title must be 1..160 chars");
        }
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException("content must be 1..2000 chars");
        }
        category = normalizeCategory(category);
        severity = normalizeSeverity(severity);
    }

    public boolean isRead() {
        return readAt != null;
    }

    public static String normalizeCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return "SYSTEM";
        }
        String normalized = raw.trim().toUpperCase();
        if (!VALID_CATEGORIES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported notification category: " + raw);
        }
        return normalized;
    }

    public static String normalizeSeverity(String raw) {
        if (raw == null || raw.isBlank()) {
            return "INFO";
        }
        String normalized = raw.trim().toUpperCase();
        if (!VALID_SEVERITIES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported notification severity: " + raw);
        }
        return normalized;
    }
}
