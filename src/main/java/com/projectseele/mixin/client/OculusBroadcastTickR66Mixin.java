package com.projectseele.mixin.client;

import com.projectseele.client.EvaCommandFeedClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * R66: Oculus 1.8.0 refreshes a program's per-tick uniforms (worldTime among them) only when the game tick changes.
 * The command room's broadcast pass shares the programs with the frame drawn after it in the same tick, so one of the
 * two kept the other's time of day (the surface's night shown in the cavern, or the cavern's noon in the broadcast).
 * The broadcast pass counts as a tick of its own; the next ordinary frame then refreshes them again.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.gl.program.ProgramUniforms", remap = false)
public abstract class OculusBroadcastTickR66Mixin
{
    @Inject(method = "getCurrentTick()J", at = @At("RETURN"), cancellable = true, require = 0)
    private static void seele$broadcastTick(CallbackInfoReturnable<Long> result)
    {
        if (EvaCommandFeedClient.isBroadcastRenderPass()) result.setReturnValue(~result.getReturnValueJ());
    }
}
