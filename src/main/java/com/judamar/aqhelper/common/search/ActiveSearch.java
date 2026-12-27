package com.judamar.aqhelper.common.search;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** What is being searched: the material list, or a free search on top of it that leaves the list as it was. */
public final class ActiveSearch {
    private @Nullable SearchProgress list;
    // null without a free search; ordered and without repeats, which the server rejects
    private @Nullable Set<String> free;
    private boolean freeRendering;

    /** Ends the free search. */
    public void setList(@Nullable SearchProgress next) {
        list = next;
        free = null;
    }

    public void startFree(Collection<String> ids) {
        free = new LinkedHashSet<>(ids);
        freeRendering = true;
    }

    public void endFree() {
        free = null;
    }

    public boolean isFree() {
        return free != null;
    }

    public boolean exists() {
        return free != null || list != null;
    }

    public boolean rendering() {
        return free != null ? freeRendering : list != null && list.rendering();
    }

    public void setRendering(boolean rendering) {
        if (free != null) {
            freeRendering = rendering;
        } else if (list != null) {
            list.setRendering(rendering);
        }
    }

    public List<String> ids() {
        return free != null ? List.copyOf(free) : list != null ? list.ids() : List.of();
    }

    public boolean wanted(String id) {
        return free != null ? free.contains(id) : list != null && list.remaining(id) > 0;
    }

    /** The material list, also while a free search hides it. */
    public @Nullable SearchProgress list() {
        return list;
    }
}
