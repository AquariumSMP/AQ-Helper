package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.common.search.SearchProgress;
import com.judamar.aqhelper.common.storage.ProgressStore;
import java.io.IOException;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** The search of this connection and its last answer. Client thread only. */
public final class ClientSearch {
    private ClientSearch() {}

    private static final ProgressStore STORE =
            new ProgressStore(FabricLoader.getInstance().getConfigDir().resolve("aqhelper/progress"));

    private static @Nullable String server;
    private static @Nullable SearchProgress progress;
    private static @Nullable ResultPacket result;
    private static boolean resumePending;
    private static int searchId;
    private static int version;

    public static void startNew(SearchProgress next) {
        progress = next;
        result = null;
        resumePending = false;
        WithdrawWatcher.forgetPlaced();
        setRendering(true);
    }

    public static void setRendering(boolean rendering) {
        if (progress == null) return;
        progress.setRendering(rendering);
        if (rendering) {
            sendStart();
        } else {
            ClientPlayNetworking.send(Protocol.SEARCH_STOP, PacketByteBufs.create());
            result = null;
        }
        progressChanged();
    }

    public static void progressChanged() {
        version++;
        if (server == null || progress == null) return;
        try {
            STORE.save(server, progress);
        } catch (IOException e) {
            AqHelperMod.LOGGER.warn("AQ-Helper: could not save the search progress", e);
        }
    }

    public static boolean rendering() {
        return progress != null && progress.rendering();
    }

    public static @Nullable SearchProgress progress() {
        return progress;
    }

    public static @Nullable ResultPacket result() {
        return result;
    }

    /** Goes up with every change of the progress or the result. */
    public static int version() {
        return version;
    }

    /** The server has the mod: bring back what was saved for it. */
    static void connected(MinecraftClient client) {
        // the answer can be handled after a disconnect
        if (client.player == null) return;
        var entry = client.getCurrentServerEntry();
        String key = entry != null ? entry.address
                : client.getServer() != null ? "local-"
                        // the folder: two worlds can share their name
                        + client.getServer().getSavePath(WorldSavePath.ROOT).normalize().getFileName()
                : "unknown";
        // two accounts of one instance must not share it
        key += "-" + client.player.getUuid();
        try {
            progress = STORE.load(key).orElse(null);
            server = key;
            if (progress != null) progress.retainIds(ClientSearch::isItem);
        } catch (RuntimeException e) {
            // the unreadable file is still in place: saving would overwrite it
            AqHelperMod.LOGGER.warn("AQ-Helper: the search progress of this server will not be saved", e);
            progress = null;
            server = null;
        }
        // a proxy can change server without a disconnect: the old answer belongs to another list
        result = null;
        resumePending = progress != null;
        version++;
    }

    private static boolean isItem(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier != null && Registries.ITEM.containsId(identifier)
                && !isAir(Registries.ITEM.get(identifier));
    }

    /** Some mods, such as Visible Barriers, give the air blocks an item, and Litematica then lists them. */
    public static boolean isAir(Item item) {
        return item == Items.AIR || item instanceof BlockItem block && block.getBlock().getDefaultState().isAir();
    }

    static void zonesArrived() {
        if (!resumePending || ClientState.zones().zones().isEmpty()) return;
        resumePending = false;
        if (rendering()) sendStart();
    }

    static void reset() {
        WithdrawWatcher.forgetPlaced();
        WithdrawWatcher.forgetWorld();
        server = null;
        progress = null;
        result = null;
        resumePending = false;
        version++;
    }

    static void received(ResultPacket packet) {
        if (!rendering() || packet.searchId() != searchId) return;
        int ids = progress.ids().size();
        if (packet.totals().size() != ids || packet.containers().stream()
                .flatMap(c -> c.items().stream()).anyMatch(e -> e.idIndex() < 0 || e.idIndex() >= ids)) {
            return;
        }
        result = packet;
        version++;
        AqHelperMod.LOGGER.debug("AQ-Helper: results with {} containers", packet.containers().size());
    }

    private static void sendStart() {
        var ids = progress.ids().stream().map(id -> Registries.ITEM.getRawId(Registries.ITEM.get(new Identifier(id))))
                .toList();
        // the server rejects an empty search; only a hand-edited file can hold one
        if (ids.isEmpty()) return;
        PacketByteBuf buf = PacketByteBufs.create();
        new SearchPacket(++searchId, ids).write(buf);
        ClientPlayNetworking.send(Protocol.SEARCH_START, buf);
    }
}
