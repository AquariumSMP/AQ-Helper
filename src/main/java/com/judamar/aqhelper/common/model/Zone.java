package com.judamar.aqhelper.common.model;

import java.util.List;

public record Zone(String name, ZoneType type, String dimension, List<Box> boxes) {
    public Zone {
        boxes = List.copyOf(boxes);
    }
}
