package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HelloTest {
    private final Hello hello = new Hello();

    private void ticks(int n) {
        for (int i = 0; i < n; i++) hello.tick();
    }

    @Test
    void joinWithTheChannelSaysHello() {
        assertTrue(hello.joined(true));
        assertEquals(ServerMode.PENDING, hello.mode());
    }

    @Test
    void joinWithoutTheChannelMeansNoMod() {
        assertFalse(hello.joined(false));
        assertEquals(ServerMode.NO_SERVER_MOD, hello.mode());
    }

    @Test
    void aLateRegisterSaysHello() {
        hello.joined(false);
        assertFalse(hello.registered(false));
        assertTrue(hello.registered(true));
        assertEquals(ServerMode.PENDING, hello.mode());
    }

    @Test
    void noSecondHello() {
        assertFalse(hello.registered(true));
        hello.joined(true);
        assertFalse(hello.registered(true));
        hello.answered(ServerMode.SYNCED);
        assertFalse(hello.registered(true));
        assertEquals(ServerMode.SYNCED, hello.mode());
    }

    @Test
    void noAnswerTimesOut() {
        hello.joined(true);
        ticks(Hello.TIMEOUT_TICKS - 1);
        assertEquals(ServerMode.PENDING, hello.mode());
        ticks(1);
        assertEquals(ServerMode.NO_SERVER_MOD, hello.mode());
    }

    @Test
    void aLateAnswerStillConnects() {
        hello.joined(true);
        ticks(Hello.TIMEOUT_TICKS);
        assertTrue(hello.answered(ServerMode.SYNCED));
        assertEquals(ServerMode.SYNCED, hello.mode());
        ticks(Hello.TIMEOUT_TICKS);
        assertEquals(ServerMode.SYNCED, hello.mode());
    }

    @Test
    void asecondAnswerDoesNotConnectAgain() {
        hello.joined(true);
        assertTrue(hello.answered(ServerMode.SYNCED));
        assertFalse(hello.answered(ServerMode.SYNCED));
    }

    @Test
    void nothingTimesOutWhileDisconnected() {
        hello.joined(true);
        hello.disconnected();
        ticks(Hello.TIMEOUT_TICKS);
        assertEquals(ServerMode.PENDING, hello.mode());
    }
}
