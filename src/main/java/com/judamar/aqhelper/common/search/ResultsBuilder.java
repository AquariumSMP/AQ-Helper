package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.count.ItemCounter;
import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.ResultPacket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/** Turns the index into the answer of one search. Pure, so it can run on any thread. */
public final class ResultsBuilder {
    public static final int MAX_CONTAINERS = 2000;
    public static final int MAX_ITEMS = 32;

    private ResultsBuilder() {}

    private static final class Sum {
        long hallLoose;
        long hallNested;
        final Set<ContainerKey> hallContainers = new HashSet<>();
        final Map<Integer, Long> halls = new TreeMap<>();
        final Map<Integer, Long> bulks = new TreeMap<>();
        int arriving = -1;
    }

    private static final class Box {
        byte span;
        // idIndex -> {loose, nested}
        final Map<Integer, long[]> items = new TreeMap<>();
    }

    /** siteRead is null when the search has no site that exists. */
    public static ResultPacket build(int searchId, List<String> ids, List<ContainerRecord> records,
            List<ContainerRecord> emptied, ZoneSet zones, Progress hall, Progress bulk, @Nullable String site,
            @Nullable Progress siteRead, String dimension, double x, double y, double z) {
        List<String> hallNames = zones.names(ZoneType.HALL);
        List<String> bulkNames = zones.names(ZoneType.BULK);
        Map<String, Integer> wanted = new HashMap<>();
        List<Sum> sums = new ArrayList<>(ids.size());
        for (String id : ids) {
            wanted.put(id, sums.size());
            sums.add(new Sum());
        }

        long[] inSite = new long[ids.size()];
        Map<Long, Box> boxes = new HashMap<>();
        for (ContainerRecord record : records) {
            if (Collections.disjoint(wanted.keySet(), record.items().keySet())) continue;
            ContainerKey key = record.key();
            Optional<Zone> zone = zoneAt(zones, key);
            if (zone.isEmpty()) continue;
            // a site is only counted: nothing is taken from it, so it has no boxes
            if (zone.get().type() == ZoneType.SITE) {
                if (zone.get().name().equals(site)) {
                    record.items().forEach((id, count) -> {
                        Integer index = wanted.get(id);
                        if (index != null) inSite[index] += count.total();
                    });
                }
                continue;
            }
            boolean inHall = zone.get().type() == ZoneType.HALL;
            int zoneIndex = (inHall ? hallNames : bulkNames).indexOf(zone.get().name());
            ContainerKey anchor = inHall ? new ContainerKey(key.dimension(), record.anchor()) : null;
            Box box = null;
            // the bulk is only counted: it says whether a restock can come
            if (inHall && key.dimension().equals(dimension)) {
                box = boxes.computeIfAbsent(record.anchor(), a -> new Box());
                box.span = (byte) Math.max(box.span, record.span());
            }
            for (Map.Entry<String, ItemCount> item : record.items().entrySet()) {
                Integer index = wanted.get(item.getKey());
                if (index == null) continue;
                ItemCount count = item.getValue();
                Sum sum = sums.get(index);
                if (inHall) {
                    sum.hallLoose += count.loose();
                    sum.hallNested += count.nested();
                    sum.hallContainers.add(anchor);
                    sum.halls.merge(zoneIndex, count.total(), Long::sum);
                } else {
                    sum.bulks.merge(zoneIndex, count.total(), Long::sum);
                }
                if (box != null) {
                    long[] c = box.items.computeIfAbsent(index, i -> new long[2]);
                    c[0] += count.loose();
                    c[1] += count.nested();
                }
            }
        }

        // after the records: the bulk totals must be complete
        for (ContainerRecord record : emptied) {
            ContainerKey key = record.key();
            Optional<Zone> zone = zoneAt(zones, key);
            if (zone.isEmpty() || zone.get().type() != ZoneType.HALL) continue;
            int hallIndex = hallNames.indexOf(zone.get().name());
            // a chest of filled shulker boxes is restocked for what is inside them
            boolean filled = record.items().values().stream().anyMatch(count -> count.nested() > 0);
            for (String id : record.items().keySet()) {
                Integer index = wanted.get(id);
                if (index == null || filled && ItemCounter.isShulker(id)) continue;
                Sum sum = sums.get(index);
                if (sum.bulks.isEmpty()) continue;
                sum.arriving = sum.arriving < 0 ? hallIndex : Math.min(sum.arriving, hallIndex);
                if (!key.dimension().equals(dimension)) continue;
                Box box = boxes.computeIfAbsent(record.anchor(), a -> new Box());
                box.span = (byte) Math.max(box.span, record.span());
                box.items.putIfAbsent(index, new long[2]);
            }
        }

        List<Long> anchors = new ArrayList<>(boxes.keySet());
        boolean trimmed = anchors.size() > MAX_CONTAINERS;
        if (trimmed) {
            anchors.sort(Comparator.<Long>comparingDouble(a -> distance(a, x, y, z)).thenComparing(a -> a));
            anchors = new ArrayList<>(anchors.subList(0, MAX_CONTAINERS));
        }
        anchors.sort(null);

        return new ResultPacket(searchId, dimension, trimmed, hall, bulk, hallNames, bulkNames,
                sums.stream().map(s -> new ResultPacket.Total(s.hallLoose, s.hallNested, s.hallContainers.size(),
                        amounts(s.halls), amounts(s.bulks), s.arriving)).toList(),
                anchors.stream().map(a -> container(a, boxes.get(a))).toList(),
                siteRead == null ? null
                        : new ResultPacket.SiteStock(siteRead, Arrays.stream(inSite).boxed().toList()));
    }

    private static Optional<Zone> zoneAt(ZoneSet zones, ContainerKey key) {
        return zones.zoneAt(key.dimension(), BlockPos.unpackLongX(key.pos()), BlockPos.unpackLongY(key.pos()),
                BlockPos.unpackLongZ(key.pos()));
    }

    private static List<ResultPacket.ZoneAmount> amounts(Map<Integer, Long> zones) {
        return zones.entrySet().stream().map(e -> new ResultPacket.ZoneAmount(e.getKey(), e.getValue())).toList();
    }

    private static ResultPacket.Container container(long anchor, Box box) {
        // stable sort over an idIndex-ordered map, so ties keep that order
        List<ResultPacket.Entry> entries = box.items.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<Integer, long[]> e) -> e.getValue()[0] + e.getValue()[1])
                        .reversed())
                .limit(MAX_ITEMS)
                .map(e -> new ResultPacket.Entry(e.getKey(), clamp(e.getValue()[0]), clamp(e.getValue()[1])))
                .toList();
        return new ResultPacket.Container(anchor, box.span, entries);
    }

    private static int clamp(long count) {
        return (int) Math.min(count, Integer.MAX_VALUE);
    }

    private static double distance(long pos, double x, double y, double z) {
        double dx = BlockPos.unpackLongX(pos) + 0.5 - x;
        double dy = BlockPos.unpackLongY(pos) + 0.5 - y;
        double dz = BlockPos.unpackLongZ(pos) + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
