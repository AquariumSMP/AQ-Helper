package com.judamar.aqhelper.common.count;

/** The shulker boxes and stacks an amount would take, to the nearest stack; (0, 0) below one stack. */
public record PackedSize(long shulkers, int stacks) {
    public static PackedSize of(long amount, int maxCount) {
        if (amount < maxCount) return new PackedSize(0, 0);
        long stacks = (amount + maxCount / 2) / maxCount;
        return new PackedSize(stacks / 27, (int) (stacks % 27));
    }
}
