package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.judamar.aqhelper.common.net.ResultPacket.ZoneAmount;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ZonePlaceTest {
    private static List<ZoneAmount> halls(long... amounts) {
        return IntStream.range(0, amounts.length).mapToObj(i -> new ZoneAmount(i, amounts[i])).toList();
    }

    @Test void theFirstHallThatIsEnoughWins() {
        assertEquals(new ZonePlace(1, 0), ZonePlace.of(halls(10, 70, 500), 64));
    }

    @Test void otherwiseTheBiggestAndHowManyMore() {
        assertEquals(new ZonePlace(2, 1), ZonePlace.of(halls(30, 10, 50), 64));
    }

    @Test void withoutALimitEveryHallCounts() {
        assertEquals(new ZonePlace(2, 2), ZonePlace.of(halls(30, 10, 50), Long.MAX_VALUE));
    }

    @Test void tiesKeepTheZoneOrder() {
        assertEquals(new ZonePlace(0, 1), ZonePlace.of(halls(40, 40), 64));
    }
}
