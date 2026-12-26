package com.judamar.aqhelper.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Where the chunks in memory are: the live holders and those waiting for their unload task. */
@Mixin(ThreadedAnvilChunkStorage.class)
public interface ChunkStorageAccessor {
    // the current map, not getChunkHolder's copy: that one still lists unloaded chunks until the next tick
    @Invoker("getCurrentChunkHolder")
    ChunkHolder aqhelper$getCurrentChunkHolder(long pos);

    @Accessor("chunksToUnload")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> aqhelper$getChunksToUnload();
}
