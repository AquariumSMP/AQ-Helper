package com.judamar.aqhelper.common.search;

import static com.judamar.aqhelper.common.search.SearchProgress.fromList;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.BoxViews.Label;
import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BoxViewsTest {
    private static final String STONE = "minecraft:stone";
    private static final String LOG = "minecraft:oak_log";

    // ids() is largest first: stone is 0, oak_log is 1
    private final SearchProgress progress =
            fromList("casa", List.of(new ListEntry(LOG, 10, 10), new ListEntry(STONE, 20, 20)), 1, Map.of());

    private static ResultPacket result(ResultPacket.Entry... entries) {
        var none = new Progress(0, 0, 0);
        return new ResultPacket(1, "minecraft:overworld", false, none, none, List.of(), List.of(),
                List.of(new ResultPacket.Container(42L, (byte) 1, List.of(entries))));
    }

    private List<BoxViews.BoxView> views(ResultPacket result) {
        return BoxViews.of(progress.ids(), id -> progress.remaining(id) > 0, result);
    }

    @Test
    void looseWinsOverNested() {
        var views = views(result(new ResultPacket.Entry(0, 5, 0), new ResultPacket.Entry(1, 0, 3)));
        assertEquals(1, views.size());
        assertTrue(views.get(0).loose());
        assertEquals(42L, views.get(0).anchor());
        assertEquals((byte) 1, views.get(0).span());
    }

    @Test
    void onlyNestedIsOrange() {
        var views = views(result(new ResultPacket.Entry(1, 0, 3)));
        assertFalse(views.get(0).loose());
        assertEquals(List.of(new Label(LOG, 3, true)), views.get(0).labels());
    }

    @Test
    void completedMaterialsDoNotMakeABox() {
        progress.recordContainer(Map.of(), Map.of(STONE, 20L));
        assertTrue(views(result(new ResultPacket.Entry(0, 5, 5))).isEmpty());
    }

    @Test
    void aCompletedMaterialNeitherLabelsNorColoursTheBox() {
        progress.recordContainer(Map.of(), Map.of(STONE, 20L));
        var views = views(result(new ResultPacket.Entry(0, 5, 0), new ResultPacket.Entry(1, 0, 3)));
        assertFalse(views.get(0).loose());
        assertEquals(List.of(new Label(LOG, 3, true)), views.get(0).labels());
    }

    @Test
    void labelsAreSortedByCount() {
        var views = views(result(new ResultPacket.Entry(0, 2, 9), new ResultPacket.Entry(1, 5, 0)));
        assertEquals(List.of(new Label(STONE, 9, true), new Label(LOG, 5, false), new Label(STONE, 2, false)),
                views.get(0).labels());
    }
}
