package com.judamar.aqhelper.mixin;

import com.judamar.aqhelper.server.StorageReader;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Breaking a container does not go through markDirty. */
@Mixin(WorldChunk.class)
public abstract class WorldChunkMixin {
    @Inject(method = "removeBlockEntity(Lnet/minecraft/util/math/BlockPos;)V", at = @At("HEAD"))
    private void aqhelper$onRemoveBlockEntity(BlockPos pos, CallbackInfo ci) {
        StorageReader reader = StorageReader.active;
        if (reader != null && ((WorldChunk) (Object) this).getWorld() instanceof ServerWorld world) {
            reader.markDirty(world, pos);
        }
    }
}
