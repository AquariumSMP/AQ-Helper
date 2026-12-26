package com.judamar.aqhelper.common.model;

import static com.judamar.aqhelper.common.model.ButtonPlacement.place;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.ButtonPlacement.Span;
import com.judamar.aqhelper.common.model.ButtonPlacement.Spot;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Litematica's material list: list area y 44..height-36, menu button at height-36, bottom row at height-22. */
class ButtonPlacementTest {
    private static final int FULL = 110;
    private static final int SHORT = 50;
    private static final List<Span> ROW = List.of(new Span(12, 90), new Span(104, 80), new Span(186, 60));

    @Test
    void wideWindowWithoutBottomRow() {
        check(640, 360, List.of(), new Span(520, 110), new Spot(12, 338, 20, false));
    }

    @Test
    void fullLabelFitsInTheBottomRow() {
        check(480, 240, ROW, new Span(390, 80), new Spot(248, 218, 20, false));
    }

    @Test
    void fullLabelUnderTheMenuButton() {
        check(400, 240, ROW, new Span(310, 80), new Spot(280, 225, 14, false));
    }

    @Test
    void shortLabelOnTheNarrowestWindow() {
        check(320, 240, ROW, new Span(230, 80), new Spot(260, 225, 14, true));
    }

    @Test
    void neverLeftOfTheBottomRow() {
        check(320, 240, List.of(new Span(12, 250)), new Span(230, 80), new Spot(264, 225, 14, true));
    }

    private static void check(int width, int height, List<Span> row, Span menu, Spot expected) {
        Spot spot = place(width, height, FULL, SHORT, row, menu);
        assertEquals(expected, spot);
        int buttonWidth = spot.shortLabel() ? SHORT : FULL;
        assertTrue(spot.x() >= 0 && spot.x() + buttonWidth <= width && spot.y() + spot.height() <= height);
        assertFalse(overlap(spot, buttonWidth, 0, width, 44, height - 36), "list area");
        assertFalse(overlap(spot, buttonWidth, menu.x(), menu.width(), height - 36, height - 16), "menu button");
        for (Span other : row) {
            assertFalse(overlap(spot, buttonWidth, other.x(), other.width(), height - 22, height - 2), "bottom row");
        }
    }

    private static boolean overlap(Spot spot, int buttonWidth, int x, int width, int top, int bottom) {
        return spot.x() < x + width && x < spot.x() + buttonWidth && spot.y() < bottom && top < spot.y() + spot.height();
    }
}
