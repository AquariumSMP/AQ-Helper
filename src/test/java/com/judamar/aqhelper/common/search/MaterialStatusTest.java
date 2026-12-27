package com.judamar.aqhelper.common.search;

import static com.judamar.aqhelper.common.search.MaterialStatus.Kind.*;
import static com.judamar.aqhelper.common.search.MaterialStatus.of;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.judamar.aqhelper.common.index.Progress;
import org.junit.jupiter.api.Test;

class MaterialStatusTest {
    private static final Progress FULL = new Progress(4, 4, 0);
    private static final Progress HALF = new Progress(4, 2, 0);
    private static final Progress BAD = new Progress(4, 3, 1);

    @Test
    void statusFollowsTheTable() {
        assertEquals(new MaterialStatus(ENOUGH, 0), of(100, 100, 0, FULL, FULL));
        assertEquals(new MaterialStatus(ENOUGH, 0), of(100, 100, 0, HALF, HALF));
        assertEquals(new MaterialStatus(RESTOCK, 900), of(1200, 300, 5184, FULL, FULL));
        assertEquals(new MaterialStatus(RESTOCK, 900), of(1200, 300, 500, FULL, FULL));
        assertEquals(new MaterialStatus(MISSING, 96), of(96, 0, 0, FULL, FULL));
        assertEquals(new MaterialStatus(READING, 0), of(1200, 300, 5184, FULL, HALF));
        assertEquals(new MaterialStatus(UNREADABLE, 0), of(96, 0, 0, BAD, FULL));
    }
}
