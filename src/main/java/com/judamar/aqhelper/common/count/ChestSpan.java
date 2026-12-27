package com.judamar.aqhelper.common.count;

import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/** Box of a chest: its lower block and span 0 (single), 1 (extends to +x) or 2 (extends to +z). */
public record ChestSpan(long anchor, byte span) {
    public static ChestSpan of(long pos, @Nullable String type, @Nullable String facing) {
        ChestSpan single = new ChestSpan(pos, (byte) 0);
        // turn from facing to the other half: +1 is clockwise, -1 counterclockwise
        int turn = "left".equals(type) ? 1 : "right".equals(type) ? -1 : 0;
        if (turn == 0 || facing == null) return single;
        int quarter = switch (facing) {
            case "north" -> 0;
            case "east" -> 1;
            case "south" -> 2;
            case "west" -> 3;
            default -> -1;
        };
        if (quarter < 0) return single;
        int dx = 0;
        int dz = 0;
        switch (quarter + turn & 3) {
            case 0 -> dz = -1;
            case 1 -> dx = 1;
            case 2 -> dz = 1;
            default -> dx = -1;
        }
        long anchor = dx + dz < 0 ? BlockPos.add(pos, dx, 0, dz) : pos;
        return new ChestSpan(anchor, (byte) (dx != 0 ? 1 : 2));
    }

    /** The block of the other half, or pos itself for a single chest. */
    public long otherHalf(long pos) {
        if (pos != anchor) return anchor;
        return switch (span) {
            case 1 -> BlockPos.add(anchor, 1, 0, 0);
            case 2 -> BlockPos.add(anchor, 0, 0, 1);
            default -> anchor;
        };
    }
}
