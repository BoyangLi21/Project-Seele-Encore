package com.projectseele.client.cockpit;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.projectseele.client.AircraftRenderClockR21;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/** The optional Xaero pass paints its normal map, markers and area layer into the navigation console. */
public final class CockpitMinimapR66
{
    private static final boolean TIMING = Boolean.getBoolean("projectseele.cockpitTiming");
    private static long setupNanos, captureCost;
    private static TextureTarget page;
    private static RenderTarget previous;
    private static ClientLevel level;
    private static long captured = -2;
    private static float left, right, top, bottom;
    private static final Vector3f vertex = new Vector3f();

    private CockpitMinimapR66() {}

    /** Xaero temporarily installs its own terrain and rotation buffers inside this pass. */
    public static RenderTarget destination(RenderTarget actual)
    {
        return previous != null && actual == previous ? page : actual;
    }

    static long takeCaptureCost()
    {
        long result = captureCost;
        captureCost = 0;
        return result;
    }

    public static void begin(GuiGraphics g)
    {
        Minecraft mc = Minecraft.getInstance();
        if (!PlugDisplayR66.replacesOverlays(mc) || !PilotCockpitR64.interior() || previous != null) return;
        if (com.projectseele.client.EvaCommandFeedClient.captureTargetOverride() != null) return;
        long start = TIMING ? System.nanoTime() : 0;
        RenderTarget main = mc.getMainRenderTarget();
        g.flush();
        if (page == null || page.width != main.width || page.height != main.height)
        {
            release();
            page = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            page.setClearColor(0, 0, 0, 0);
            page.setFilterMode(GL11.GL_LINEAR);
        }
        page.clear(Minecraft.ON_OSX);
        page.bindWrite(true);
        previous = main;
        if (TIMING) setupNanos = System.nanoTime() - start;
    }

    public static void finish(GuiGraphics g, int x, int y, int width, int height, int size)
    {
        if (previous == null) return;
        long start = TIMING ? System.nanoTime() : 0;
        try
        {
            g.flush();
            if (size <= 0 || width <= 0 || height <= 0) return;
            // Xaero supplies the final (possibly enlarged) module rectangle in its HUD coordinate system.
            // Include its first native info line on the side of the map facing the centre of the screen.
            float extra = size * .18F;
            float y0 = y + size / 2F > height / 2F ? y - extra : y;
            left = Math.max(0, (float) x / width);
            right = Math.min(1, (x + (float) size) / width);
            top = 1 - Math.max(0, y0 / height);
            bottom = 1 - Math.min(1, (y0 + size + extra) / height);
            captured = AircraftRenderClockR21.frame;
            level = Minecraft.getInstance().level;
        }
        finally
        {
            RenderTarget main = previous;
            previous = null;
            main.bindWrite(true);
            if (TIMING) captureCost = setupNanos + System.nanoTime() - start;
        }
    }

    static void release()
    {
        if (previous != null) return;
        if (page != null) page.destroyBuffers();
        page = null;
        captureCost = 0;
        level = null;
        captured = -2;
    }

    static void draw(PlugDisplayLayoutR66.Place place, Matrix4f plug, float alpha)
    {
        if (page == null || level != Minecraft.getInstance().level || AircraftRenderClockR21.frame - captured > 1) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, page.getColorTextureId());
        var buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < 4; i++)
        {
            boolean east = i >= 2, lower = i == 1 || i == 2;
            place.point(east ? 1 : 0, lower ? 1 : 0, .001F, vertex);
            plug.transformPosition(vertex);
            buffer.vertex(vertex.x, vertex.y, vertex.z).uv(east ? right : left, lower ? bottom : top)
                    .color(1F, 1F, 1F, alpha).endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());
    }
}
