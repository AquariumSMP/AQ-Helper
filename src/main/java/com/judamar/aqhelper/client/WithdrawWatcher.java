package com.judamar.aqhelper.client;

import com.judamar.aqhelper.client.mixin.ClientWorldAccessor;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.search.PlacedShulkers;
import com.judamar.aqhelper.common.search.SearchProgress;
import com.judamar.aqhelper.common.search.WithdrawTracker;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** Watches the containers the player opens and discounts what is taken out of the ones in a zone. */
public final class WithdrawWatcher {
    private WithdrawWatcher() {}

    private static final int MAX_OPEN_TICKS = 100;
    /** Counting the shulkers of a full inventory and saving the list is too much for every tick. */
    private static final int UPDATE_TICKS = 4;

    private static final WithdrawTracker TRACKER = new WithdrawTracker();
    private static final PlacedShulkers PLACED = new PlacedShulkers();
    /** Shulker boxes put down in a site, until the server answers for them. */
    private static final Map<BlockPos, Placed> IN_SITE = new HashMap<>();

    private record Placed(int sequence, Map<String, Long> contents) {}

    private static @Nullable BlockPos usedPos;
    private static int usedAge;

    // what was decided for the last container screen: it can be initialised again long after the click
    private static @Nullable Screen screen;
    private static @Nullable ClientPlayerEntity opener;
    private static boolean inHall;
    private static boolean tracked;

    static void register() {
        // after a portal or a respawn the old player would keep its whole world alive
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (opener != null && opener != client.player) forgetWorld();
            if (TRACKER.isOpen() && client.player != null && client.player.age % UPDATE_TICKS == 0
                    && client.currentScreen == screen && screen instanceof HandledScreen<?> handled) {
                update(client, handled.getScreenHandler());
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            // singleplayer also fires this on the server thread
            if (!world.isClient || player.isSpectator()) return ActionResult.PASS;
            usedPos = hit.getBlockPos().toImmutable();
            usedAge = player.age;
            ItemStack stack = player.getStackInHand(hand);
            if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock) {
                ItemPlacementContext placement = new ItemPlacementContext(player, hand, stack, hit);
                if (placement.canPlace()) {
                    BlockPos pos = placement.getBlockPos().toImmutable();
                    if (isZoned(ClientSites.zones(), dimension(world), pos)) {
                        // the interaction this click is about to send takes the next sequence
                        int sequence = ((ClientWorldAccessor) world).aqhelper$pendingUpdates().getSequence() + 1;
                        IN_SITE.put(pos, new Placed(sequence, InventoryCounts.ofOne(stack)));
                    } else {
                        PLACED.add(dimension(world), pos.asLong());
                    }
                }
            }
            return ActionResult.PASS;
        });
        // the screen of a chest boat or minecart is not the one of the block clicked before
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient) usedPos = null;
            return ActionResult.PASS;
        });
        ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
            if (client.player == null || !(opened instanceof HandledScreen<?> handled)) return;
            ScreenHandler handler = handled.getScreenHandler();
            if (!(handler instanceof GenericContainerScreenHandler || handler instanceof ShulkerBoxScreenHandler
                    || handler instanceof HopperScreenHandler)) {
                return;
            }
            if (screen != opened) decide(client, opened);
            // Fabric renews the screen's events on every init, a resize included
            ScreenEvents.remove(opened).register(removed -> closed(client, handler));
            if (tracked && !TRACKER.isOpen() && ClientSearch.progress() != null) {
                // the cursor is not empty when the screen comes back from another mod's one
                TRACKER.open(ClientSearch.progress(),
                        InventoryCounts.of(client.player, handler.getCursorStack()));
            }
        });
    }

    /** Whether the screen on display is the one of a container in a hall. */
    public static boolean hallContainerOpen() {
        return inHall && MinecraftClient.getInstance().currentScreen == screen;
    }

    /** The server's blocks are in the world now: a placement it refused is not standing any more. */
    public static void acknowledged(ClientWorld world, int sequence) {
        IN_SITE.entrySet().removeIf(entry -> {
            if (entry.getValue().sequence() > sequence) return false;
            SearchProgress list = ClientSearch.progress();
            // the site counts it now, so it is no longer taken
            if (list != null && world.getBlockState(entry.getKey()).getBlock() instanceof ShulkerBoxBlock
                    && list.recordContainer(entry.getValue().contents(), Map.of())) {
                TRACKER.rebase();
                ClientSearch.progressChanged();
            }
            return true;
        });
    }

    static void forgetPlaced() {
        PLACED.clear();
        IN_SITE.clear();
    }

    /** Lets go of the screen and the player, which hold the world they belong to. */
    static void forgetWorld() {
        screen = null;
        opener = null;
        usedPos = null;
        inHall = false;
        tracked = false;
        IN_SITE.clear();
    }

    private static void decide(MinecraftClient client, Screen opened) {
        // left open by another screen: its snapshot is not the one of this container
        TRACKER.close();
        screen = opened;
        opener = client.player;
        inHall = false;
        tracked = false;
        BlockPos pos = usedPos;
        // one click opens one screen
        usedPos = null;
        int ticks = client.player.age - usedAge;
        if (pos == null || ticks < 0 || ticks > MAX_OPEN_TICKS) return;
        World world = client.world;
        BlockState state = world.getBlockState(pos);
        boolean shulker = state.getBlock() instanceof ShulkerBoxBlock;
        String dimension = dimension(world);
        // the hoppers of a hall are not counted
        boolean hopper = state.getBlock() instanceof HopperBlock
                && (isZoned(ClientSites.zones(), dimension, pos)
                        || isIn(ZoneType.BULK, dimension, pos));
        if (!(shulker || hopper || state.getBlock() instanceof ChestBlock
                || state.getBlock() instanceof BarrelBlock)) return;
        inHall = isIn(ZoneType.HALL, dimension, pos) || isIn(ZoneType.HALL, dimension, otherHalf(state, pos));
        // bulks and sites have no highlighted slots, but what goes in and out of them counts
        tracked = (isZoned(ClientState.zones(), state, dimension, pos) || isZoned(ClientSites.zones(), state, dimension, pos))
                && PLACED.isStorage(dimension, pos.asLong(), shulker);
    }

    private static void closed(MinecraftClient client, ScreenHandler handler) {
        if (!TRACKER.isOpen()) return;
        update(client, handler);
        TRACKER.close();
    }

    private static void update(MinecraftClient client, ScreenHandler handler) {
        ClientPlayerEntity player = client.player;
        // on a lost connection the server drops the cursor stack instead of giving it back
        boolean valid = player != null && player == opener && player.isAlive()
                && player.networkHandler.getConnection().isOpen();
        if (!valid) return;
        // the server returns the cursor stack to the inventory after the screen is gone
        Map<String, Long> now = InventoryCounts.of(player, handler.getCursorStack());
        if (TRACKER.update(ClientSearch.progress(), now)) ClientSearch.progressChanged();
    }

    /** Either half of a double chest. */
    private static boolean isZoned(ZoneSet zones, BlockState state, String dimension, BlockPos pos) {
        return isZoned(zones, dimension, pos) || isZoned(zones, dimension, otherHalf(state, pos));
    }

    /** The same position when it is not a double chest. */
    private static BlockPos otherHalf(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE
                ? pos.offset(ChestBlock.getFacing(state)) : pos;
    }

    private static boolean isIn(ZoneType type, String dimension, BlockPos pos) {
        return ClientState.zones().zoneAt(dimension, pos.getX(), pos.getY(), pos.getZ())
                .filter(zone -> zone.type() == type).isPresent();
    }

    private static boolean isZoned(ZoneSet zones, String dimension, BlockPos pos) {
        return zones.zoneAt(dimension, pos.getX(), pos.getY(), pos.getZ()).isPresent();
    }

    private static String dimension(World world) {
        return world.getRegistryKey().getValue().toString();
    }
}
