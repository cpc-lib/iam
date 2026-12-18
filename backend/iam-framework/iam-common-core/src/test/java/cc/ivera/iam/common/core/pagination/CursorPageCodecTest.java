package cc.ivera.iam.common.core.pagination;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CursorPageCodecTest {

    @Test
    void encodeAndDecodeRoundTripPreserves64BitId() {
        long id = 900719925474099312L;
        String encoded = CursorPageCodec.encodeIdCursor(id);
        assertNotNull(encoded);
        assertEquals(id, CursorPageCodec.decodeIdCursor(encoded));
        assertNull(CursorPageCodec.decodeIdCursor(null));
        assertNull(CursorPageCodec.decodeIdCursor("   "));
    }

    @Test
    void decodeRejectsMalformedAndNonPositiveCursors() {
        assertThrows(IllegalArgumentException.class, () -> CursorPageCodec.decodeIdCursor("not-valid-base64!!!"));
        assertThrows(IllegalArgumentException.class, () -> CursorPageCodec.decodeIdCursor("YWJj"));
        assertThrows(IllegalArgumentException.class, () -> CursorPageCodec.encodeIdCursor(0L));
        assertThrows(IllegalArgumentException.class, () -> CursorPageCodec.encodeIdCursor(-5L));
    }

    @Test
    void fromPlusOneSlicesItemsAndGeneratesNextCursor() {
        List<Long> fetched = List.of(100L, 99L, 98L);
        CursorPageResult<Long> page = CursorPageResult.fromPlusOne(fetched, 2, Long::longValue);
        assertTrue(page.hasMore());
        assertEquals(List.of(100L, 99L), page.items());
        assertEquals(99L, CursorPageCodec.decodeIdCursor(page.nextCursor()));

        CursorPageResult<Long> lastPage = CursorPageResult.fromPlusOne(List.of(98L), 2, Long::longValue);
        assertFalse(lastPage.hasMore());
        assertNull(lastPage.nextCursor());
        assertEquals(List.of(98L), lastPage.items());
    }
}
