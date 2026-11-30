package com.projectseele.client.cockpit;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.projectseele.ProjectSeele;
import java.util.Random;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * R66: the plug's display coming on, as the pilot sees it from the seat when the Unit takes the nerve connection
 * (the owner, 2026-11-30: the change from the cabin to the Unit's own sight is to be done as the series does it).
 * <p>
 * What the series shows there, in order (episode 1, about five seconds; only the order and the kind of each picture
 * are taken from it, every picture here is drawn by this class): the wall black with streaks of white and pale
 * green light rushing out from one point; a flash, and the wall red with white four-pointed stars glinting on it;
 * black, the cage's beams and the band of colours along the lower rim alone; then the panes coming on one after
 * another, each through a moment of black and white rings before it shows the outside.
 * <p>
 * It drives PlugDisplayBootR66 and draws through its Painter: nothing else knows of it. It starts when the
 * activation reaches the nerve connection ({@link PlugDisplayBootR66#connection}) and runs on its own clock for
 * {@link #END} seconds; an activation already under way when the player comes into the world starts none.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class PlugBootShowR66
{
    /** Seconds from the start: the streaks end, the red wall ends, the panes begin to come on, all is over. */
    static final float STREAKS = 1.2F, RED = 2.7F, PANES = 3.1F, END = 4.9F;
    /** A pane's rings last this long, it takes this long to show the outside after them, the next begins this much later. */
    static final float RINGS = .45F, SHOW = .35F, STEP = .11F;
    /** The order the panes come on in: the left, the top, the upper left, ahead, the right, and round the rest. */
    static final int[] ORDER = {4, 1, 8, 0, 2, 5, 7, 3, 6};
    private static final int RED_WALL = 0xFFC2201C, BLACK_WALL = 0xFF000000;
    /** Blocks from the eye the streaks and stars are drawn at: inside the cage's far ring, beyond the consoles. */
    private static final float FAR = 2.2F;

    private static long began = -1;
    private static boolean armed = true;
    private static DynamicTexture rings;

    private record Streak(float around, float from, float speed, float phase, boolean green) {}
    private record Star(float yaw, float elevation, float size, float rate, float phase) {}
    private static final Streak[] STREAK = new Streak[150];
    private static final Star[] STARS = new Star[80];

    static
    {
        Random random = new Random(66);
        for (int i = 0; i < STREAK.length; i++)
            STREAK[i] = new Streak(random.nextFloat() * Mth.TWO_PI, .04F + random.nextFloat() * .5F, 1.4F + random.nextFloat() * 2.6F,
                    random.nextFloat() * 2, i % 4 == 0);
        for (int i = 0; i < STARS.length; i++)
            STARS[i] = new Star(-62 + random.nextFloat() * 124, -34 + random.nextFloat() * 72, .035F + random.nextFloat() * .07F,
                    5 + random.nextFloat() * 9, random.nextFloat() * Mth.TWO_PI);
    }

    private PlugBootShowR66() {}

    /** How far through the show is (seconds), or -1 with none playing. */
    static float time(long now)
    {
        return began < 0 ? -1 : (now - began) / 1000F;
    }

    /** How much of a pane shows the outside at this time, and how strongly its rings are drawn. */
    static float shown(int pane, float t)
    {
        return smooth((t - start(pane) - RINGS) / SHOW);
    }

    static float ringsOn(int pane, float t)
    {
        float from = start(pane);
        return t < from ? 0 : smooth((t - from) / .08F) * (1 - shown(pane, t));
    }

    private static float start(int pane)
    {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == pane) return PANES + i * STEP;
        return PANES;
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event)
    {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float connection = mc.player == null || mc.level == null || !PlugDisplayR66.enabled() ? -1
                : PlugDisplayBootR66.connection(mc.player, event.renderTickTime);
        if (began < 0)
        {
            if (connection < 0) { armed = mc.player != null; return; }
            if (!armed) return;
            armed = false;
            began = now;
        }
        float t = time(now);
        if (t >= END || mc.player == null || mc.level == null)
        {
            began = -1;
            PlugDisplayBootR66.release();
            return;
        }
        PlugDisplayBootR66.drive(Math.min(.999F, t / END));
        PlugDisplayBootR66.painter(PlugBootShowR66::paint);
        PlugDisplayBootR66.wall(t < STREAKS ? BLACK_WALL : t < RED ? RED_WALL : 0);
        PlugDisplayBootR66.flash(Math.max(.9F * pulse(t, STREAKS, .11F), .5F * pulse(t, RED, .08F)));
        PlugDisplayBootR66.rim(smooth((t - RED) / .3F));
        // (While the wall has a colour of its own the panes' black covers are off: they lie over it and hid the red.)
        for (int pane = 0; pane < PlugDisplayBootR66.panes(); pane++)
            PlugDisplayBootR66.reveal(pane, t < RED ? 1 : t < PANES ? 0 : shown(pane, t));
    }

    private static float pulse(float t, float at, float wide)
    {
        return Math.max(0, 1 - Math.abs(t - at) / wide);
    }

    private static float smooth(float value)
    {
        float v = Mth.clamp(value, 0, 1);
        return v * v * (3 - 2 * v);
    }

    // ----- drawing, in the plug's space, inside the cockpit's pass -----

    private static void paint(Matrix4f plugToView, Matrix4f projection, float partial)
    {
        float t = time(Util.getMillis());
        if (t < 0 || GameRenderer.getPositionColorShader() == null) return;
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        if (t < RED)
        {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buffer = Tesselator.getInstance().getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            if (t < STREAKS + .1F) streaks(buffer, plugToView, t);
            else stars(buffer, plugToView, t);
            BufferUploader.drawWithShader(buffer.end());
            RenderSystem.defaultBlendFunc();
        }
        else if (t >= PANES && GameRenderer.getPositionTexColorShader() != null) rings(plugToView, t);
    }

    /** Light rushing out from one point low and to the left: each streak runs out along its own ray, growing as it goes. */
    private static void streaks(BufferBuilder buffer, Matrix4f m, float t)
    {
        Vector3f centre = PlugFrameMeshR66.direction(-22, -16, new Vector3f());
        Vector3f across = new Vector3f(0, 1, 0).cross(centre).normalize(), up = new Vector3f(centre).cross(across).normalize();
        float fade = 1 - smooth((t - STREAKS + .15F) / .25F);
        Vector3f from = new Vector3f(), to = new Vector3f(), ray = new Vector3f();
        for (Streak s : STREAK)
        {
            float run = (t * s.speed() + s.phase()) % 2.2F, out = s.from() + run * run * .55F, length = .05F + out * .42F;
            ray.set(across).mul(Mth.cos(s.around())).fma(Mth.sin(s.around()), up);
            from.set(centre).fma(out, ray).normalize().mul(FAR);
            to.set(centre).fma(out + length, ray).normalize().mul(FAR);
            float alpha = fade * Math.min(1, run * 4) * Math.max(0, 1 - run / 2.2F);
            float r = s.green() ? .62F : 1, g = 1, b = s.green() ? .58F : 1;
            line(buffer, m, from, to, .004F + out * .009F, r, g, b, alpha, alpha * .15F);
        }
    }

    /** White stars on the red wall: four points each, glinting, and a few long rays from the light low on the left. */
    private static void stars(BufferBuilder buffer, Matrix4f m, float t)
    {
        float on = smooth((t - STREAKS) / .15F) * (1 - smooth((t - RED + .1F) / .1F));
        Vector3f at = new Vector3f(), a = new Vector3f(), b = new Vector3f();
        Vector3f source = PlugFrameMeshR66.direction(-24, -20, new Vector3f()).mul(FAR);
        for (int i = 0; i < 7; i++)
        {
            float around = -.3F + i * .32F + .04F * Mth.sin(t * 2 + i);
            a.set(PlugFrameMeshR66.direction(-24 + 70 * Mth.cos(around), -20 + 70 * Mth.sin(around), at)).mul(FAR);
            line(buffer, m, source, a, .05F, 1, .92F, .9F, on * .20F, 0);
        }
        for (Star star : STARS)
        {
            PlugFrameMeshR66.direction(star.yaw(), star.elevation(), at).mul(FAR);
            float glint = .25F + .75F * Math.abs(Mth.sin(t * star.rate() + star.phase())), size = star.size() * (.6F + .6F * glint);
            Vector3f across = new Vector3f(0, 1, 0).cross(at).normalize(), up = new Vector3f(at).cross(across).normalize();
            for (int arm = 0; arm < 2; arm++)
            {
                Vector3f along = arm == 0 ? across : up;
                a.set(at).fma(-size, along);
                b.set(at).fma(size, along);
                line(buffer, m, a, at, size * .16F, 1, 1, 1, 0, on * glint);
                line(buffer, m, at, b, size * .16F, 1, 1, 1, on * glint, 0);
            }
        }
    }

    /** A thin quad from one point to another, turned to the eye; its colour's strength at each end. */
    private static void line(BufferBuilder buffer, Matrix4f m, Vector3f from, Vector3f to, float half, float r, float g, float b, float alphaFrom, float alphaTo)
    {
        Vector3f along = new Vector3f(to).sub(from);
        Vector3f side = along.cross(new Vector3f(from).add(to), new Vector3f());
        if (side.lengthSquared() < 1e-10F) return;
        side.normalize().mul(half);
        Vector3f p = new Vector3f();
        m.transformPosition(p.set(from).sub(side));
        buffer.vertex(p.x, p.y, p.z).color(r, g, b, alphaFrom).endVertex();
        m.transformPosition(p.set(from).add(side));
        buffer.vertex(p.x, p.y, p.z).color(r, g, b, alphaFrom).endVertex();
        m.transformPosition(p.set(to).add(side));
        buffer.vertex(p.x, p.y, p.z).color(r, g, b, alphaTo).endVertex();
        m.transformPosition(p.set(to).sub(side));
        buffer.vertex(p.x, p.y, p.z).color(r, g, b, alphaTo).endVertex();
    }

    /** The panes that are coming on: black and white rings over each, drifting, until it shows the outside. */
    private static void rings(Matrix4f m, float t)
    {
        if (rings == null) rings = ringTexture();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, rings.getId());
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        Vector3f p = new Vector3f(), at = new Vector3f();
        for (int pane = 0; pane < PlugDisplayBootR66.panes(); pane++)
        {
            float alpha = ringsOn(pane, t);
            if (alpha <= .002F) continue;
            float[] fill = PlugFrameMeshR66.paneFill(pane, .06F);
            Vector3f middle = PlugFrameMeshR66.paneMiddle(pane);
            Vector3f across = new Vector3f(0, 1, 0).cross(middle);
            if (across.lengthSquared() < 1e-6F) across.set(1, 0, 0);
            across.normalize();
            Vector3f up = new Vector3f(middle).cross(across).normalize();
            float drift = t * .35F + pane * .37F, scale = .42F + .03F * pane;
            for (int i = 0; i < fill.length; i += 3)
            {
                at.set(fill[i], fill[i + 1], fill[i + 2]);
                float u = at.dot(across) * scale + drift, v = at.dot(up) * scale - drift * .6F;
                m.transformPosition(p.set(at));
                buffer.vertex(p.x, p.y, p.z).uv(u, v).color(1F, 1F, 1F, alpha).endVertex();
            }
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    /**
     * Black and white rings: circles about fourteen points scattered over the square, each point's rings filling
     * the cell of what lies nearer to it than to any other, like bubbles pressed together. (Eight sets of rings
     * added together and cut at their middle made a maze of blots, not rings.) It repeats in both directions, so
     * that it can drift over a pane without an edge.
     */
    private static DynamicTexture ringTexture()
    {
        int size = 256;
        DynamicTexture texture = new DynamicTexture(size, size, false);
        NativeImage image = texture.getPixels();
        Random random = new Random(1995);
        float[][] sets = new float[14][];
        for (int i = 0; i < sets.length; i++) sets[i] = new float[]{random.nextFloat(), random.nextFloat(), 16 + random.nextInt(14), random.nextFloat() * Mth.TWO_PI};
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
            {
                float nearest = 9, wave = 0;
                for (float[] set : sets)
                {
                    float dx = Math.abs((x + .5F) / size - set[0]), dy = Math.abs((y + .5F) / size - set[1]);
                    dx = Math.min(dx, 1 - dx);
                    dy = Math.min(dy, 1 - dy);
                    float away = Mth.sqrt(dx * dx + dy * dy);
                    if (away < nearest)
                    {
                        nearest = away;
                        wave = Mth.sin(away * set[2] * Mth.TWO_PI + set[3]);
                    }
                }
                int light = Mth.clamp(Math.round(127.5F + wave * 420), 0, 255);
                if (image != null) image.setPixelRGBA(x, y, 0xFF000000 | light << 16 | light << 8 | light);
            }
        texture.upload();
        // (after the upload, which sets the texture to its own unfiltered default)
        texture.setFilter(true, false);
        return texture;
    }
}
