package com.judamar.aqhelper.common.model;

import static com.judamar.aqhelper.common.model.PanelPosition.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PanelPositionTest {
    @Test void leftAndRightTouchTheirEdge() {
        assertEquals(0, LEFT.x(320, 100));
        assertEquals(220, RIGHT.x(320, 100));
    }

    @Test void topMiddleAndBottom() {
        assertEquals(List.of(0, 70, 140), Stream.of(TOP_RIGHT, RIGHT, BOTTOM_RIGHT).map(p -> p.y(240, 100)).toList());
    }

    @Test void aPanelLargerThanTheWindowStartsAtTheEdge() {
        assertEquals(0, BOTTOM_LEFT.y(90, 100));
    }
}
