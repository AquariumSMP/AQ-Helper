package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.net.ResultPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToLongFunction;

/** The containers of a result that still hold something the player needs. */
public final class BoxViews {
    private BoxViews() {}

    public enum Kind { LOOSE, NESTED, ARRIVING }

    /** count is 0 for ARRIVING: the chest was emptied and a restock comes to it. */
    public record Label(String itemId, long count, Kind kind) {}

    /** kind: the first of those of its labels, in the order of Kind. labels: largest first. */
    public record BoxView(long anchor, byte span, Kind kind, List<Label> labels) {}

    /** ids are those of the search the result answers; needed gives 0 for what is no longer wanted. */
    public static List<BoxView> of(List<String> ids, ToLongFunction<String> needed, ResultPacket result) {
        List<BoxView> views = new ArrayList<>();
        for (ResultPacket.Container container : result.containers()) {
            List<Label> labels = new ArrayList<>();
            for (ResultPacket.Entry entry : container.items()) {
                String id = ids.get(entry.idIndex());
                long missing = needed.applyAsLong(id);
                if (missing <= 0) continue;
                if (entry.loose() > 0) labels.add(new Label(id, entry.loose(), Kind.LOOSE));
                if (entry.nested() > 0) labels.add(new Label(id, entry.nested(), Kind.NESTED));
                if (entry.loose() == 0 && entry.nested() == 0) {
                    ResultPacket.Total total = result.totals().get(entry.idIndex());
                    if (total.hallLoose() + total.hallNested() < missing) labels.add(new Label(id, 0, Kind.ARRIVING));
                }
            }
            if (labels.isEmpty()) continue;
            labels.sort(Comparator.comparingLong(Label::count).reversed());
            Kind kind = labels.stream().map(Label::kind).min(Comparator.naturalOrder()).get();
            views.add(new BoxView(container.anchor(), container.span(), kind, labels));
        }
        return views;
    }
}
