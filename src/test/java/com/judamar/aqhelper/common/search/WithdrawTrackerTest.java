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
    void takingIsDiscountedWhileTheContainerIsOpen() {
        t.open(p, Map.of());
        assertTrue(t.update(p, Map.of(STONE, 64L)));
        assertEquals(3392, p.remaining(STONE));
        assertFalse(t.update(p, Map.of(STONE, 64L)));
        assertTrue(t.update(p, Map.of(STONE, 128L)));
        assertEquals(3328, p.remaining(STONE));
        // put back, or a click the server refused
        assertTrue(t.update(p, Map.of()));
        assertEquals(3456, p.remaining(STONE));
    }

    @Test
    void leavingOwnItemsAndTakingThemBackIsNotWithdrawing() {
        t.open(p, Map.of(STONE, 64L));
        t.update(p, Map.of());
        t.update(p, Map.of(STONE, 64L));
        assertEquals(3456, p.remaining(STONE));
    }

    @Test
    void aChangeFromElsewhereIsKept() {
        t.open(p, Map.of());
        t.update(p, Map.of(STONE, 128L));
        p.recordContainer(Map.of(STONE, 28L), Map.of());
        t.rebase();
        t.update(p, Map.of(STONE, 192L));
        assertEquals(3456 - 192 + 28, p.remaining(STONE));
    }

    @Test
    void closedOrWithAnotherListChangesNothing() {
        assertFalse(t.update(p, Map.of(STONE, 64L)));
        t.open(p, Map.of());
        assertFalse(t.update(null, Map.of(STONE, 64L)));
        t.close();
        assertFalse(t.isOpen());
        assertFalse(t.update(p, Map.of(STONE, 64L)));
        assertEquals(3456, p.remaining(STONE));
    }
}
