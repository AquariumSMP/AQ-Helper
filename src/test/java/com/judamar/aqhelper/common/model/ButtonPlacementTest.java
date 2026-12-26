package com.judamar.aqhelper.common.model;

import static com.judamar.aqhelper.common.model.ButtonPlacement.place;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.ButtonPlacement.Span;
import com.judamar.aqhelper.common.model.ButtonPlacement.Spot;
import java.util.List;
import org.junit.jupiter.api.Test;

class ButtonPlacementTest {
    @Test
    void goesBetweenTheRowAndTheMenuButton() {
        assertEquals(new Spot(278, 338, 20), place(640, 360, 110,
                List.of(new Span(12, 90), new Span(104, 80), new Span(186, 90), new Span(520, 110))));
    }

    @Test
    void movesUpWhenItDoesNotFit() {
        assertEquals(new Spot(200, 204, 14), place(320, 240, 110,
                List.of(new Span(12, 90), new Span(104, 80), new Span(186, 60), new Span(200, 110))));
    }
}
