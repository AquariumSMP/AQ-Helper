package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.search.LabelLayout.Direction;
import com.judamar.aqhelper.common.search.LabelLayout.Size;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LabelLayoutTest {
    private static final Direction SOUTH = new Direction(0, 0, 1);

    private static List<Integer> choose(Direction look, Size size, Direction... to) {
        return LabelLayout.choose(List.of(to), look, i -> size, 12);
    }

    @Test
    void overlappingLabelsKeepTheOneNearestTheCrosshair() {
        // 100 px is half a radian; the two are 0.12 apart
        assertEquals(List.of(1),
                choose(SOUTH, new Size(100, 10), new Direction(-0.5, 0, 5), new Direction(0.1, 0, 5)));
    }

    @Test
    void labelsApartAreBothKept() {
        assertEquals(List.of(0, 1), choose(SOUTH, new Size(40, 10), new Direction(0, 0, 5), new Direction(2, 0, 5)));
    }

    @Test
    void stackedLabelsOverlapByHeight() {
        Direction low = new Direction(0, 0, 5);
        Direction high = new Direction(0, 1, 5); // about 0.2 radians up
        assertEquals(List.of(0, 1), choose(SOUTH, new Size(100, 10), low, high));
        assertEquals(List.of(0), choose(SOUTH, new Size(100, 60), low, high));
    }

    @Test
    void yawWrapsAt180Degrees() {
        assertEquals(List.of(0), choose(new Direction(0, 0, -1), new Size(100, 10),
                new Direction(0.1, 0, -5), new Direction(-0.2, 0, -5)));
    }

    @Test
    void labelsAreCentredOnTheirPoint() {
        Direction middle = new Direction(0, 0, 5);
        Direction below = new Direction(0, -1, 5);
        assertEquals(List.of(0),
                LabelLayout.choose(List.of(middle, below), SOUTH, i -> new Size(100, i == 0 ? 100 : 10), 12));
    }

    @Test
    void aColumnOfContainersAlwaysLabelsTheAimedOne() {
        Direction[] column = {new Direction(0, -1, 5), new Direction(0, 0, 5), new Direction(0, 1, 5)};
        for (int aimed = 0; aimed < 3; aimed++) {
            assertEquals(3, choose(column[aimed], new Size(150, 10), column).size());
            assertTrue(choose(column[aimed], new Size(150, 40), column).contains(aimed));
        }
    }

    @Test
    void theMaximumIsRespected() {
        List<Direction> around = new ArrayList<>();
        for (int i = 0; i < 20; i++) around.add(new Direction(Math.cos(i * 0.3), 0, Math.sin(i * 0.3)));
        assertEquals(12, LabelLayout.choose(around, SOUTH, i -> new Size(10, 10), 12).size());
    }

    @Test
    void sizeOnScreenDoesNotDependOnDistance() {
        assertEquals(0.025, LabelLayout.scale(5), 1e-9);
        assertEquals(0.005, LabelLayout.scale(1), 1e-9);
    }
}
