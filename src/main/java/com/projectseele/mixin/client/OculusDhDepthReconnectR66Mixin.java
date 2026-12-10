package com.projectseele.mixin.client;

import com.projectseele.client.DhTextureReleaseR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * R66: Oculus 1.8 draws DH's far view into three framebuffers of its own with DH's depth texture attached. Whenever
 * the frame's own depth buffer changes (RenderTargets.resizeIfNeeded: another version of it, which is what a NERV
 * broadcast frame's target is next to the main one) it attaches Minecraft's depth texture to every framebuffer it
 * owns, these three among them; and before each DH draw it attaches DH's again only if DH's texture number differs
 * from the one it attached last. That holds as long as DH makes its textures again after every such change, which
 * it does only because the frame size changed too. When it does not (2026-12-04 review rig: DH left out of the
 * broadcast passes from one prologue tick on), the player's own far view is drawn against Minecraft's depth from
 * the next frame and stays so: DH's terrain over everything near, its own depth texture empty for the shader pack.
 * <p>
 * So DH's depth texture is attached before every DH draw (three attachments a draw), whatever was there.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.compat.dh.DHCompatInternal", remap = false)
public abstract class OculusDhDepthReconnectR66Mixin
{
    @Shadow private int storedDepthTex;

    @Inject(method = "reconnectDHTextures", require = 0, at = @At("HEAD"))
    private void seele$attachEveryDraw(int depthTexture, CallbackInfo callback)
    {
        if (DhTextureReleaseR66.attachEveryDraw()) storedDepthTex = -1;
    }
}
