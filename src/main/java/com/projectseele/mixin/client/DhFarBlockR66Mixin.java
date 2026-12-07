package com.projectseele.mixin.client;

import com.projectseele.client.DhFarBlockR66;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** See {@link DhFarBlockR66}: the answers for one block state, worked out once (DH asked the collision shape for every layer). */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper", remap = false)
public abstract class DhFarBlockR66Mixin implements DhFarBlockR66
{
    @Shadow @Final public BlockState blockState;

    @Shadow public abstract int getOpacity();

    /** 0 not known yet, 1 no collision, 2 a thin layer, 3 solid. */
    @Unique private byte projectSeele$kind;

    @Unique private byte projectSeele$kind()
    {
        byte kind = projectSeele$kind;
        if (kind != 0) return kind;
        kind = blockState == null || blockState.isAir()
                || blockState.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() ? (byte)1
                : DhFarBlockR66.thin(blockState) ? (byte)2 : (byte)3;
        return projectSeele$kind = kind;
    }

    @Override public boolean projectSeele$solidFromAfar()
    {
        return projectSeele$kind() == 3;
    }

    @Override public int projectSeele$opacityFromAfar()
    {
        return projectSeele$kind() == 2 ? 0 : getOpacity();
    }
}
