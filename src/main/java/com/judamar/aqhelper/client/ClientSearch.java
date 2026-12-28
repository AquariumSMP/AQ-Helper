package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.common.search.ActiveSearch;
import com.judamar.aqhelper.common.search.HudRows;
import com.judamar.aqhelper.common.search.SearchProgress;
import com.judamar.aqhelper.common.storage.ProgressStore;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** The search of this connection and its last answer. Client thread only. */
public final class ClientSearch {
    private ClientSearch() {}

    private static final ProgressStore STORE =
            new ProgressStore(FabricLoader.getInstance().getConfigDir().resolve("aqhelper/progress"));

    private static @Nullable String server;
    private static final ActiveSearch search = new ActiveSearch();
    private static @Nullable ResultPacket result;
    /** The list whose first whole read was already checked for what the storage lacks. */
    private static @Nullable SearchProgress checked;
    private static boolean resumePending;
    private static int searchId;
    private static int version;

    public static void startNew(SearchProgress next) {
        search.setList(next);
        result = null;
        resumePending = false;
        WithdrawWatcher.forgetPlaced();
        setRendering(true);
    }

    /** Searches these items over the list, which keeps being discounted. */
    public static void startFree(Collection<String> ids) {
        search.startFree(ids);
        result = null;
        sendStart();
        version++;
    }

    /** Goes back to the list, on or off as it was. */
    public static void endFree() {
        if (!search.isFree()) return;
        search.endFree();
        result = null;
        if (search.rendering()) {
            sendStart();
        } else {
            sendStop();
        }
        version++;
    }

    /** Forgets the list, also the saved one. */
    public static void removeList() {
        search.setList(null);
        result = null;
        resumePending = false;
        sendStop();
        version++;
        if (server == null) return;
        try {
            STORE.delete(server);
        } catch (IOException e) {
            AqHelperMod.LOGGER.warn("AQ-Helper: could not delete the search progress", e);
        }
    }

    public static void setRendering(boolean rendering) {
        if (!search.exists()) return;
        search.setRendering(rendering);
        if (rendering) {
            sendStart();
        } else {
            sendStop();
            result = null;
        }
        progressChanged();
    }

    public static void progressChanged() {
        version++;
        SearchProgress progress = search.list();
        if (server == null || progress == null) return;
        try {
            STORE.save(server, progress);
        } catch (IOException e) {
            AqHelperMod.LOGGER.warn("AQ-Helper: could not save the search progress", e);
        }
    }

    public static boolean rendering() {
        return search.rendering();
    }

    public static boolean isFree() {
        return search.isFree();
    }

    public static boolean hasSearch() {
        return search.exists();
    }

    public static List<String> ids() {
        return search.ids();
    }

    public static boolean wanted(String id) {
        return search.wanted(id);
    }

    /** The material list, also while a free search hides it. */
    public static @Nullable SearchProgress progress() {
        return search.list();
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
        SearchProgress progress = null;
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
        search.setList(progress);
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
        search.setList(null);
        result = null;
        resumePending = false;
        version++;
    }

    static void received(ResultPacket packet) {
        if (!rendering() || packet.searchId() != searchId) return;
        int ids = search.ids().size();
        if (packet.totals().size() != ids || packet.containers().stream()
                .flatMap(c -> c.items().stream()).anyMatch(e -> e.idIndex() < 0 || e.idIndex() >= ids)) {
            return;
        }
        result = packet;
        // a free search leaves the discount of the list as it was
        if (!search.isFree()) search.list().setSite(packet.site() == null ? List.of() : packet.site().amounts());
        version++;
        askFirst();
        AqHelperMod.LOGGER.debug("AQ-Helper: results with {} containers", packet.containers().size());
    }

    /** Only once per list: later, what the player is taking out right now would look like lacking. */
    private static void askFirst() {
        SearchProgress list = search.list();
        if (isFree() || list == checked || HudRows.readPercent(result) < 100) return;
        checked = list;
        var player = MinecraftClient.getInstance().player;
        if (player != null && HudRows.lacksSome(list, result)) {
            player.sendMessage(Text.translatable(Msg.ASK_FIRST).formatted(Formatting.YELLOW));
        }
    }

    private static void sendStop() {
        ClientPlayNetworking.send(Protocol.SEARCH_STOP, PacketByteBufs.create());
    }

    private static void sendStart() {
        var ids = search.ids().stream().map(id -> Registries.ITEM.getRawId(Registries.ITEM.get(new Identifier(id))))
                .toList();
        // the server rejects an empty search, which only a hand-edited file can hold: end the one it is running
        if (ids.isEmpty()) {
            sendStop();
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        new SearchPacket(++searchId, ids, isFree() ? null : search.list().siteId()).write(buf);
        ClientPlayNetworking.send(Protocol.SEARCH_START, buf);
    }
}
