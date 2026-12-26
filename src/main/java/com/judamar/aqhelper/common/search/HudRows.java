package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The rows of the material list, as translation keys and their arguments. */
public final class HudRows {
    public static final int MAX_ROWS = 15;

    private HudRows() {}

    public record Row(String itemId, long remaining, String key, List<Object> args) {}

    /** Every open material, most remaining first. result is null until the server answers. */
    public static List<Row> build(SearchProgress progress, @Nullable ResultPacket result) {
        List<String> ids = progress.ids();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            long remaining = progress.remaining(id);
            if (remaining == 0) continue;
            rows.add(result == null ? new Row(id, remaining, Msg.HUD_READING, List.of("hall", 0L))
                    : row(id, remaining, result, result.totals().get(i)));
        }
        rows.sort(Comparator.comparingLong(Row::remaining).reversed());
        return rows;
    }

    private static Row row(String id, long remaining, ResultPacket result, ResultPacket.Total total) {
        long hall = total.hallLoose() + total.hallNested();
        String label = label(result.hallNames(), total.hallIndexes());
        MaterialStatus status = MaterialStatus.of(remaining, hall, total.bulk(), result.hall(), result.bulk());
        return switch (status.kind()) {
            case ENOUGH -> total.hallLoose() == 0 ? new Row(id, remaining, Msg.HUD_HALL_SHULKER, List.of(label))
                    : total.hallContainers() == 1 ? new Row(id, remaining, Msg.HUD_HALL_ONE, List.of(label))
                    : new Row(id, remaining, Msg.HUD_HALL_MANY, List.of(label, total.hallContainers()));
            case READING -> new Row(id, remaining, Msg.HUD_READING, List.of(label, hall));
            case UNREADABLE -> new Row(id, remaining, Msg.HUD_UNREADABLE,
                    List.of(result.hall().unreadable() + result.bulk().unreadable()));
            case RESTOCK -> new Row(id, remaining, Msg.HUD_RESTOCK,
                    List.of(label, hall, total.bulk(), status.amount()));
            case MISSING -> hall == 0 ? new Row(id, remaining, Msg.HUD_NONE, List.of())
                    : new Row(id, remaining, Msg.HUD_MISSING, List.of(label, hall, status.amount()));
        };
    }

    private static String label(List<String> hallNames, List<Integer> indexes) {
        if (hallNames.size() < 2 || indexes.isEmpty()) return "hall";
        // the indexes come from the network
        return "hall " + String.join(", ", indexes.stream()
                .filter(i -> i >= 0 && i < hallNames.size()).map(hallNames::get).toList());
    }
}
