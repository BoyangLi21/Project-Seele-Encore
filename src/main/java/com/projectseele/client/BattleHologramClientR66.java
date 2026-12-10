package com.projectseele.client;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.projectseele.ProjectSeele;
import com.projectseele.client.map.BattleHologramR66;
import com.projectseele.client.map.BattleMapViewR66;
import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleTerrainR66;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws the MAGI tactical hologram in the S20 command room (R66). The terrain, contours, grid and lattice are
 * uploaded once per framed region into a static vertex buffer and drawn with one call; markers and text are added
 * each frame. Everything uses vanilla's text render type (a white texture, full-bright), which shader packs draw
 * like any sign text, so the hologram shows under Oculus as well.
 */
public final class BattleHologramClientR66
{
    private static final ResourceLocation WHITE_ID = new ResourceLocation(ProjectSeele.MODID, "dynamic/hologram_white_r66");
    private static final int ALPHA = 225;
    private static final float LABEL_SCALE = 0.08F;
    private static DynamicTexture white;
    private static VertexBuffer buffer;
    private static BufferBuilder builder;
    private static BattleHologramR66.Built shown;
    private static BattleHologramR66.Frame pending;
    private static final AtomicReference<BattleHologramR66.Built> READY = new AtomicReference<>();
    private static final AtomicBoolean BUILDING = new AtomicBoolean();
    private static long builds, buildNanos;
    /** Whether the buffer was filled with a shader pack on (Oculus widens the text vertex format then). */
    private static boolean builtWithShaders;

    private BattleHologramClientR66() {}

    public static void reset()
    {
        shown = null;
        pending = null;
    }

    /**
     * @param headquarters S20 frame to world (this save's headquarters offset)
     * @param map          power of the terrain and markers (0..1, the screen's transition value)
     * @param tags         power of the names, figures and captions
     */
    public static void render(PoseStack poses, Camera camera, java.util.function.UnaryOperator<Vec3> headquarters,
                              Minecraft minecraft, List<BattleBroadcastR66.Contact> contacts, float map, float tags,
                              String broadcast)
    {
        Vec3 origin = headquarters.apply(new Vec3(BattleHologramR66.NEAR_X, BattleHologramR66.NEAR_Y, BattleHologramR66.NEAR_Z));
        ensureWhite(minecraft);
        BattleHologramR66.Built ready = READY.getAndSet(null);
        if (ready != null) upload(ready);
        else if (shown != null && builtWithShaders != com.projectseele.client.render.ShaderShadowPassR44.enabled())
            upload(shown);
        BattleHologramR66.Frame wanted = BattleHologramR66.frame(contacts);
        BattleHologramR66.Frame current = pending != null ? pending : shown == null ? null : shown.mapping().frame();
        if (BattleHologramR66.needsRebuild(current, wanted) && BUILDING.compareAndSet(false, true))
        {
            pending = wanted;
            Util.backgroundExecutor().execute(() ->
            {
                long start = System.nanoTime();
                try
                {
                    READY.set(BattleHologramR66.build(wanted, terrain()));
                }
                catch (RuntimeException failure)
                {
                    ProjectSeele.LOGGER.warn("MAGI hologram build failed", failure);
                }
                finally
                {
                    buildNanos += System.nanoTime() - start;
                    BUILDING.set(false);
                }
            });
        }
        BattleHologramR66.Built built = shown;
        float rise = ease(map), text = ease(tags) * rise;
        if (built == null || rise <= 0.003F) return;
        Vec3 camPos = camera.getPosition();
        double[][] axes = BattleHologramR66.axes();
        Matrix4f model = new Matrix4f(
                (float) axes[0][0], (float) axes[0][1], (float) axes[0][2], 0,
                (float) axes[1][0], (float) axes[1][1], (float) axes[1][2], 0,
                (float) axes[2][0], (float) axes[2][1], (float) axes[2][2], 0,
                (float) (origin.x - camPos.x), (float) (origin.y - camPos.y), (float) (origin.z - camPos.z), 1)
                .scale(1.0F, 1.0F, rise);
        RenderType type = RenderType.text(WHITE_ID);
        if (buffer != null)
        {
            Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose()).mul(model);
            type.setupRenderState();
            // Double-sided: someone under the hologram or behind it still sees the lines.
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, rise);
            if (RenderSystem.getShader() != null)
            {
                buffer.bind();
                buffer.drawWithShader(view, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
                VertexBuffer.unbind();
            }
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableCull();
            type.clearRenderState();
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        BattleMapViewR66.Terrain terrain = terrain();
        BattleHologramR66.Lines marks = BattleHologramR66.markers(built.mapping(), terrain, contacts,
                (net.minecraft.Util.getMillis() % 3_600_000L) / 1000.0D);
        VertexConsumer consumer = buffers.getBuffer(type);
        Matrix4f pose = poses.last().pose();
        for (int i = 0; i < marks.count; i++)
        {
            Vec3 a = world(origin, axes, marks.points[i * 6], marks.points[i * 6 + 1], marks.points[i * 6 + 2] * rise);
            Vec3 b = world(origin, axes, marks.points[i * 6 + 3], marks.points[i * 6 + 4], marks.points[i * 6 + 5] * rise);
            facingRibbon(consumer, pose, a.subtract(camPos), b.subtract(camPos), marks.widths[i], marks.colours[i],
                    Math.round(255 * rise));
        }
        buffers.endBatch(type);
        if (text > 0.05F)
            drawText(poses, camera, origin, headquarters, axes, minecraft, built, terrain, contacts, broadcast, text, rise);
    }

    private static void drawText(PoseStack poses, Camera camera, Vec3 origin,
                                 java.util.function.UnaryOperator<Vec3> headquarters, double[][] axes, Minecraft minecraft,
                                 BattleHologramR66.Built built, BattleMapViewR66.Terrain terrain,
                                 List<BattleBroadcastR66.Contact> contacts, String broadcast, float alpha, float rise)
    {
        Font font = minecraft.font;
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Vec3 camPos = camera.getPosition();
        // Names and figures over each marker, turned to whoever looks at them.
        for (BattleBroadcastR66.Contact c : contacts)
        {
            BattleHologramR66.Mark mark = BattleHologramR66.mark(built.mapping(), terrain, c);
            if (mark == null) continue;
            Vec3 anchor = world(origin, axes, mark.u(), mark.v(), (mark.body() + 0.75D) * rise).add(0, 0.25D, 0);
            String label = BattleHologramR66.label(c);
            poses.pushPose();
            poses.translate(anchor.x - camPos.x, anchor.y - camPos.y, anchor.z - camPos.z);
            poses.mulPose(camera.rotation());
            poses.scale(-LABEL_SCALE, -LABEL_SCALE, LABEL_SCALE);
            font.drawInBatch(label, -font.width(label) / 2.0F, -9, argb(BattleHologramR66.colour(c), alpha), false,
                    poses.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            poses.popPose();
        }
        // Two upright caption panels beside the hologram, facing the operators: font x runs toward -X (their
        // right), font y down, and the text's front faces -Z.
        for (BattleHologramR66.Caption row : BattleHologramR66.captions(built.mapping(), terrain, contacts, broadcast))
        {
            Vec3 corner = headquarters.apply(new Vec3(BattleHologramR66.CAPTION_X[row.column()], BattleHologramR66.CAPTION_Y,
                    BattleHologramR66.CAPTION_Z));
            float k = BattleHologramR66.CAPTION_SCALE * row.size();
            poses.pushPose();
            poses.translate(corner.x - camPos.x, corner.y - BattleHologramR66.rowTop(row.row()) * BattleHologramR66.CAPTION_SCALE
                    - camPos.y, corner.z - camPos.z);
            poses.scale(-k, -k, k);
            font.drawInBatch(row.text(), 0, 0, argb(row.colour(), alpha), false, poses.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            poses.popPose();
        }
        buffers.endBatch();
    }

    private static int argb(int abgr, float alpha)
    {
        int a = Math.max(8, Math.min(255, Math.round(255 * alpha)));
        return a << 24 | (abgr & 255) << 16 | (abgr >> 8 & 255) << 8 | abgr >> 16 & 255;
    }

    private static Vec3 world(Vec3 origin, double[][] axes, double u, double v, double h)
    {
        return new Vec3(origin.x + u * axes[0][0] + v * axes[1][0] + h * axes[2][0],
                origin.y + u * axes[0][1] + v * axes[1][1] + h * axes[2][1],
                origin.z + u * axes[0][2] + v * axes[1][2] + h * axes[2][2]);
    }

    /** A ribbon turned toward the camera, for the markers, whose lines run every way. */
    private static void facingRibbon(VertexConsumer consumer, Matrix4f pose, Vec3 a, Vec3 b, float width, int abgr,
                                     int alpha)
    {
        Vec3 d = b.subtract(a), toCamera = a.add(b).scale(-0.5D);
        Vec3 side = d.cross(toCamera);
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize().scale(width * 0.5D);
        quad(consumer, pose, a.add(side), b.add(side), b.subtract(side), a.subtract(side), abgr, alpha);
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int abgr, int alpha)
    {
        int r = abgr & 255, g = abgr >> 8 & 255, b = abgr >> 16 & 255;
        for (Vec3 p : new Vec3[] {p0, p1, p2, p3})
        {
            consumer.vertex(pose, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, alpha).uv(0.5F, 0.5F)
                    .uv2(LightTexture.FULL_BRIGHT).endVertex();
        }
    }

    /** Fills the static buffer from a finished build: one flat ribbon per line, lying in the hologram's plane. */
    private static void upload(BattleHologramR66.Built built)
    {
        long start = System.nanoTime();
        builtWithShaders = com.projectseele.client.render.ShaderShadowPassR44.enabled();
        BattleHologramR66.Lines lines = built.lines();
        if (builder == null) builder = new BufferBuilder(Math.max(1 << 16, lines.count * 4 * 28));
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        float[] p = lines.points;
        for (int i = 0; i < lines.count; i++)
        {
            int at = i * 6;
            float du = p[at + 3] - p[at], dv = p[at + 4] - p[at + 1];
            float length = (float) Math.sqrt(du * du + dv * dv);
            float ou, ov;
            if (length < 1e-4F)
            {
                ou = 1;
                ov = 0;
            }
            else
            {
                ou = dv / length;
                ov = -du / length;
            }
            float half = lines.widths[i] * 0.5F;
            ou *= half;
            ov *= half;
            int c = lines.colours[i], r = c & 255, g = c >> 8 & 255, b = c >> 16 & 255;
            staticVertex(p[at] + ou, p[at + 1] + ov, p[at + 2], r, g, b);
            staticVertex(p[at + 3] + ou, p[at + 4] + ov, p[at + 5], r, g, b);
            staticVertex(p[at + 3] - ou, p[at + 4] - ov, p[at + 5], r, g, b);
            staticVertex(p[at] - ou, p[at + 1] - ov, p[at + 2], r, g, b);
        }
        BufferBuilder.RenderedBuffer rendered = builder.end();
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(rendered);
        VertexBuffer.unbind();
        shown = built;
        pending = null;
        builds++;
        long upload = System.nanoTime() - start;
        if (builds <= 3 || builds % 20 == 0)
        {
            ProjectSeele.LOGGER.info("MAGI hologram built {} times: {} lines, last upload {} ms, mean background build {} ms",
                    builds, lines.count, String.format(java.util.Locale.ROOT, "%.1f", upload / 1e6),
                    String.format(java.util.Locale.ROOT, "%.1f", buildNanos / 1e6 / builds));
        }
    }

    private static void staticVertex(float u, float v, float h, int r, int g, int b)
    {
        builder.vertex(u, v, h).color(r, g, b, ALPHA).uv(0.5F, 0.5F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static void ensureWhite(Minecraft minecraft)
    {
        if (white != null) return;
        NativeImage image = new NativeImage(4, 4, false);
        image.fillRect(0, 0, 4, 4, 0xFFFFFFFF);
        white = new DynamicTexture(image);
        minecraft.getTextureManager().register(WHITE_ID, white);
    }

    private static BattleMapViewR66.Terrain terrain()
    {
        BattleTerrainR66 survey = BattleTerrainR66.get();
        return new BattleMapViewR66.Terrain()
        {
            @Override
            public double height(double x, double z)
            {
                return survey.height(x, z);
            }

            @Override
            public boolean water(double x, double z)
            {
                return survey.water(x, z);
            }
        };
    }

    private static float ease(float visibility)
    {
        float v = Math.max(0, Math.min(1, visibility));
        return v * v * (3.0F - 2.0F * v);
    }
}
