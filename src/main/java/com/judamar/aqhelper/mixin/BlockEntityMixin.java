package com.judamar.aqhelper.mixin;

import com.judamar.aqhelper.server.StorageReader;
import net.minecraft.block.entity.BlockEntity;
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
}
