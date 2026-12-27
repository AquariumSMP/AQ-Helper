package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.net.SearchPacket;
import java.text.Normalizer;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The items of the search tab: the ones the text matches and the ones picked. */
public final class ItemPicker {
    public record Entry(String id, String name) {}

    private record Indexed(String id, String name, String key) {}

    private static final Pattern MARKS = Pattern.compile("\\p{M}");

    private final List<Indexed> all;
    private final Set<String> chosen;
    private List<String> visible;

    public ItemPicker(List<Entry> all, Collection<String> chosen) {
        this.all = all.stream().map(e -> new Indexed(e.id(), normalize(e.name()), normalize(e.id()))).toList();
        this.chosen = new LinkedHashSet<>(chosen);
        filter("");
    }

    private static String normalize(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("")
                .toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    public void filter(String query) {
        String wanted = normalize(query);
        visible = all.stream().filter(e -> e.name().contains(wanted) || e.key().contains(wanted))
                .map(Indexed::id).toList();
    }

    public List<String> visible() {
        return visible;
    }

    public void toggle(String id) {
        if (!chosen.remove(id) && chosen.size() < SearchPacket.MAX_IDS) chosen.add(id);
    }

    public Set<String> chosen() {
        return Collections.unmodifiableSet(chosen);
    }

    /** The picked items, or else the first one shown. */
    public List<String> toSearch() {
        if (!chosen.isEmpty()) return List.copyOf(chosen);
        return visible.isEmpty() ? List.of() : List.of(visible.get(0));
    }
}
