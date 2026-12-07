package com.projectseele.client.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.projectseele.ProjectSeele;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Paints the MAGI terminal into a mipmapped texture before the room is drawn. */
final class MagiFaceR66 extends MagiTerminalR66
{
    static final int TALL_W = 1024, TALL_H = 1520, WIDE_W = 1900, WIDE_H = 1069, WIDE_TOP = 34;
    /** Texels a unit. */
    private static final float SCALE = .75F;
    private static final ResourceLocation GLYPHS = new ResourceLocation(ProjectSeele.MODID, "textures/gui/magi_glyphs_r66.png"),
            TABLE = new ResourceLocation(ProjectSeele.MODID, "magi_r66/glyphs.json");
    /** The Latin letters' em against the design's font: its capitals are this much lower, and stand this much higher. */
    private static final float LATIN = .955F, LATIN_RISE = .06F;
    private static final int LEFT = 0, MIDDLE = 1;

    private static Map<Integer, float[]> glyphs;
    private static float glyphWidth, glyphHeight, serifEm, serifSpace, latinEm, latinSpace;

    private final boolean wide;
    private final int width, height;
    private TextureTarget drawn, shown;

    MagiFaceR66(boolean wide)
    {
        this.wide = wide;
        this.width = Math.round((wide ? WIDE_W : TALL_W) * SCALE);
        this.height = Math.round((wide ? WIDE_H : TALL_H) * SCALE);
    }

    void release()
    {
        if (drawn != null) drawn.destroyBuffers();
        if (shown != null) shown.destroyBuffers();
        drawn = shown = null;
    }

    boolean ready()
    {
        return shown != null;
    }

    /** The painted face for the room's screen type; its rows run from its foot up. */
    AbstractTexture texture()
    {
        return new AbstractTexture()
        {
            @Override
            public int getId()
            {
                return shown == null ? 0 : shown.getColorTextureId();
            }

            @Override
            public void releaseId() {}

            @Override
            public void load(ResourceManager manager) {}

            /** (the room's screen type asks for plain smoothing each time it binds the screen) */
            @Override
            public void setFilter(boolean blur, boolean mipmap)
            {
                RenderSystem.assertOnRenderThreadOrInit();
                this.bind();
                filter();
            }
        };
    }

    private static void filter()
    {
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    // ----- painting -----

    void paint(Minecraft mc, MagiPictureR66 p, boolean pack)
    {
        if (glyphs == null && !load(mc)) return;
        if (drawn == null)
        {
            drawn = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            shown = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        }
        Matrix4f oldProjection = RenderSystem.getProjectionMatrix();
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        drawn.setClearColor(0, 0, 0, 1);
        drawn.clear(Minecraft.ON_OSX);
        drawn.bindWrite(true);
        float w = wide ? WIDE_W : 710, h = wide ? WIDE_H : w * TALL_H / TALL_W, top = wide ? WIDE_TOP : 0;
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h - top, -top, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        if (wide) wide(p);
        else tall(p);
        glow(pack);
        view.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        mc.getMainRenderTarget().bindWrite(true);
    }

    /** The picture, and over it the picture again from its smaller mipmaps, added: a tight glow and a wide one. */
    private void glow(boolean pack)
    {
        mipmaps(drawn);
        shown.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, 1, 0, 1, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.disableBlend();
        // The room shader grades the textured display down with the wall. Lift the ink
        // in that pass while keeping the surrounding black and the outline's soft edge.
        layer(0, pack ? 1F : .77F);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        layer(1, .23F);
        layer(2, .30F);
        layer(3, .31F);
        layer(4, .22F);
        RenderSystem.bindTexture(drawn.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        mipmaps(shown);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -.5F);
    }

    private static void mipmaps(TextureTarget target)
    {
        RenderSystem.bindTexture(target.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 6);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        filter();
    }

    private void layer(int level, float strength)
    {
        RenderSystem.bindTexture(drawn.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, level);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, drawn.getColorTextureId());
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        b.vertex(0, 0, 0).uv(0, 0).color(strength, strength, strength, 1).endVertex();
        b.vertex(1, 0, 0).uv(1, 0).color(strength, strength, strength, 1).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).color(strength, strength, strength, 1).endVertex();
        b.vertex(0, 1, 0).uv(0, 1).color(strength, strength, strength, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    @Override
    void stroke(float width, int rgb, float... points)
    {
        begin();
        for (int i = 0; i < points.length; i += 2)
        {
            float x = points[i], y = points[i + 1];
            if (i > 0) segment(points[i - 2], points[i - 1], x, y, width, rgb);
            disc(x, y, width / 2, rgb);
        }
        end();
    }

    @Override
    void type(String text, float x, float y, float em, float cap, int rgb, Face face)
    {
        boolean latin = face == Face.NAME || face == Face.LABEL;
        float k = latin ? em * LATIN / latinEm : em / serifEm;
        float space = latin ? latinSpace : serifSpace;
        float fit = cap / Math.max(1, width(text, space) * k);
        if (face == Face.LABEL || face == Face.SEAL) fit = Math.min(1, fit);
        letters(text, x, latin ? y - em * LATIN_RISE : y, k, fit, space, rgb, face == Face.LABEL ? LEFT : MIDDLE);
    }

    // ----- shapes -----

    private static void begin()
    {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator.getInstance().getBuilder().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    private static void end()
    {
        BufferUploader.drawWithShader(Tesselator.getInstance().getBuilder().end());
    }

    private static void vertex(float x, float y, int rgb)
    {
        Tesselator.getInstance().getBuilder().vertex(x, y, 0).color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, 255).endVertex();
    }

    private static void segment(float x0, float y0, float x1, float y1, float w, int rgb)
    {
        float dx = x1 - x0, dy = y1 - y0, n = (float) Math.hypot(dx, dy);
        if (n < 1e-5F) return;
        float nx = -dy / n * w / 2, ny = dx / n * w / 2;
        vertex(x0 + nx, y0 + ny, rgb);
        vertex(x0 - nx, y0 - ny, rgb);
        vertex(x1 - nx, y1 - ny, rgb);
        vertex(x1 + nx, y1 + ny, rgb);
    }

    private static void disc(float x, float y, float r, int rgb)
    {
        for (int k = 0; k < 12; k += 2)
        {
            vertex(x, y, rgb);
            for (int j = 0; j < 3; j++)
            {
                double a = Math.PI * 2 * (k + j) / 12;
                vertex(x + r * (float) Math.cos(a), y + r * (float) Math.sin(a), rgb);
            }
        }
    }

    // ----- letters -----

    private static boolean load(Minecraft mc)
    {
        try (Reader reader = mc.getResourceManager().getResourceOrThrow(TABLE).openAsReader())
        {
            JsonObject table = JsonParser.parseReader(reader).getAsJsonObject();
            Map<Integer, float[]> read = new HashMap<>();
            for (var entry : table.getAsJsonObject("glyphs").entrySet())
            {
                JsonArray box = entry.getValue().getAsJsonArray();
                read.put(entry.getKey().codePointAt(0), new float[] {box.get(0).getAsFloat(), box.get(1).getAsFloat(), box.get(2).getAsFloat(), box.get(3).getAsFloat()});
            }
            glyphWidth = table.get("width").getAsFloat();
            glyphHeight = table.get("height").getAsFloat();
            serifEm = table.get("serifEm").getAsFloat();
            serifSpace = table.get("serifSpace").getAsFloat();
            latinEm = table.get("latinEm").getAsFloat();
            latinSpace = table.get("latinSpace").getAsFloat();
            glyphs = read;
        }
        catch (IOException | RuntimeException unreadable)
        {
            ProjectSeele.LOGGER.error("R66 MAGI screen: its letters could not be read", unreadable);
            glyphs = Map.of();
        }
        return true;
    }

    private static float width(String text, float space)
    {
        float width = 0;
        for (int i = 0; i < text.length(); i++)
        {
            float[] g = glyphs.get((int) text.charAt(i));
            width += g == null ? space : g[2];
        }
        return width;
    }

    private static void letters(String text, float x, float y, float k, float narrow, float space, int rgb, int align)
    {
        float at = x - width(text, space) * k * narrow * (align == LEFT ? 0 : .5F);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLYPHS);
        Minecraft.getInstance().getTextureManager().getTexture(GLYPHS).bind();
        if (GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 1, GL11.GL_TEXTURE_WIDTH) == 0)
        {
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 2);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LOD, 2);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        }
        filter();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, l = rgb & 255;
        for (int i = 0; i < text.length(); i++)
        {
            float[] box = glyphs.get((int) text.charAt(i));
            float wide = (box == null ? space : box[2]) * k * narrow;
            if (box != null)
            {
                float half = box[3] * k / 2, u0 = box[0] / glyphWidth, v0 = box[1] / glyphHeight, u1 = (box[0] + box[2]) / glyphWidth, v1 = (box[1] + box[3]) / glyphHeight;
                b.vertex(at, y - half, 0).uv(u0, v0).color(r, g, l, 255).endVertex();
                b.vertex(at, y + half, 0).uv(u0, v1).color(r, g, l, 255).endVertex();
                b.vertex(at + wide, y + half, 0).uv(u1, v1).color(r, g, l, 255).endVertex();
                b.vertex(at + wide, y - half, 0).uv(u1, v0).color(r, g, l, 255).endVertex();
            }
            at += wide;
        }
        BufferUploader.drawWithShader(b.end());
    }
}
