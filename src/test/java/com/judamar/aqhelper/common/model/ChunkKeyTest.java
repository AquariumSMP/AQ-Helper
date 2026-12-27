package com.judamar.aqhelper.common.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChunkKeyTest {
    @Test void distanceIsToTheNearestPoint() {
        ChunkKey chunk = new ChunkKey("", 2, -1);
        assertEquals(0, chunk.squaredDistance(40, -8));
        assertEquals(16384, chunk.squaredDistance(-96, -8));
        assertEquals(16384, chunk.squaredDistance(176, -8));
        assertEquals(25, chunk.squaredDistance(51, 4));
    }
}
