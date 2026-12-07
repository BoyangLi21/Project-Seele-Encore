package com.projectseele.mixin.client;

import java.lang.ref.WeakReference;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Distant Horizons 2.3.4 looks the client level up once per layer of every column it colours, in one synchronized map, so
 * its eight threads stood in line for it. The last answer is kept (weakly, as the map itself keeps it).
 */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper", remap = false)
public abstract class DhLevelLookupR66Mixin
{
    @Unique private static volatile WeakReference<?>[] projectSeele$last;

    @Redirect(method = "getWrapper(Lnet/minecraft/client/multiplayer/ClientLevel;Z)Lcom/seibel/distanthorizons/core/wrapperInterfaces/world/IClientLevelWrapper;",
            require = 0, at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object projectSeele$lastLevel(Map<?, ?> wrappers, Object level)
    {
        var last = projectSeele$last;
        if (last != null && level != null && last[0].get() == level && last[1].get() != null) return last[1];
        Object found = wrappers.get(level);
        if (level instanceof ClientLevel && found instanceof WeakReference<?> wrapper && wrapper.get() != null)
            projectSeele$last = new WeakReference<?>[] {new WeakReference<>(level), wrapper};
        return found;
    }

    @Inject(method = "onUnload", require = 0, at = @At("RETURN"))
    private void projectSeele$forgetLevel(CallbackInfo callback)
    {
        projectSeele$last = null;
    }
}
