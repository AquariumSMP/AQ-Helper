package com.judamar.aqhelper.common.search;

import com.google.gson.JsonObject;
import com.judamar.aqhelper.common.net.SearchPacket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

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
    private @Nullable UUID siteId;
    // not saved: only a server answer keeps it up to date
    private final Map<String, Long> site = new LinkedHashMap<>();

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
        site.keySet().removeIf(exists.negate());
    }

    /** The Syncmatica id of the litematica, or null when it is not shared. Saved as "site". */
    public @Nullable UUID siteId() {
        return siteId;
    }

    public void setSiteId(@Nullable UUID id) {
        siteId = id;
    }

    /** What the site holds of each of {@link #ids}, in that order; empty when there is none. Not saved. */
    public void setSite(List<Long> amounts) {
        site.clear();
        List<String> ids = ids();
        for (int i = 0; i < amounts.size(); i++) site.put(ids.get(i), amounts.get(i));
    }

    /** What the site holds of it, needed or not. */
    public long inSite(String id) {
        return site.getOrDefault(id, 0L);
    }

    /** Still to bring if there were no site. */
    public long missing(String id) {
        return Math.max(0, needed.getOrDefault(id, 0L) - withdrawn.getOrDefault(id, 0L));
    }

    public long remaining(String id) {
        return Math.max(0, missing(id) - inSite(id));
    }

    /** The items the site spares: of each material, only what is needed. */
    public long discount() {
        return needed.keySet().stream().mapToLong(id -> Math.min(missing(id), inSite(id))).sum();
    }

    public boolean truncated() {
        return truncated;
    }

    public boolean rendering() {
        return rendering;
    }

    public void setRendering(boolean rendering) {
        this.rendering = rendering;
        // nothing keeps them up to date any more
        if (!rendering) site.clear();
    }

    /** The player's inventory on opening and on closing a container. Returns whether anything wanted moved. */
    public boolean recordContainer(Map<String, Long> before, Map<String, Long> after) {
        return recordSince(withdrawn(), before, after);
    }

    Map<String, Long> withdrawn() {
        return Map.copyOf(withdrawn);
    }

    /** The same while the container is still open. base is what was withdrawn on opening it. */
    boolean recordSince(Map<String, Long> base, Map<String, Long> before, Map<String, Long> after) {
        boolean changed = false;
        for (String id : needed.keySet()) {
            long taken = after.getOrDefault(id, 0L) - before.getOrDefault(id, 0L);
            // the need never goes above what the list asked for at the start
            long now = Math.max(-carried.getOrDefault(id, 0L), base.getOrDefault(id, 0L) + taken);
            if (now == withdrawn.getOrDefault(id, 0L)) continue;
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
        if (siteId != null) json.addProperty("site", siteId.toString());
        return json;
    }

    /** Throws a RuntimeException on anything that is not what {@link #toJson} writes. */
    public static SearchProgress fromJson(JsonObject json) {
        Map<String, Long> needed = new LinkedHashMap<>();
        json.getAsJsonObject("needed").entrySet().forEach(e -> needed.put(e.getKey(), e.getValue().getAsLong()));
        SearchProgress progress = new SearchProgress(json.get("name").getAsString(),
                json.get("truncated").getAsBoolean(), needed);
        progress.rendering = json.get("rendering").getAsBoolean();
        if (json.has("site")) progress.siteId = UUID.fromString(json.get("site").getAsString());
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
