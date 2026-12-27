package com.judamar.aqhelper.common.search;

import static com.judamar.aqhelper.common.search.SearchProgress.fromList;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.BoxViews.Kind;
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
        return new ResultPacket(1, "minecraft:overworld", false, none, none, List.of(), List.of(), List.of(),
                List.of(new ResultPacket.Container(42L, (byte) 1, List.of(entries))));
    }

    /** With totals for both ids: the halls hold hallStone stone and no log. */
    private static ResultPacket result(long hallStone, ResultPacket.Entry... entries) {
        ResultPacket plain = result(entries);
        List<ResultPacket.Total> totals = List.of(
                new ResultPacket.Total(hallStone, 0, 0, List.of(), List.of(), -1),
                new ResultPacket.Total(0, 0, 0, List.of(), List.of(), -1));
        return new ResultPacket(1, plain.dimension(), false, plain.hall(), plain.bulk(), List.of(), List.of(), totals,
                plain.containers());
    }

    private List<BoxViews.BoxView> views(ResultPacket result) {
        return BoxViews.of(progress.ids(), progress::remaining, result);
    }

    @Test
    void looseWinsOverNested() {
        var views = views(result(new ResultPacket.Entry(0, 5, 0), new ResultPacket.Entry(1, 0, 3)));
        assertEquals(1, views.size());
        assertEquals(Kind.LOOSE, views.get(0).kind());
        assertEquals(42L, views.get(0).anchor());
        assertEquals((byte) 1, views.get(0).span());
    }

    @Test
    void onlyNestedIsOrange() {
        var views = views(result(new ResultPacket.Entry(1, 0, 3)));
        assertEquals(Kind.NESTED, views.get(0).kind());
        assertEquals(List.of(new Label(LOG, 3, Kind.NESTED)), views.get(0).labels());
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
        assertEquals(Kind.NESTED, views.get(0).kind());
        assertEquals(List.of(new Label(LOG, 3, Kind.NESTED)), views.get(0).labels());
    }

    @Test
    void anEmptiedChestHasABoxWhileTheHallsAreShort() {
        var emptied = new ResultPacket.Entry(0, 0, 0);
        var views = views(result(19, emptied));
        assertEquals(Kind.ARRIVING, views.get(0).kind());
        assertEquals(List.of(new Label(STONE, 0, Kind.ARRIVING)), views.get(0).labels());
        assertTrue(views(result(20, emptied)).isEmpty());
        assertEquals(Kind.NESTED, views(result(19, emptied, new ResultPacket.Entry(1, 0, 3))).get(0).kind());
    }

    @Test
    void labelsAreSortedByCount() {
        var views = views(result(new ResultPacket.Entry(0, 2, 9), new ResultPacket.Entry(1, 5, 0)));
        assertEquals(List.of(new Label(STONE, 9, Kind.NESTED), new Label(LOG, 5, Kind.LOOSE),
                new Label(STONE, 2, Kind.LOOSE)),
                views.get(0).labels());
    }
}
