package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.net.ResultPacket.HallAmount;
import java.util.Comparator;
import java.util.List;

/** Where to go for a material: an index into the hall names, and how many other halls are needed too. */
public record HallPlace(int hall, int more) {
    /** halls must not be empty. The first hall that is enough alone, else the biggest ones until they add up. */
    public static HallPlace of(List<HallAmount> halls, long needed) {
        for (HallAmount hall : halls) {
            if (hall.amount() >= needed) return new HallPlace(hall.index(), 0);
        }
        List<HallAmount> biggest = halls.stream()
                .sorted(Comparator.comparingLong(HallAmount::amount).reversed()).toList();
        long sum = 0;
        int used = 0;
        while (used < biggest.size() && sum < needed) sum += biggest.get(used++).amount();
        return new HallPlace(biggest.get(0).index(), used - 1);
    }
}
