package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class HandshakeTest {
    @Test void noAnswerMeansNoMod()    { assertEquals(ServerMode.NO_SERVER_MOD, Handshake.decide(1, OptionalInt.empty())); }
    @Test void sameVersionIsSynced()   { assertEquals(ServerMode.SYNCED, Handshake.decide(1, OptionalInt.of(1))); }
    @Test void otherVersionIsRefused() { assertEquals(ServerMode.INCOMPATIBLE, Handshake.decide(1, OptionalInt.of(2))); }
}
