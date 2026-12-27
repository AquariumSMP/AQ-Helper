package com.judamar.aqhelper.common.search;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** What is added to another mod's drawing of the searched list, and whether its rows were drawn. */
public final class ListOverlay<K> {
    private Map<K, String> states = Map.of();
    private String title = "";
    private boolean active;
    private boolean drawn;

    public void set(Map<K, String> states, String title) {
        this.states = states;
        this.title = title;
    }

    /** True when the list being drawn is the searched one. searched is null while nothing may be added. */
    public boolean begin(@Nullable String searched, String drawing) {
        active = drawing.equals(searched);
        return active;
    }

    public String row(K item) {
        if (!active) return "";
        drawn = true;
        return states.getOrDefault(item, "");
    }

    public String title() {
        return active ? title : "";
    }

    /** Whether rows were drawn since the last call. */
    public boolean takeDrawn() {
        boolean was = drawn;
        drawn = false;
        return was;
    }
}
