package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.server.AqServer;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.OperatorEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

public class ZoneGameTest implements FabricGameTest {
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_zone_op")
    public void onlyOpsCreateZones(TestContext context) {
        ServerPlayerEntity player = FakePlayer.get(context.getWorld());
        var request = new ZonePackets.Create("Prueba", ZoneType.HALL, List.of(Box.of(0, 0, 0, 5, 5, 5)));
        AqServer.handleZoneCreate(player, request);
        context.assertTrue(AqServer.zones().zones().isEmpty(), "un jugador sin op creó una zona");
        // not addToOperators: the game test server grants op level 0
        context.getWorld().getServer().getPlayerManager().getOpList().add(new OperatorEntry(player.getGameProfile(), 2, false));
        try {
            AqServer.handleZoneCreate(player, request);
            context.assertTrue(AqServer.zones().zones().size() == 1, "el op no pudo crear la zona");
            // as another integrated server, still saving, does when it ends
            AqServer.stopping(null);
            AqServer.stopped(null);
            context.assertTrue(AqServer.zones().zones().size() == 1, "otro servidor borró las zonas de este");
            AqServer.handleZoneDelete(player, "Prueba");
            context.assertTrue(AqServer.zones().zones().isEmpty(), "el op no pudo borrar la zona");
        } finally {
            context.getWorld().getServer().getPlayerManager().removeFromOperators(player.getGameProfile());
        }
        context.complete();
    }
}
