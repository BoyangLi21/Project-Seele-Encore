package com.projectseele.mixin.client;

import com.projectseele.client.DhFarBlockR66;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Painted roads, flowers and fields of crops in the far view, see {@link DhFarBlockR66#color}. */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.block.ClientBlockStateColorCache", remap = false)
public abstract class DhFarBlockColorR66Mixin
{
    @Shadow @Final private BlockState blockState;
    @Shadow private int baseColor;

    // Before isColorResolved is set: another thread reads the colour as soon as it is.
    @Inject(method = "resolveColors", require = 0, at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.PUTFIELD,
            target = "LloaderCommon/forge/com/seibel/distanthorizons/common/wrappers/block/ClientBlockStateColorCache;isColorResolved:Z"))
    private void projectSeele$farColor(CallbackInfo callback)
    {
        baseColor = DhFarBlockR66.color(blockState, baseColor);
    }
}
