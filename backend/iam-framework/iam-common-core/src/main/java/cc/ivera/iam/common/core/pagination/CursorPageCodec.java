package cc.ivera.iam.common.core.pagination;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Pure-Java opaque keyset cursor codec for O(log N) keyset pagination (DEF-182 ②).
 * Encodes a positive 64-bit Snowflake ID as URL-safe Base64 without padding.
 */
public final class CursorPageCodec {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 200;
    private static final String PREFIX = "id:";

    private CursorPageCodec() {
    }

    public static int normalizeLimit(Integer requestedLimit) {
        if (requestedLimit == null) {
            return DEFAULT_LIMIT;
        }
        if (requestedLimit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        return Math.min(requestedLimit, MAX_LIMIT);
    }

    public static String encodeIdCursor(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException("cursor id must be positive");
        }
        String raw = PREFIX + id;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes an opaque cursor string into a positive 64-bit ID.
     * Returns {@code null} when {@code cursor} is null or blank (first page).
     * Throws {@link IllegalArgumentException} on any malformed or non-positive cursor (Fail-Closed).
     */
    public static Long decodeIdCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        String trimmed = cursor.trim();
        if (trimmed.length() > 128) {
            throw new IllegalArgumentException("cursor is invalid");
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(trimmed);
            String raw = new String(decoded, StandardCharsets.UTF_8);
            if (!raw.startsWith(PREFIX)) {
                throw new IllegalArgumentException("cursor format is invalid");
            }
            long id = Long.parseLong(raw.substring(PREFIX.length()));
            if (id <= 0) {
                throw new IllegalArgumentException("cursor id must be positive");
            }
            return id;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("cursor is invalid", ex);
        }
    }
}
