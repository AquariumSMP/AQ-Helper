package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.client.hud.MaterialHud;
import com.judamar.aqhelper.client.render.BoxRenderer;
import com.judamar.aqhelper.client.screen.ZonesScreen;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.Handshake;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.ServerMode;
import com.judamar.aqhelper.common.net.ZonePackets;
import java.util.OptionalInt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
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
            if (pressed && client.player != null) toggleRendering(client);
        });
        BoxRenderer.register();
        WithdrawWatcher.register();

        ClientPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (client, handler, buf, sender) -> {
            try {
                ServerMode mode = Handshake.decide(Protocol.VERSION, OptionalInt.of(buf.readVarInt()));
                client.execute(() -> {
                    ClientState.setMode(mode);
                    if (mode == ServerMode.SYNCED) ClientSearch.connected(client);
                });
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable handshake packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.ZONES, (client, handler, buf, sender) -> {
            try {
                ZoneSet zones = new ZoneSet(ZonePackets.readZones(buf));
                client.execute(() -> {
                    ClientState.setZones(zones);
                    ClientSearch.zonesArrived();
                });
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable zones packet: {}", e.toString());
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

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("aqhelper").then(ClientCommandManager.literal("zonas").executes(context -> {
                    Text problem = ClientState.modeProblem();
                    if (problem != null) {
                        context.getSource().sendFeedback(problem);
                        return 0;
                    }
                    // deferred: the chat screen closes itself after the command and would take this one with it
                    var client = context.getSource().getClient();
                    client.send(() -> client.setScreen(new ZonesScreen()));
                    return 1;
                }))));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            ClientState.setMode(ServerMode.PENDING);
            // a server without the mod sends no zones to replace the previous ones
            ClientState.setZones(ZoneSet.EMPTY);
            ClientSearch.reset();
            if (ClientPlayNetworking.canSend(Protocol.HANDSHAKE)) {
                ClientPlayNetworking.send(Protocol.HANDSHAKE, PacketByteBufs.create());
            } else {
                ClientState.setMode(ServerMode.NO_SERVER_MOD);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientState.setMode(ServerMode.PENDING);
            // queued behind any zones packet still waiting for the client thread
            client.execute(() -> {
                ClientState.setZones(ZoneSet.EMPTY);
                ClientSearch.reset();
                BoxRenderer.close();
                MaterialHud.close();
            });
        });
    }

    private static void toggleRendering(MinecraftClient client) {
        if (ClientSearch.rendering()) {
            ClientSearch.setRendering(false);
            return;
        }
        Text problem = ClientState.modeProblem();
        if (problem == null && ClientSearch.progress() == null) problem = Text.translatable(Msg.NO_SEARCH);
        if (problem == null && ClientState.zones().zones().isEmpty()) problem = Text.translatable(Msg.NO_ZONES);
        if (problem != null) {
            client.player.sendMessage(problem);
        } else {
            ClientSearch.setRendering(true);
        }
    }
}
