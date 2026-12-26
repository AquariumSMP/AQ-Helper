package com.judamar.aqhelper.mixin;

import com.judamar.aqhelper.server.StorageReader;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Breaking a container, or placing one that already has contents, does not go through markDirty. */
@Mixin(WorldChunk.class)
public abstract class WorldChunkMixin {
    @Inject(method = "removeBlockEntity(Lnet/minecraft/util/math/BlockPos;)V", at = @At("HEAD"))
    private void aqhelper$onRemoveBlockEntity(BlockPos pos, CallbackInfo ci) {
        StorageReader reader = StorageReader.active;
        if (reader != null && ((WorldChunk) (Object) this).getWorld() instanceof ServerWorld world) {
            reader.markDirty(world, pos);
        }
    }

    // not setBlockEntity: the chunk constructor calls it while loading, maybe off the server thread
    @Inject(method = "addBlockEntity(Lnet/minecraft/block/entity/BlockEntity;)V", at = @At("HEAD"))
    private void aqhelper$onAddBlockEntity(BlockEntity entity, CallbackInfo ci) {
        StorageReader reader = StorageReader.active;
        if (reader != null && ((WorldChunk) (Object) this).getWorld() instanceof ServerWorld world) {
            reader.markDirty(world, entity.getPos());
        }
    }
}
