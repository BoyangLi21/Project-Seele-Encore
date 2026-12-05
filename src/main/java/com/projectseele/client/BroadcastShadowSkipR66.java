package com.projectseele.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.FloatBuffer;

import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import org.lwjgl.opengl.ARBClearTexture;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;

/**
 * R66 switch {@code broadcastShadows}: off, a broadcast pass under a shader pack skips the pack's shadow pass (Oculus
 * 1.8.0 ShadowRenderer.renderShadows, the world drawn once more from the sun round the news camera). Its shadow maps
 * would still hold the last ordinary frame's, drawn round the player, and the broadcast would sample them through
 * that frame's shadow matrices as shadows in the wrong places; they are cleared to the far plane instead, so the
 * broadcast is all sunlit. The ordinary frame draws its own shadow map again before it uses one.
 */
public final class BroadcastShadowSkipR66
{
    private static boolean failed, logged;
    private static Field targets;
    private static Method depth, depthNoTranslucents, textureId;

    private BroadcastShadowSkipR66() {}

    /** Called at the head of the shadow pass with Oculus's ShadowRenderer; true skips the pass. */
    public static boolean skip(Object shadowRenderer)
    {
        if (failed || !EvaCommandFeedClient.isBroadcastRenderPass() || SeeleConfig.BROADCAST_SHADOWS.get()) return false;
        try
        {
            GLCapabilities caps = GL.getCapabilities();
            if (!caps.OpenGL44 && !caps.GL_ARB_clear_texture)
                throw new IllegalStateException("glClearTexImage needs OpenGL 4.4 or ARB_clear_texture");
            if (targets == null)
            {
                Field field = shadowRenderer.getClass().getDeclaredField("targets");
                field.setAccessible(true);
                Class<?> type = field.getType();
                depth = type.getMethod("getDepthTexture");
                depthNoTranslucents = type.getMethod("getDepthTextureNoTranslucents");
                textureId = depth.getReturnType().getMethod("getTextureId");
                targets = field;
            }
            Object shadowTargets = targets.get(shadowRenderer);
            for (int drained = 0; drained < 8 && GL11.glGetError() != GL11.GL_NO_ERROR; drained++) { }
            clear((Integer) textureId.invoke(depth.invoke(shadowTargets)), caps);
            clear((Integer) textureId.invoke(depthNoTranslucents.invoke(shadowTargets)), caps);
            int error = GL11.glGetError();
            if (error != GL11.GL_NO_ERROR) throw new IllegalStateException("clearing the shadow maps gave GL error " + error);
            if (!logged) ProjectSeele.LOGGER.info("NERV broadcast: broadcast frames skip the shader pack's shadow pass");
            logged = true;
            return true;
        }
        catch (ReflectiveOperationException | RuntimeException exception)
        {
            failed = true;
            ProjectSeele.LOGGER.warn("NERV broadcast: cannot skip the shader pack's shadow pass; broadcast frames keep it", exception);
            return false;
        }
    }

    private static void clear(int texture, GLCapabilities caps)
    {
        try (MemoryStack stack = MemoryStack.stackPush())
        {
            FloatBuffer far = stack.floats(1.0F);
            if (caps.OpenGL44) GL44C.glClearTexImage(texture, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, far);
            else ARBClearTexture.glClearTexImage(texture, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, far);
        }
    }
}
