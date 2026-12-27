package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.judamar.aqhelper.common.net.ResultPacket.HallAmount;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class HallPlaceTest {
    private static List<HallAmount> halls(long... amounts) {
        return IntStream.range(0, amounts.length).mapToObj(i -> new HallAmount(i, amounts[i])).toList();
    }

    @Test void theFirstHallThatIsEnoughWins() {
        assertEquals(new HallPlace(1, 0), HallPlace.of(halls(10, 70, 500), 64));
    }

    @Test void otherwiseTheBiggestAndHowManyMore() {
        assertEquals(new HallPlace(2, 1), HallPlace.of(halls(30, 10, 50), 64));
    }

    @Test void withoutALimitEveryHallCounts() {
        assertEquals(new HallPlace(2, 2), HallPlace.of(halls(30, 10, 50), Long.MAX_VALUE));
    }

    @Test void tiesKeepTheZoneOrder() {
        assertEquals(new HallPlace(0, 1), HallPlace.of(halls(40, 40), 64));
    }
}
