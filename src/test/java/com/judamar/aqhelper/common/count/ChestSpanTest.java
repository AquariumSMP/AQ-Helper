package com.judamar.aqhelper.common.count;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class ChestSpanTest {
    private static final long A = BlockPos.asLong(10, 64, 10);

    @Test void bothHalvesShareAnchorAndSpan() {
        assertEquals(new ChestSpan(A, (byte) 1), ChestSpan.of(A, "left", "north"));
        assertEquals(new ChestSpan(A, (byte) 1), ChestSpan.of(BlockPos.asLong(11, 64, 10), "right", "north"));
        assertEquals(new ChestSpan(A, (byte) 2), ChestSpan.of(A, "left", "east"));
        assertEquals(new ChestSpan(A, (byte) 1), ChestSpan.of(BlockPos.asLong(11, 64, 10), "left", "south"));
        assertEquals(new ChestSpan(A, (byte) 2), ChestSpan.of(BlockPos.asLong(10, 64, 11), "left", "west"));
    }

    @Test void otherHalfIsTheOtherBlock() {
        long east = BlockPos.asLong(11, 64, 10);
        long south = BlockPos.asLong(10, 64, 11);
        assertEquals(east, new ChestSpan(A, (byte) 1).otherHalf(A));
        assertEquals(A, new ChestSpan(A, (byte) 1).otherHalf(east));
        assertEquals(south, new ChestSpan(A, (byte) 2).otherHalf(A));
        assertEquals(A, new ChestSpan(A, (byte) 2).otherHalf(south));
        assertEquals(A, new ChestSpan(A, (byte) 0).otherHalf(A));
    }

    @Test void singleOrUnknownIsOneBlock() {
        assertEquals(new ChestSpan(A, (byte) 0), ChestSpan.of(A, "single", "north"));
        assertEquals(new ChestSpan(A, (byte) 0), ChestSpan.of(A, null, null));
        assertEquals(new ChestSpan(A, (byte) 0), ChestSpan.of(A, "left", ""));
        assertEquals(new ChestSpan(A, (byte) 0), ChestSpan.of(A, "", "north"));
    }
}
