package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.net.ResultPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The containers of a result that still hold something the player needs. */
public final class BoxViews {
    private BoxViews() {}

    public record Label(String itemId, long count, boolean nested) {}

    /** loose: at least one needed item lies outside a shulker. labels: largest first. */
    public record BoxView(long anchor, byte span, boolean loose, List<Label> labels) {}

    public static List<BoxView> of(SearchProgress progress, ResultPacket result) {
        List<String> ids = progress.ids();
        List<BoxView> views = new ArrayList<>();
        for (ResultPacket.Container container : result.containers()) {
            List<Label> labels = new ArrayList<>();
            boolean loose = false;
            for (ResultPacket.Entry entry : container.items()) {
                String id = ids.get(entry.idIndex());
                if (progress.remaining(id) == 0) continue;
                if (entry.loose() > 0) {
                    labels.add(new Label(id, entry.loose(), false));
                    loose = true;
                }
                if (entry.nested() > 0) labels.add(new Label(id, entry.nested(), true));
            }
            if (labels.isEmpty()) continue;
            labels.sort(Comparator.comparingLong(Label::count).reversed());
            views.add(new BoxView(container.anchor(), container.span(), loose, labels));
        }
        return views;
    }
}
