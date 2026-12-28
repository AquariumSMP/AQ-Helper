package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.net.SitePackets;
import com.judamar.aqhelper.common.zone.SiteService;
import com.judamar.aqhelper.server.AqServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

public class SiteGameTest implements FabricGameTest {
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_site_rules", tickLimit = 20000)
    public void sitesFollowTheirRules(TestContext context) {
        BlockPos chest = context.getAbsolutePos(new BlockPos(1, 2, 1));
        UUID id = UUID.randomUUID();
        // a new player for each request, so the gate never hides the rule under test
        ServerPlayerEntity ana = player(context, chest, "Ana");
        create(ana, id, chest);
        context.assertTrue(AqServer.sites().size() == 1, "Ana no pudo crearla");
        context.assertTrue(AqServer.zones().zones().isEmpty(), "la obra salió como zona");
        create(ana, UUID.randomUUID(), chest.east(3));
        context.assertTrue(AqServer.sites().size() == 1, "creó dos seguidas");

        create(player(context, chest, "Luis"), id, chest.east(3));
        context.assertTrue(AqServer.sites().size() == 1, "dos de la misma litematica");
        create(player(context, chest, "Luis"), UUID.randomUUID(), chest.east(1000));
        context.assertTrue(AqServer.sites().size() == 1, "creada de lejos");
        create(player(context, chest, "Luis"), UUID.randomUUID(), chest);
        context.assertTrue(AqServer.sites().size() == 1, "creada sobre otra");
        AqServer.handleSiteDelete(player(context, chest, "Luis"), id);
        context.assertTrue(AqServer.sites().size() == 1, "la borró quien no podía");

        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    // the gate runs on real time
                    AqServer.handleSiteDelete(ana, id);
                    context.assertTrue(AqServer.sites().isEmpty(), "Ana no pudo borrarla");
                })
                .completeIfSuccessful();
    }

    private static ServerPlayerEntity player(TestContext context, BlockPos at, String name) {
        ServerPlayerEntity player = FakePlayer.get(context.getWorld(), new GameProfile(UUID.randomUUID(), name));
        player.setPosition(at.getX(), at.getY(), at.getZ());
        return player;
    }

    private static void create(ServerPlayerEntity player, UUID id, BlockPos pos) {
        Box box = Box.of(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
        AqServer.handleSiteCreate(player, SiteService.Area.of(new SitePackets.Create(id, "Castillo", List.of(box)),
                player.getWorld().getRegistryKey().getValue().toString()));
    }
}
