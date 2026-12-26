package com.judamar.aqhelper.mixin;

import java.util.Map;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Block entities not yet instantiated; getBlockEntityPositions() would copy the whole chunk into new sets. */
@Mixin(Chunk.class)
public interface ChunkAccessor {
    @Accessor("blockEntityNbts")
    Map<BlockPos, NbtCompound> aqhelper$getBlockEntityNbts();
}
