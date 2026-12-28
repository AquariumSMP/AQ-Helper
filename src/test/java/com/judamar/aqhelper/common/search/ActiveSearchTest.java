package com.judamar.aqhelper.common.search;

import static com.judamar.aqhelper.common.search.SearchProgress.fromList;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ActiveSearchTest {
    private static final String STONE = "minecraft:stone";
    private static final String DIRT = "minecraft:dirt";

    private final SearchProgress casa = fromList("casa", List.of(new ListEntry(STONE, 100, 100)), 1, Map.of());
    private final ActiveSearch search = new ActiveSearch();

    @Test
    void theListComesBackAsItWas() {
        casa.setRendering(true);
        search.setList(casa);
        search.startFree(List.of(DIRT));
        assertTrue(search.rendering());
        assertEquals(List.of(DIRT), search.ids());
        search.setRendering(false);
        assertFalse(search.rendering());
        search.endFree();
        assertTrue(search.rendering());
        assertEquals(List.of(STONE), search.ids());
    }

    @Test
    void theSiteStaysDuringAFreeSearch() {
        casa.setRendering(true);
        search.setList(casa);
        casa.setSite(List.of(40L));
        search.startFree(List.of(DIRT));
        search.setRendering(false);
        search.endFree();
        assertEquals(60, casa.remaining(STONE));
        search.setRendering(false);
        assertEquals(100, casa.remaining(STONE));
    }

    @Test
    void aListThatWasOffComesBackOff() {
        search.setList(casa);
        search.startFree(List.of(DIRT));
        search.endFree();
        assertFalse(search.rendering());
    }

    @Test
    void takingIsDiscountedFromThePausedList() {
        search.setList(casa);
        search.startFree(List.of(STONE));
        search.list().recordContainer(Map.of(), Map.of(STONE, 100L));
        assertTrue(search.wanted(STONE));
        search.endFree();
        assertFalse(search.wanted(STONE));
    }

    @Test
    void aNewListEndsTheFreeSearch() {
        search.startFree(List.of(DIRT));
        search.setList(casa);
        assertFalse(search.isFree());
    }

    @Test
    void repeatedIdsAreAskedOnce() {
        search.startFree(List.of(DIRT, DIRT));
        assertEquals(List.of(DIRT), search.ids());
    }

    @Test
    void withoutASearchNothingIsOn() {
        search.setRendering(true);
        assertFalse(search.exists());
        assertFalse(search.rendering());
    }
}
