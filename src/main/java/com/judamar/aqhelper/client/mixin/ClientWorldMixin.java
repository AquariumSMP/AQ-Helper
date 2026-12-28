package com.judamar.aqhelper.client.mixin;

import com.judamar.aqhelper.client.WithdrawWatcher;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientWorld.class)
public class ClientWorldMixin {
    @Inject(method = "handlePlayerActionResponse", at = @At("TAIL"))
    private void aqhelper$acknowledged(int sequence, CallbackInfo ci) {
        WithdrawWatcher.acknowledged((ClientWorld) (Object) this, sequence);
    }
}
