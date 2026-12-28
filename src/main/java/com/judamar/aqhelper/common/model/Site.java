package com.judamar.aqhelper.common.model;

import java.util.List;
import java.util.UUID;

/** Shared chests for one litematica. id is the one Syncmatica gives its placement. */
public record Site(UUID id, String name, UUID owner, String ownerName, String dimension, List<Box> boxes) {
    public Site {
        boxes = List.copyOf(boxes);
        // the tab shows where the first one is
        if (boxes.isEmpty()) throw new IllegalArgumentException("a site without boxes");
    }

    /** As the reader sees it. */
    public Zone zone() {
        return new Zone(id.toString(), ZoneType.SITE, dimension, boxes);
    }
}
