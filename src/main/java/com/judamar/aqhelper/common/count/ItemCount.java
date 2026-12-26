package com.judamar.aqhelper.common.count;

/** Items in a container: loose stacks and stacks inside its shulker boxes. */
public record ItemCount(long loose, long nested) {
    public long total() {
        return loose + nested;
    }

    public ItemCount plus(ItemCount other) {
        return new ItemCount(loose + other.loose, nested + other.nested);
    }
}
