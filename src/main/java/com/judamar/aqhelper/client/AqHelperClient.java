package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.client.hud.MaterialHud;
import com.judamar.aqhelper.client.render.BoxRenderer;
import com.judamar.aqhelper.client.screen.TabScreen;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Site;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.Handshake;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.ServerMode;
import com.judamar.aqhelper.common.net.SitePackets;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.mojang.brigadier.Command;
import java.util.List;
import java.util.OptionalInt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class AqHelperClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MaterialHud.register();
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(
                new KeyBinding(Msg.KEY_TOGGLE, InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, Msg.KEY_CATEGORY));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (toggle.wasPressed()) pressed = true;
            ClientState.HELLO.tick();
            if (!pressed || client.player == null) return;
            // shortcut: Shift is read at the end of the tick; move to a keyboard mixin if presses get lost
            if (Screen.hasShiftDown()) {
                TabScreen.open(client, TabScreen.Tab.SEARCH);
            } else {
                toggleRendering(client);
            }
        });
        BoxRenderer.register();
        WithdrawWatcher.register();

        ClientPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (client, handler, buf, sender) -> {
            try {
                ServerMode mode = Handshake.decide(Protocol.VERSION, OptionalInt.of(buf.readVarInt()));
                client.execute(() -> {
                    if (ClientState.HELLO.answered(mode)) ClientSearch.connected(client);
                });
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable handshake packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.ZONES, (client, handler, buf, sender) -> {
            try {
                List<Zone> zones = ZonePackets.readZones(buf);
                client.execute(() -> {
                    // another version may mean something else by it
                    if (ClientState.mode() != ServerMode.SYNCED) return;
                    ClientState.setZones(new ZoneSet(zones));
                    ClientSearch.zonesArrived();
                });
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable zones packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.SITES, (client, handler, buf, sender) -> {
            try {
                List<Site> sites = SitePackets.readSites(buf);
                client.execute(() -> {
                    if (ClientState.mode() == ServerMode.SYNCED) ClientSites.received(sites);
                });
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable sites packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.RESULTS, (client, handler, buf, sender) -> {
            try {
                ResultPacket results = ResultPacket.read(buf);
                client.execute(() -> ClientSearch.received(results));
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable results packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.COUNT_RESULT, (client, handler, buf, sender) -> {
            try {
                CountPackets.Result result = CountPackets.Result.read(buf);
                client.execute(() -> ClientCount.received(result));
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable count packet: {}", e.toString());
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("aqhelper").executes(open(TabScreen.Tab.SEARCH))
                        .then(ClientCommandManager.literal("zonas").executes(open(TabScreen.Tab.ZONES)))));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            // a server without the mod sends no zones to replace the previous ones
            ClientState.setZones(ZoneSet.EMPTY);
            ClientSearch.reset();
            ClientCount.reset();
            ClientSites.reset();
            if (ClientState.HELLO.joined(ClientPlayNetworking.canSend(Protocol.HANDSHAKE))) {
                ClientPlayNetworking.send(Protocol.HANDSHAKE, PacketByteBufs.create());
            }
        });
        // behind a proxy the server's channels only arrive after JOIN
        C2SPlayChannelEvents.REGISTER.register((handler, sender, client, channels) -> {
            if (ClientState.HELLO.registered(channels.contains(Protocol.HANDSHAKE))) {
                sender.sendPacket(Protocol.HANDSHAKE, PacketByteBufs.create());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientState.HELLO.disconnected();
            // queued behind any zones packet still waiting for the client thread
            client.execute(() -> {
                ClientState.setZones(ZoneSet.EMPTY);
                ClientSearch.reset();
                ClientCount.reset();
                ClientSites.reset();
                BoxRenderer.close();
                MaterialHud.close();
            });
        });
    }

    private static Command<FabricClientCommandSource> open(TabScreen.Tab tab) {
        return context -> {
            TabScreen.open(context.getSource().getClient(), tab);
            return 1;
        };
    }

    private static void toggleRendering(MinecraftClient client) {
        if (ClientSearch.rendering()) {
            ClientSearch.setRendering(false);
            return;
        }
        Text problem = ClientState.modeProblem();
        if (problem == null && !ClientSearch.hasSearch()) problem = Text.translatable(Msg.NO_SEARCH);
        if (problem == null) problem = ClientState.searchProblem();
        if (problem != null) {
            client.player.sendMessage(problem);
        } else {
            ClientSearch.setRendering(true);
        }
    }
}
