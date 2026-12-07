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
import com.projectseele.client.map.MagiPictureR66.Sector;
import com.projectseele.client.map.MagiPictureR66.Tone;
import com.projectseele.world.MagiR66;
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

/**
 * R66: draws the MAGI screen (the owner chose design v3 on 2026-12-07): a ring of three sectors, one a computer, the
 * count of votes in its middle, a scale round it, the motion over it and the result in a bar under it; the wide one
 * for the main screen has a table and a large result beside the ring. Only drawing: it knows a MagiPictureR66 and a
 * texture of its own. Measures are the design's, in its own units (1024 by 1520, and 1900 by 1000 centred on a 16:9
 * screen's 1900 by 1069).
 * <p>
 * The letters are the mod's own picture (tools/gen_magi_glyphs_r66.py). The glow is the picture itself, shrunk by its
 * mipmaps and added back; the mipmaps also keep the small side screen clean from across the room.
 */
final class MagiFaceR66
{
    static final int TALL_W = 1024, TALL_H = 1520, WIDE_W = 1900, WIDE_H = 1069, WIDE_TOP = 34;
    /** Texels a unit. */
    private static final float SCALE = .75F;
    private static final int AMBER = 0xFF9E30, JADE = 0x6EF0A5, RED = 0xFF342A, WHITE = 0xEEF2EA, GROUND = 0x030405, REFUSED_GROUND = 0x100202,
            ALARM_GROUND = 0x8C1009, UNLIT = 0x3E2C16, RULE = 0x3C2A14;
    private static final ResourceLocation GLYPHS = new ResourceLocation(ProjectSeele.MODID, "textures/gui/magi_glyphs_r66.png"),
            TABLE = new ResourceLocation(ProjectSeele.MODID, "magi_r66/glyphs.json");
    /** The Latin letters' em against the design's font: its capitals are this much lower, and stand this much higher. */
    private static final float LATIN = .955F, LATIN_RISE = .06F;
    private static final int LEFT = 0, MIDDLE = 1, RIGHT = 2;

    private static Map<Integer, float[]> glyphs;
    private static float glyphWidth, glyphHeight, serifEm, serifSpace, latinEm, latinSpace;

    private final boolean wide;
    private final int width, height;
    private TextureTarget drawn, shown;

    /** How much of its colour a vote's field has, and how strong the glow is, in the picture being painted. A shader pack
     *  brightens the darker colours and adds a glow of its own; with less of both the screen looks as drawn. */
    private static float field, glow;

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
        field = pack ? .17F : .2F;
        glow = pack ? .55F : 1;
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
        int ground = p.alarm() ? ALARM_GROUND : wide && p.tone() == Tone.NO && !p.resultEnglish().equals("ANGEL") ? REFUSED_GROUND : GROUND;
        drawn.setClearColor((ground >> 16 & 255) / 255F, (ground >> 8 & 255) / 255F, (ground & 255) / 255F, 1);
        drawn.clear(Minecraft.ON_OSX);
        drawn.bindWrite(true);
        float w = wide ? WIDE_W : TALL_W, h = wide ? WIDE_H : TALL_H, top = wide ? WIDE_TOP : 0;
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h - top, -top, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        if (wide) wide(p);
        else tall(p);
        glow();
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
    private void glow()
    {
        mipmaps(drawn);
        shown.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, 1, 0, 1, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.disableBlend();
        layer(0, 1);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        layer(3, .25F * glow);
        layer(4, .28F * glow);
        layer(5, .28F * glow);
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

    // ----- the design -----

    private static int colour(Tone tone)
    {
        return tone == Tone.OK ? JADE : tone == Tone.NO ? RED : AMBER;
    }

    private static int dim(int rgb, float k)
    {
        return Math.round((rgb >> 16 & 255) * k) << 16 | Math.round((rgb >> 8 & 255) * k) << 8 | Math.round((rgb & 255) * k);
    }

    private static int mix(int a, int b, float k)
    {
        return dim(a, 1 - k) + dim(b, k);
    }

    private static void tall(MagiPictureR66 p)
    {
        int tone = colour(p.tone()), ink = p.tone() == Tone.NO ? WHITE : tone;
        latin("MAGI", 44, 66, 96, AMBER, LEFT, 400);
        latin(p.title(), 980, 66, 60, WHITE, RIGHT, 640);
        fill(44, 122, 980, 130, AMBER);
        serif(p.headline(), 44, 200, 104, WHITE, LEFT, 1);
        ring(p, 512, 772, 1);
        fill(44, 1300, 980, 1476, dim(tone, p.tone() == Tone.NO ? .5F : field + .3F * p.lit()));
        box(44, 1300, 980, 1476, 12, tone);
        serif(p.result(), 84, 1386, 124, ink, LEFT, 1);
        latin(p.resultEnglish(), 940, 1388, 104, ink, RIGHT, 430);
    }

    private static void wide(MagiPictureR66 p)
    {
        int tone = colour(p.tone()), ink = p.tone() == Tone.NO ? WHITE : tone;
        ring(p, 500, 500, .94F);
        latin("MAGI", 1050, 74, 92, AMBER, LEFT, 300);
        latin(p.title(), 1850, 74, 60, WHITE, RIGHT, 520);
        fill(1050, 128, 1850, 136, AMBER);
        serif(p.headline(), 1050, 214, 112, WHITE, LEFT, 1);
        for (int i = 0; i < p.rows().size(); i++)
        {
            MagiR66.Row row = p.rows().get(i);
            float y = 322 + i * 56;
            latin(row.name(), 1050, y, 42, dim(AMBER, .8F), LEFT, 420);
            latin(row.value(), 1850, y, 46, colour(Tone.of(row.tone())), RIGHT, 360);
            fill(1050, y + 27, 1850, y + 29, RULE);
        }
        fill(1050, 640, 1850, 950, dim(tone, p.tone() == Tone.NO ? .5F : field + .3F * p.lit()));
        box(1050, 640, 1850, 950, 14, tone);
        serif(p.result(), 1450, 790, p.result().length() < 3 ? 236 : 200, ink, MIDDLE, 1);
    }

    private static final float[][] SECTOR = {{210, -226, -203}, {330, 226, -203}, {90, 0, 292}};

    private static void ring(MagiPictureR66 p, float cx, float cy, float k)
    {
        float outer = 452 * k, inner = 138 * k;
        int tone = colour(p.tone());
        begin();
        for (int i = 0; i < MagiR66.TICKS; i++)
        {
            double a = Math.toRadians(i * 5 - 90);
            float c = (float) Math.cos(a), s = (float) Math.sin(a), from = outer + 14 * k, to = outer + (i % 6 == 0 ? 44 : 30) * k;
            segment(cx + c * from, cy + s * from, cx + c * to, cy + s * to, 9 * k, i < MagiR66.TICKS * p.done() ? mix(tone, WHITE, p.lit() * .6F) : UNLIT);
        }
        end();
        for (int i = 0; i < SECTOR.length; i++)
        {
            Sector sector = p.sectors().get(i);
            boolean refused = sector.tone() == Tone.NO, voted = !sector.word().isEmpty();
            float bright = Math.max(p.lit(), sector.flash());
            int c = colour(sector.tone()), ink = refused ? WHITE : c;
            sector(cx, cy, outer, inner, SECTOR[i][0], 13 * k, mix(dim(c, refused ? .5F : voted ? field : .06F), c, bright * .45F),
                    mix(voted ? c : dim(c, .6F), WHITE, bright * .7F));
            float x = cx + SECTOR[i][1] * k, y = cy + SECTOR[i][2] * k;
            latin(sector.name(), cx + SECTOR[i][1] * .9F * k, y - 96 * k, 52 * k, WHITE, MIDDLE, 400 * k);
            // Coming down like a stamp: large and faint, then landed.
            if (voted) serif(sector.word(), x, y, 130 * k * (1 + .6F * sector.stamp()), ink, MIDDLE, 1 - .7F * sector.stamp());
            latin(sector.line(), x, y + 94 * k, 44 * k, voted ? ink : dim(ink, .7F), MIDDLE, (i == 2 ? 440 : 264) * k);
        }
        latin(p.votes() + "/3", cx, cy - 18 * k, 122 * k, tone, MIDDLE, 250 * k);
        latin("VOTES", cx, cy + 60 * k, 34 * k, WHITE, MIDDLE, 200 * k);
    }

    /** A third of the ring about {@code middle} degrees, its sides a little off the neighbours', filled and outlined. */
    private static void sector(float cx, float cy, float outer, float inner, float middle, float line, int fill, int edge)
    {
        int steps = 48;
        float[][] out = new float[steps + 1][], in = new float[steps + 1][];
        for (int i = 0; i <= steps; i++)
        {
            double t = i * 2D / steps - 1, a = Math.toRadians(middle + 57.6 * t), b = Math.toRadians(middle + 53 * t);
            out[i] = new float[] {cx + outer * (float) Math.cos(a), cy + outer * (float) Math.sin(a)};
            in[i] = new float[] {cx + inner * (float) Math.cos(b), cy + inner * (float) Math.sin(b)};
        }
        begin();
        for (int i = 0; i < steps; i++)
        {
            vertex(out[i], fill);
            vertex(out[i + 1], fill);
            vertex(in[i + 1], fill);
            vertex(in[i], fill);
        }
        for (int i = 0; i < steps; i++)
        {
            segment(out[i][0], out[i][1], out[i + 1][0], out[i + 1][1], line, edge);
            segment(in[i][0], in[i][1], in[i + 1][0], in[i + 1][1], line, edge);
            disc(out[i + 1], line / 2, edge);
            disc(in[i + 1], line / 2, edge);
        }
        disc(out[0], line / 2, edge);
        disc(in[0], line / 2, edge);
        segment(out[0][0], out[0][1], in[0][0], in[0][1], line, edge);
        segment(out[steps][0], out[steps][1], in[steps][0], in[steps][1], line, edge);
        end();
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

    private static void vertex(float[] at, int rgb)
    {
        vertex(at[0], at[1], rgb);
    }

    private static void rectangle(float x0, float y0, float x1, float y1, int rgb)
    {
        vertex(x0, y0, rgb);
        vertex(x0, y1, rgb);
        vertex(x1, y1, rgb);
        vertex(x1, y0, rgb);
    }

    private static void fill(float x0, float y0, float x1, float y1, int rgb)
    {
        begin();
        rectangle(x0, y0, x1, y1, rgb);
        end();
    }

    /** A frame of this width inside the box. */
    private static void box(float x0, float y0, float x1, float y1, float w, int rgb)
    {
        begin();
        rectangle(x0, y0, x1, y0 + w, rgb);
        rectangle(x0, y1 - w, x1, y1, rgb);
        rectangle(x0, y0 + w, x0 + w, y1 - w, rgb);
        rectangle(x1 - w, y0 + w, x1, y1 - w, rgb);
        end();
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

    private static void disc(float[] at, float r, int rgb)
    {
        for (int k = 0; k < 12; k += 2)
        {
            vertex(at, rgb);
            for (int j = 0; j < 3; j++)
            {
                double a = Math.PI * 2 * (k + j) / 12;
                vertex(at[0] + r * (float) Math.cos(a), at[1] + r * (float) Math.sin(a), rgb);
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

    /** Capitals and figures, the middle of their height on y; narrowed where they would pass {@code most}. */
    private static void latin(String text, float x, float y, float size, int rgb, int align, float most)
    {
        float k = size * LATIN / latinEm, width = width(text, latinSpace) * k;
        letters(text, x, y - size * LATIN_RISE, k, Math.min(1, most / Math.max(1, width)), latinSpace, rgb, align, 1);
    }

    private static void serif(String text, float x, float y, float size, int rgb, int align, float alpha)
    {
        letters(text, x, y, size / serifEm, 1, serifSpace, rgb, align, alpha);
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

    private static void letters(String text, float x, float y, float k, float narrow, float space, int rgb, int align, float alpha)
    {
        float at = x - width(text, space) * k * narrow * (align == LEFT ? 0 : align == MIDDLE ? .5F : 1);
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
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, l = rgb & 255, a = Math.round(255 * Math.max(0, Math.min(1, alpha)));
        for (int i = 0; i < text.length(); i++)
        {
            float[] box = glyphs.get((int) text.charAt(i));
            float wide = (box == null ? space : box[2]) * k * narrow;
            if (box != null)
            {
                float half = box[3] * k / 2, u0 = box[0] / glyphWidth, v0 = box[1] / glyphHeight, u1 = (box[0] + box[2]) / glyphWidth, v1 = (box[1] + box[3]) / glyphHeight;
                b.vertex(at, y - half, 0).uv(u0, v0).color(r, g, l, a).endVertex();
                b.vertex(at, y + half, 0).uv(u0, v1).color(r, g, l, a).endVertex();
                b.vertex(at + wide, y + half, 0).uv(u1, v1).color(r, g, l, a).endVertex();
                b.vertex(at + wide, y - half, 0).uv(u1, v0).color(r, g, l, a).endVertex();
            }
            at += wide;
        }
        BufferUploader.drawWithShader(b.end());
    }
}
