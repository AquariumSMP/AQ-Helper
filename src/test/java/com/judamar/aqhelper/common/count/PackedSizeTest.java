package com.judamar.aqhelper.common.count;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PackedSizeTest {
    @Test void shulkersAndStacksRoundedToTheNearestStack() {
        assertEquals(new PackedSize(696, 21), PackedSize.of(1_204_000, 64));
        assertEquals(new PackedSize(480, 17), PackedSize.of(830_500, 64));
        assertEquals(new PackedSize(1, 9), PackedSize.of(2310, 64));
        assertEquals(new PackedSize(0, 0), PackedSize.of(40, 64));
        assertEquals(new PackedSize(0, 0), PackedSize.of(63, 64));
        assertEquals(new PackedSize(0, 1), PackedSize.of(64, 64));
        assertEquals(new PackedSize(1, 0), PackedSize.of(1728, 64));
        assertEquals(new PackedSize(1_736_111, 3), PackedSize.of(3_000_000_000L, 64));
        assertEquals(new PackedSize(0, 1), PackedSize.of(23, 16));
        assertEquals(new PackedSize(0, 2), PackedSize.of(24, 16));
        assertEquals(new PackedSize(1, 0), PackedSize.of(432, 16));
        assertEquals(new PackedSize(0, 1), PackedSize.of(1, 1));
        assertEquals(new PackedSize(1, 3), PackedSize.of(30, 1));
    }
}
