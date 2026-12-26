package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PlacedShulkersTest {
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void onlyAShulkerWhereThePlayerPutOneIsNotStorage() {
        var placed = new PlacedShulkers();
        placed.add(OVERWORLD, 7);
        assertFalse(placed.isStorage(OVERWORLD, 7, true));
        assertTrue(placed.isStorage(OVERWORLD, 7, false)); // a chest that took its place
        assertTrue(placed.isStorage(OVERWORLD, 8, true));
        assertTrue(placed.isStorage("minecraft:the_nether", 7, true));
        placed.clear();
        assertTrue(placed.isStorage(OVERWORLD, 7, true));
    }
}
