package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.search.PlacedShulkers;
import com.judamar.aqhelper.common.search.WithdrawTracker;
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

    private static final WithdrawTracker TRACKER = new WithdrawTracker();
    private static final PlacedShulkers PLACED = new PlacedShulkers();

    private static @Nullable BlockPos usedPos;
    private static int usedAge;

    // what was decided for the last container screen: it can be initialised again long after the click
    private static @Nullable Screen screen;
    private static @Nullable ClientPlayerEntity opener;
    private static boolean inZone;
    private static boolean tracked;

    static void register() {
        // after a portal or a respawn the old player would keep its whole world alive
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (opener != null && opener != client.player) forgetWorld();
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            // singleplayer also fires this on the server thread
            if (!world.isClient || player.isSpectator()) return ActionResult.PASS;
            usedPos = hit.getBlockPos().toImmutable();
            usedAge = player.age;
            ItemStack stack = player.getStackInHand(hand);
            if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock) {
                ItemPlacementContext placement = new ItemPlacementContext(player, hand, stack, hit);
                if (placement.canPlace()) PLACED.add(dimension(world), placement.getBlockPos().asLong());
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
                TRACKER.open(InventoryCounts.of(client.player, handler.getCursorStack()));
            }
        });
    }

    /** Whether the screen on display is the one of a container in a zone. */
    public static boolean zoneContainerOpen() {
        return inZone && MinecraftClient.getInstance().currentScreen == screen;
    }

    static void forgetPlaced() {
        PLACED.clear();
    }

    /** Lets go of the screen and the player, which hold the world they belong to. */
    static void forgetWorld() {
        screen = null;
        opener = null;
        usedPos = null;
        inZone = false;
        tracked = false;
    }

    private static void decide(MinecraftClient client, Screen opened) {
        // left open by another screen: its snapshot is not the one of this container
        TRACKER.close(null, Map.of(), false);
        screen = opened;
        opener = client.player;
        inZone = false;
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
                && ClientState.zones().zoneAt(dimension, pos.getX(), pos.getY(), pos.getZ())
                        .filter(zone -> zone.type() == ZoneType.BULK).isPresent();
        if (!(shulker || hopper || state.getBlock() instanceof ChestBlock
                || state.getBlock() instanceof BarrelBlock)) return;
        inZone = isZoned(dimension, pos) || state.getBlock() instanceof ChestBlock
                && state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE
                && isZoned(dimension, pos.offset(ChestBlock.getFacing(state)));
        tracked = inZone && PLACED.isStorage(dimension, pos.asLong(), shulker);
    }

    private static void closed(MinecraftClient client, ScreenHandler handler) {
        if (!TRACKER.isOpen()) return;
        ClientPlayerEntity player = client.player;
        // on a lost connection the server drops the cursor stack instead of giving it back
        boolean valid = player != null && player == opener && player.isAlive()
                && player.networkHandler.getConnection().isOpen();
        // the server returns the cursor stack to the inventory after the screen is gone
        Map<String, Long> after = valid ? InventoryCounts.of(player, handler.getCursorStack()) : Map.of();
        if (TRACKER.close(ClientSearch.progress(), after, valid)) ClientSearch.progressChanged();
    }

    private static boolean isZoned(String dimension, BlockPos pos) {
        return ClientState.zones().zoneAt(dimension, pos.getX(), pos.getY(), pos.getZ()).isPresent();
    }

    private static String dimension(World world) {
        return world.getRegistryKey().getValue().toString();
    }
}
