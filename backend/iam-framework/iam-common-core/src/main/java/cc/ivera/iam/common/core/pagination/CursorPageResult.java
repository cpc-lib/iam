package cc.ivera.iam.common.core.pagination;

import java.util.List;
import java.util.Objects;
import java.util.function.ToLongFunction;

/**
 * Standard keyset cursor pagination envelope (DEF-182 ②).
 */
public record CursorPageResult<T>(
        List<T> items,
        String nextCursor,
        boolean hasMore,
        int limit) {

    public CursorPageResult {
        items = items == null ? List.of() : List.copyOf(items);
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
    }

    /**
     * Builds a {@link CursorPageResult} from a {@code limit + 1} query result.
     */
    public static <T> CursorPageResult<T> fromPlusOne(
            List<T> fetched,
            int limit,
            ToLongFunction<T> idExtractor) {
        Objects.requireNonNull(idExtractor, "idExtractor must not be null");
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        if (fetched == null || fetched.isEmpty()) {
            return new CursorPageResult<>(List.of(), null, false, limit);
        }
        boolean hasMore = fetched.size() > limit;
        List<T> pageItems = hasMore ? fetched.subList(0, limit) : fetched;
        String nextCursor = hasMore
                ? CursorPageCodec.encodeIdCursor(idExtractor.applyAsLong(pageItems.get(pageItems.size() - 1)))
                : null;
        return new CursorPageResult<>(pageItems, nextCursor, hasMore, limit);
    }
}
