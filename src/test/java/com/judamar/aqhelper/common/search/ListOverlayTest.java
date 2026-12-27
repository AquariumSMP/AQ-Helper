package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListOverlayTest {
    private final ListOverlay<String> overlay = new ListOverlay<>();

    @BeforeEach void setUp() {
        overlay.set(Map.of("stone", " · no hay"), " · RESTOCK: 3");
    }

    @Test void anotherListGetsNothing() {
        assertFalse(overlay.begin("casa", "torre"));
        assertEquals("", overlay.row("stone"));
        assertEquals("", overlay.title());
        assertFalse(overlay.takeDrawn());
    }

    @Test void thePanelComesBackWhenTheRowsStop() {
        assertTrue(overlay.begin("casa", "casa"));
        assertEquals(" · no hay", overlay.row("stone"));
        assertTrue(overlay.takeDrawn());
        assertFalse(overlay.takeDrawn());
    }

    @Test void theTitleAloneDoesNotHideThePanel() {
        overlay.begin("casa", "casa");
        assertEquals(" · RESTOCK: 3", overlay.title());
        assertFalse(overlay.takeDrawn());
    }

    @Test void aRowWithoutAStateStillCountsAsDrawn() {
        overlay.begin("casa", "casa");
        assertEquals("", overlay.row("dirt"));
        assertTrue(overlay.takeDrawn());
    }

    @Test void withoutASearchNothingIsAdded() {
        assertFalse(overlay.begin(null, "casa"));
        assertEquals("", overlay.row("stone"));
    }
}
