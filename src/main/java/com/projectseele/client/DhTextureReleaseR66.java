package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.render.ShaderShadowPassR44;

import java.lang.reflect.Field;

/**
 * R66: Distant Horizons 2.3.4 makes its depth and colour textures again whenever the frame it draws into changes
 * size, and never frees the old ones (LodRenderer.createColorAndDepthTextures only makes; destroy() is called from
 * its cleanup alone). A NERV broadcast frame is drawn at its own size between two frames of the player's, so a
 * client that is the broadcast camera while its own view shows the far view changes size twice a broadcast frame:
 * four textures, about 10 MB at 1280x720 (four times that at 2560x1440), two to six times a second. Measured
 * 2026-12-04 on the review rig (1280x720, six broadcast frames a second, the client's own dedicated graphics memory
 * after 800 ticks of the UN prologue): 5.1 GB as DH comes against 2.7 to 3.0 GB with this, under the shader pack;
 * 3.9 against 1.7 GB with no pack.
 * <p>
 * The old textures are freed just before the new ones are made. Under a shader pack Oculus holds DH's depth texture
 * on framebuffers of its own and attaches a new one only when its number differs from the last, and a freed number
 * is the first to be handed out again; so under a pack this waits until OculusDhDepthReconnectR66Mixin is seen at
 * work, which has Oculus attach it before every draw.
 */
public final class DhTextureReleaseR66
{
    /** -Dprojectseele.dhTextureReleaseR66=false and -Dprojectseele.dhDepthReconnectR66=false leave DH and Oculus as they come. */
    private static final boolean RELEASE = !"false".equals(System.getProperty("projectseele.dhTextureReleaseR66")),
            RECONNECT = !"false".equals(System.getProperty("projectseele.dhDepthReconnectR66"));
    /** Oculus has been seen attaching DH's depth texture before a DH draw (OculusDhDepthReconnectR66Mixin). */
    private static volatile boolean reconnectsEveryDraw;

    /** Called by OculusDhDepthReconnectR66Mixin before Oculus looks at DH's depth texture: attach it whatever is there? */
    public static boolean attachEveryDraw()
    {
        if (RECONNECT) reconnectsEveryDraw = true;
        return RECONNECT;
    }
    private static Field depth, colour, mcFramebuffer;
    private static boolean unavailable;

    /** Called at the head of LodRenderer.createColorAndDepthTextures. */
    public static void release(Object renderer)
    {
        if (!RELEASE || unavailable || (ShaderShadowPassR44.enabled() && !reconnectsEveryDraw)) return;
        try
        {
            if (depth == null)
            {
                Class<?> type = renderer.getClass();
                Field d = type.getDeclaredField("depthTexture"), c = type.getDeclaredField("nullableColorTexture"),
                        m = type.getDeclaredField("usingMcFrameBuffer");
                d.setAccessible(true);
                c.setAccessible(true);
                m.setAccessible(true);
                colour = c;
                mcFramebuffer = m;
                depth = d;
            }
            Object old = depth.get(renderer);
            if (old != null)
            {
                old.getClass().getMethod("destroy").invoke(old);
                depth.set(renderer, null);
            }
            // DH makes a colour texture of its own only when it does not draw into Minecraft's
            old = mcFramebuffer.getBoolean(renderer) ? null : colour.get(renderer);
            if (old != null)
            {
                old.getClass().getMethod("destroy").invoke(old);
                colour.set(renderer, null);
            }
        }
        catch (ReflectiveOperationException | RuntimeException failure)
        {
            unavailable = true;
            ProjectSeele.LOGGER.warn("Could not free Distant Horizons' old frame textures", failure);
        }
    }

    private DhTextureReleaseR66() {}
}
