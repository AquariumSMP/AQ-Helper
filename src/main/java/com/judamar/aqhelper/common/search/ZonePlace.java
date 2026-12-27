package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.net.ResultPacket.ZoneAmount;
import java.util.Comparator;
import java.util.List;

/** Where to go for a material: an index into the names of its zone type, and how many other zones are needed too. */
public record ZonePlace(int zone, int more) {
    /** zones must not be empty. The first zone that is enough alone, else the biggest ones until they add up. */
    public static ZonePlace of(List<ZoneAmount> zones, long needed) {
        for (ZoneAmount zone : zones) {
            if (zone.amount() >= needed) return new ZonePlace(zone.index(), 0);
        }
        List<ZoneAmount> biggest = zones.stream()
                .sorted(Comparator.comparingLong(ZoneAmount::amount).reversed()).toList();
        long sum = 0;
        int used = 0;
        while (used < biggest.size() && sum < needed) sum += biggest.get(used++).amount();
        return new ZonePlace(biggest.get(0).index(), used - 1);
    }
}
