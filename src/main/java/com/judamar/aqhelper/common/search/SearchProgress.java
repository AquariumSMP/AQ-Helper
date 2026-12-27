package com.judamar.aqhelper.common.search;

import com.google.gson.JsonObject;
import com.judamar.aqhelper.common.net.SearchPacket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** What one material list still needs: a snapshot, plus what the player has taken out of containers since. */
public final class SearchProgress {
    public record ListEntry(String id, long total, long missing) {}

    private final String name;
    private final boolean truncated;
    // largest first; the order is the one of the ids on the wire
    private final Map<String, Long> needed;
    private final Map<String, Long> withdrawn = new LinkedHashMap<>();
    /** What the player carried of the needed ids when the search started. */
    private final Map<String, Long> carried = new LinkedHashMap<>();
    private boolean rendering;

    private SearchProgress(String name, boolean truncated, Map<String, Long> needed) {
        this.name = name;
        this.truncated = truncated;
        this.needed = needed;
    }

    public static SearchProgress fromList(String name, List<ListEntry> entries, int multiplier,
            Map<String, Long> carried) {
        Map<String, Long> wanted = new LinkedHashMap<>();
        for (ListEntry entry : entries) {
            wanted.merge(entry.id(), (multiplier - 1L) * entry.total() + entry.missing(), Long::sum);
        }
        wanted.replaceAll((id, n) -> n - carried.getOrDefault(id, 0L));
        List<Map.Entry<String, Long>> open = new ArrayList<>(wanted.entrySet());
        open.removeIf(e -> e.getValue() <= 0);
        open.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        Map<String, Long> needed = new LinkedHashMap<>();
        open.stream().limit(SearchPacket.MAX_IDS).forEach(e -> needed.put(e.getKey(), e.getValue()));
        SearchProgress progress = new SearchProgress(name, open.size() > SearchPacket.MAX_IDS, needed);
        needed.keySet().forEach(id -> {
            long n = carried.getOrDefault(id, 0L);
            if (n > 0) progress.carried.put(id, n);
        });
        return progress;
    }

    public String name() {
        return name;
    }

    public List<String> ids() {
        return List.copyOf(needed.keySet());
    }

    /** Forgets the ids that fail the test, such as items of a mod that is gone. */
    public void retainIds(Predicate<String> exists) {
        needed.keySet().removeIf(exists.negate());
        withdrawn.keySet().removeIf(exists.negate());
        carried.keySet().removeIf(exists.negate());
    }

    public long remaining(String id) {
        return Math.max(0, needed.getOrDefault(id, 0L) - withdrawn.getOrDefault(id, 0L));
    }

    public boolean truncated() {
        return truncated;
    }

    public boolean rendering() {
        return rendering;
    }

    public void setRendering(boolean rendering) {
        this.rendering = rendering;
    }

    /** The player's inventory on opening and on closing a container. Returns whether anything wanted moved. */
    public boolean recordContainer(Map<String, Long> before, Map<String, Long> after) {
        boolean changed = false;
        for (String id : needed.keySet()) {
            long taken = after.getOrDefault(id, 0L) - before.getOrDefault(id, 0L);
            long old = withdrawn.getOrDefault(id, 0L);
            // what was not carried at the start never came out of storage: depositing it raises nothing
            long now = Math.max(-carried.getOrDefault(id, 0L), old + taken);
            if (now == old) continue;
            withdrawn.put(id, now);
            changed = true;
        }
        return changed;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("name", name);
        json.addProperty("rendering", rendering);
        json.addProperty("truncated", truncated);
        json.add("needed", object(needed));
        json.add("withdrawn", object(withdrawn));
        json.add("carried", object(carried));
        return json;
    }

    /** Throws a RuntimeException on anything that is not what {@link #toJson} writes. */
    public static SearchProgress fromJson(JsonObject json) {
        Map<String, Long> needed = new LinkedHashMap<>();
        json.getAsJsonObject("needed").entrySet().forEach(e -> needed.put(e.getKey(), e.getValue().getAsLong()));
        SearchProgress progress = new SearchProgress(json.get("name").getAsString(),
                json.get("truncated").getAsBoolean(), needed);
        progress.rendering = json.get("rendering").getAsBoolean();
        json.getAsJsonObject("withdrawn").entrySet()
                .forEach(e -> progress.withdrawn.put(e.getKey(), e.getValue().getAsLong()));
        json.getAsJsonObject("carried").entrySet()
                .forEach(e -> progress.carried.put(e.getKey(), e.getValue().getAsLong()));
        return progress;
    }

    private static JsonObject object(Map<String, Long> map) {
        JsonObject json = new JsonObject();
        map.forEach(json::addProperty);
        return json;
    }
}
