package com.projectseele.mixin.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.projectseele.client.EvaCommandFeedClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * R66: the extra world passes (the command room's broadcast, the third-person cockpit feed) draw into their own small
 * target while the window's targets keep the window's size. LevelRenderer clears the window-sized entity outline
 * target just before the entities and rebinds the main target with bindWrite(false), which keeps the viewport of the
 * last bind: every entity, glass and particle of the pass was then drawn into a window-sized viewport, enlarged and
 * pushed up and right, or off a 640x360 frame altogether at a large window. Rebinding the pass's own target always
 * restores its viewport.
 */
@Mixin(RenderTarget.class)
public abstract class CaptureTargetViewportR66Mixin
{
    @ModifyVariable(method = "bindWrite", at = @At("HEAD"), argsOnly = true)
    private boolean seele$passTargetViewport(boolean setViewport)
    {
        return setViewport || (Object) this == EvaCommandFeedClient.captureTargetOverride();
    }
}
