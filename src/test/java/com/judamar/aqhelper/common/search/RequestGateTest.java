package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class RequestGateTest {
    private final RequestGate<String> g = new RequestGate<>(1000);

    @Test void lastRequestWinsAfterTheGap() {
        assertEquals(Optional.of("a"), g.offer("a", 0));
        assertEquals(Optional.empty(), g.offer("b", 300));
        assertEquals(Optional.empty(), g.offer("c", 600));
        assertEquals(Optional.empty(), g.poll(999));
        assertEquals(Optional.of("c"), g.poll(1000));
        assertEquals(Optional.empty(), g.poll(5000));
    }

    @Test void aHeldRequestWaitsForPoll() {
        g.hold("a");
        g.hold("b");
        assertEquals(Optional.of("b"), g.poll(0));
        assertEquals(Optional.empty(), g.poll(5000));
    }

    @Test void cancelDropsTheWaitingRequest() {
        g.offer("a", 0);
        g.offer("b", 300);
        g.cancel();
        assertEquals(Optional.empty(), g.poll(5000));
    }

    @Test void cancelDoesNotResetTheGap() {
        g.offer("a", 0);
        g.cancel();
        assertEquals(Optional.empty(), g.offer("b", 500));
    }
}
