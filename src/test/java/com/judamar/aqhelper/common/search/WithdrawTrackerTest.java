package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WithdrawTrackerTest {
    private static final String STONE = "minecraft:stone";

    private final WithdrawTracker t = new WithdrawTracker();
    private final SearchProgress p =
            SearchProgress.fromList("casa", List.of(new ListEntry(STONE, 3456, 3456)), 1, Map.of());

    @Test
    void takingFromTheContainerIsDiscounted() {
        t.open(Map.of());
        assertTrue(t.close(p, Map.of(STONE, 64L), true));
        assertEquals(3392, p.remaining(STONE));
    }

    @Test
    void invalidCloseChangesNothing() {
        t.open(Map.of(STONE, 64L));
        assertFalse(t.close(p, Map.of(), false));
        assertEquals(3456, p.remaining(STONE));
        assertFalse(t.isOpen());
    }

    @Test
    void closeWithoutOpenChangesNothing() {
        assertFalse(t.close(p, Map.of(STONE, 64L), true));
        assertEquals(3456, p.remaining(STONE));
    }
}
