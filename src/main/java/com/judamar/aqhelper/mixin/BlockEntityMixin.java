package com.judamar.aqhelper.mixin;

import com.judamar.aqhelper.server.StorageReader;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {
    @Inject(method = "markDirty()V", at = @At("HEAD"))
    private void aqhelper$onMarkDirty(CallbackInfo ci) {
        StorageReader reader = StorageReader.active;
        if (reader != null) reader.markDirty((BlockEntity) (Object) this);
    }

    /** All that is called on a hopper that gives an item away. */
    @Inject(method = "markDirty(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;"
            + "Lnet/minecraft/block/BlockState;)V", at = @At("HEAD"))
    private static void aqhelper$onMarkDirtyAt(World world, BlockPos pos, BlockState state, CallbackInfo ci) {
        StorageReader reader = StorageReader.active;
        if (reader != null && state.isOf(Blocks.HOPPER) && world instanceof ServerWorld serverWorld) {
            reader.markDirty(serverWorld, pos);
        }
    }
}
