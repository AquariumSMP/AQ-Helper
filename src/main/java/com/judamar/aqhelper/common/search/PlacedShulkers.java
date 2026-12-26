package com.judamar.aqhelper.common.search;

import java.util.HashSet;
import java.util.Set;

/** Where the player has put down shulker boxes: what is in them was discounted when they left the storage. */
public final class PlacedShulkers {
    private record Spot(String dimension, long pos) {}

    private final Set<Spot> spots = new HashSet<>();

    public void add(String dimension, long pos) {
        spots.add(new Spot(dimension, pos));
    }

    /** False only for a shulker box standing where the player put one. */
    public boolean isStorage(String dimension, long pos, boolean shulkerBox) {
        return !shulkerBox || !spots.contains(new Spot(dimension, pos));
    }

    public void clear() {
        spots.clear();
    }
}
