package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Set;

/**
 * Per-tenant notification delivery channel configuration (DEF-177 ①).
 */
public record NotificationChannelConfig(
        long id,
        long tenantId,
        String channelType,
        String channelName,
        String endpointUrl,
        boolean enabled,
        String quietHoursStart,
        String quietHoursEnd,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt) {

    public static final Set<String> VALID_CHANNEL_TYPES =
            Set.of("IN_APP", "EMAIL", "SMS", "WEBHOOK", "WEWORK", "DINGTALK", "FEISHU");

    public NotificationChannelConfig {
        if (id <= 0) {
            throw new IllegalArgumentException("channel id must be positive");
        }
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        channelType = normalizeChannelType(channelType);
        if (channelName == null || channelName.isBlank() || channelName.length() > 128) {
            throw new IllegalArgumentException("channelName must be 1..128 chars");
        }
        if (endpointUrl != null && !endpointUrl.isBlank()) {
            String lower = endpointUrl.trim().toLowerCase();
            if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
                throw new IllegalArgumentException("endpointUrl must start with http:// or https://");
            }
            endpointUrl = endpointUrl.trim();
        } else {
            endpointUrl = null;
        }
    }

    public static String normalizeChannelType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "IN_APP";
        }
        String normalized = raw.trim().toUpperCase();
        if (!VALID_CHANNEL_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported notification channelType: " + raw);
        }
        return normalized;
    }
}
