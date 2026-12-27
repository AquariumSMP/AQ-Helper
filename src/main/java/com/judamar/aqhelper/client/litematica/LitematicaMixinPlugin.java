package com.judamar.aqhelper.client.litematica;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leaves the Litematica mixins out when Litematica or malilib is not installed, and the HUD one on old loaders. */
public final class LitematicaMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        FabricLoader loader = FabricLoader.getInstance();
        // MixinExtras comes with Fabric Loader 0.15: without it the own panel shows the list
        if (mixinClassName.endsWith(".MaterialListHudRendererMixin") && !loader.isModLoaded("mixinextras")) {
            return false;
        }
        return loader.isModLoaded("litematica") && loader.isModLoaded("malilib");
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
