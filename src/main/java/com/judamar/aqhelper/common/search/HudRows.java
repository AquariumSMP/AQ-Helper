package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

/** The state of each material, as translation keys and their arguments, and the rows of the list. */
public final class HudRows {
    public static final int MAX_ROWS = 15;

    private HudRows() {}

    /** In the order of the list. */
    public enum Group { HALL, RESTOCK, UNREAD, NONE, DONE }

    public record Status(Group group, Formatting color, String key, List<Object> args) {}

    public record Row(String itemId, long amount, Status status) {}

    /** none counts the materials that are nowhere; they have no row. */
    public record Panel(List<Row> rows, int hidden, int hiddenRestock, int none) {}

    /** Every material of the list, picked ones included. result is null until the server answers. */
    public static Map<String, Status> states(SearchProgress progress, @Nullable ResultPacket result) {
        List<String> ids = progress.ids();
        Map<String, Status> states = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            long remaining = progress.remaining(ids.get(i));
            Status status = remaining == 0 ? new Status(Group.DONE, Formatting.GRAY,
                            progress.missing(ids.get(i)) == 0 ? Msg.HUD_PICKED : Msg.HUD_IN_SITE, List.of())
                    : result == null ? new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_READING, List.of())
                    : status(remaining, result, result.totals().get(i));
            states.put(ids.get(i), status);
        }
        return states;
    }

    public static Panel list(SearchProgress progress, @Nullable ResultPacket result) {
        List<Row> rows = new ArrayList<>();
        int[] none = {0};
        states(progress, result).forEach((id, status) -> {
            if (status.group() == Group.NONE) none[0]++;
            else if (status.group() != Group.DONE) rows.add(new Row(id, progress.remaining(id), status));
        });
        sort(rows);
        List<Row> shown = rows.subList(0, Math.min(rows.size(), MAX_ROWS));
        List<Row> rest = rows.subList(shown.size(), rows.size());
        int restock = (int) rest.stream().filter(row -> row.status().group() == Group.RESTOCK).count();
        return new Panel(List.copyOf(shown), rest.size(), restock, none[0]);
    }

    /** Whether halls and bulks together fall short of the list. Not while something is unread: it may be there. */
    public static boolean lacksSome(SearchProgress progress, ResultPacket result) {
        Progress read = read(result);
        if (read.read() < read.total()) return false;
        List<String> ids = progress.ids();
        for (int i = 0; i < ids.size(); i++) {
            ResultPacket.Total total = result.totals().get(i);
            if (total.hallLoose() + total.hallNested() + total.bulk() < progress.remaining(ids.get(i))) return true;
        }
        return false;
    }

    /** The rows of a free search: how much the halls hold of each id. Ids that are nowhere keep their row. */
    public static Panel free(List<String> ids, @Nullable ResultPacket result) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            if (result == null) {
                rows.add(new Row(ids.get(i), 0, new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_READING, List.of())));
                continue;
            }
            ResultPacket.Total total = result.totals().get(i);
            rows.add(new Row(ids.get(i), total.hallLoose() + total.hallNested(), found(result, total)));
        }
        sort(rows);
        List<Row> shown = rows.subList(0, Math.min(rows.size(), MAX_ROWS));
        return new Panel(List.copyOf(shown), rows.size() - shown.size(), 0, 0);
    }

    private static void sort(List<Row> rows) {
        rows.sort(Comparator.comparing((Row row) -> row.status().group())
                .thenComparing(Row::amount, Comparator.reverseOrder()));
    }

    private static Status found(ResultPacket result, ResultPacket.Total total) {
        MaterialStatus status = MaterialStatus.of(1, total.hallLoose() + total.hallNested(), total.bulk(),
                result.hall(), result.bulk());
        return switch (status.kind()) {
            // no hall is ever enough alone: names the biggest one and how many more hold some
            case ENOUGH -> enough(Long.MAX_VALUE, result.hallNames(), total);
            case RESTOCK -> restock(Long.MAX_VALUE, result, total);
            case READING -> new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_READING, List.of());
            case UNREADABLE -> new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_UNREAD, List.of());
            case MISSING -> new Status(Group.NONE, Formatting.RED, Msg.HUD_NONE, List.of());
        };
    }

    /** Halls, bulks and the site of the answer together. */
    public static Progress read(ResultPacket result) {
        Progress site = result.site() == null ? new Progress(0, 0, 0) : result.site().read();
        Progress hall = result.hall();
        Progress bulk = result.bulk();
        return new Progress(hall.total() + bulk.total() + site.total(), hall.read() + bulk.read() + site.read(),
                hall.unreadable() + bulk.unreadable() + site.unreadable());
    }

    /** 0 until the server answers, 100 once nothing is pending. */
    public static int readPercent(@Nullable ResultPacket result) {
        if (result == null) return 0;
        Progress read = read(result);
        return read.pending() == 0 ? 100 : read.read() * 100 / read.total();
    }

    private static Status status(long remaining, ResultPacket result, ResultPacket.Total total) {
        long hall = total.hallLoose() + total.hallNested();
        MaterialStatus status = MaterialStatus.of(remaining, hall, total.bulk(), result.hall(), result.bulk());
        return switch (status.kind()) {
            case ENOUGH -> enough(remaining, result.hallNames(), total);
            case READING -> new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_READING, List.of());
            case UNREADABLE -> new Status(Group.UNREAD, Formatting.GRAY, Msg.HUD_UNREAD, List.of());
            case RESTOCK -> restock(status.amount(), result, total);
            case MISSING -> hall == 0 ? new Status(Group.NONE, Formatting.RED, Msg.HUD_NONE, List.of())
                    : new Status(Group.HALL, Formatting.RED, Msg.HUD_ONLY, List.of(hall));
        };
    }

    /** What to do for a material that the halls run out of. needed is what has to come from the bulk. */
    private static Status restock(long needed, ResultPacket result, ResultPacket.Total total) {
        ZonePlace place = ZonePlace.of(total.bulks(), needed);
        String bulk = result.bulkNames().get(place.zone()) + (place.more() == 0 ? "" : " +" + place.more());
        boolean several = result.bulkNames().size() > 1;
        if (total.arriving() >= 0) {
            String hall = result.hallNames().get(total.arriving());
            return several ? yellow(Msg.HUD_ARRIVING_FROM, hall, bulk) : yellow(Msg.HUD_ARRIVING, hall);
        }
        if (!total.halls().isEmpty()) {
            String hall = result.hallNames().get(ZonePlace.of(total.halls(), Long.MAX_VALUE).zone());
            return several ? yellow(Msg.HUD_EMPTY_FROM, hall, needed, bulk) : yellow(Msg.HUD_EMPTY, hall, needed);
        }
        return several ? yellow(Msg.HUD_BULK_PLACE, bulk, total.bulk()) : yellow(Msg.HUD_BULK, total.bulk());
    }

    private static Status yellow(String key, Object... args) {
        return new Status(Group.RESTOCK, Formatting.YELLOW, key, List.of(args));
    }

    private static Status enough(long remaining, List<String> hallNames, ResultPacket.Total total) {
        Formatting color = total.hallLoose() == 0 ? Formatting.GOLD : Formatting.GREEN;
        if (hallNames.size() < 2 || total.halls().isEmpty()) {
            return total.hallContainers() == 1 ? new Status(Group.HALL, color, Msg.HUD_CHEST, List.of())
                    : new Status(Group.HALL, color, Msg.HUD_CHESTS, List.of(total.hallContainers()));
        }
        ZonePlace place = ZonePlace.of(total.halls(), remaining);
        String name = hallNames.get(place.zone());
        return place.more() == 0 ? new Status(Group.HALL, color, Msg.HUD_PLACE, List.of(name))
                : new Status(Group.HALL, color, Msg.HUD_PLACE_MORE, List.of(name, place.more()));
    }
}
