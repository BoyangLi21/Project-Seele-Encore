package com.projectseele.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.projectseele.ProjectSeele;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * The sun's and the moon's shadow past the shader pack's shadow map: for every 4 by 4 blocks around the camera the height
 * below which a point lies in shadow. It is worked out on a background thread from a height map of our own world
 * (tools/bake_far_heights_r66.py) whenever the light has moved a little, so the pack needs one texture lookup a pixel
 * (tools/shader_near_far_r66.py). Marching through the heights in the pack itself cost a fifth of the frame rate.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class FarShadowR66
{
    /** The pack's customTexture line names it. */
    private static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "far_shadow_r66");
    private static final ResourceLocation HEIGHTS = new ResourceLocation(ProjectSeele.MODID, "city/far_heights_r66.bin.gz");
    private static final int CELL = 4, SIZE = 1024, SNAP = 32;
    /** What the texture's 0 and 1 stand for, as in the pack. */
    private static final float LOW = -100, RANGE = 400;
    private static final float NOTHING = -1000;
    /** The pack's sunPathRotation, 40 degrees to the south. */
    private static final double TILT_UP = Math.cos(Math.toRadians(40)), TILT_SOUTH = Math.sin(Math.toRadians(40));
    /**
     * The shadow map knows only casters near the camera, so at dusk the ground around the player is lit though the sun is
     * behind the mountains; a lower sun than this would leave all the ground behind it in their shade.
     */
    private static final double LOWEST_RISE = 0.18;

    private record Heights(int x, int z, int width, int depth, float[] tops) {}
    private record Shade(int x, int z, double angle) {}

    private static final ShortBuffer PIXELS = BufferUtils.createShortBuffer(SIZE * SIZE);
    private static Texture texture;
    private static Heights heights;
    private static CompletableFuture<Shade> job;
    private static Shade shown;

    /** On the render thread, when Oculus builds a pipeline. */
    static void register()
    {
        if (texture == null) Minecraft.getInstance().getTextureManager().register(TEXTURE, texture = new Texture());
    }

    static int ready()
    {
        return shown != null && onSurface(Minecraft.getInstance()) ? 1 : 0;
    }

    static double cornerX()
    {
        return shown == null ? 0 : shown.x * CELL;
    }

    static double cornerZ()
    {
        return shown == null ? 0 : shown.z * CELL;
    }

    private static boolean onSurface(Minecraft minecraft)
    {
        return minecraft.level != null && minecraft.level.dimension().location().getPath().equals("geofront")
                && minecraft.level.dimension().location().getNamespace().equals(ProjectSeele.MODID)
                && minecraft.gameRenderer.getMainCamera().getPosition().y > -128;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        var minecraft = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || texture == null) return;
        if (job != null)
        {
            if (!job.isDone()) return;
            var done = job;
            job = null;
            if (done.isCompletedExceptionally())
            {
                done.exceptionally(failure -> {ProjectSeele.LOGGER.error("The far shadow could not be worked out", failure); return null;});
                texture = null;  // not again; the pack then leaves the far terrain lit, as before
                shown = null;
                return;
            }
            texture.upload();
            shown = done.join();
        }
        if (!onSurface(minecraft)) return;
        var camera = minecraft.gameRenderer.getMainCamera().getPosition();
        int x = Mth.floor(camera.x / CELL / SNAP) * SNAP - SIZE / 2, z = Mth.floor(camera.z / CELL / SNAP) * SNAP - SIZE / 2;
        double angle = lightAngle(minecraft.level.getDayTime());
        if (shown != null && shown.x == x && shown.z == z && Math.abs(shown.angle - angle) < 0.004) return;
        var resources = minecraft.getResourceManager();
        job = CompletableFuture.supplyAsync(() -> shade(resources, new Shade(x, z, angle)), Util.backgroundExecutor());
    }

    /** The angle of the pack's sun from overhead, westward, or of its moon while that is the light (GetSunVector, lightVec). */
    private static double lightAngle(long dayTime)
    {
        double day = Math.floorMod(dayTime, 24000L) / 24000.0, turn = (day + 0.75) % 1;
        double angle = (turn * 2 + 0.5 - Math.cos(turn * Math.PI) / 2) / 3 * 2 * Math.PI;
        return day < 0.5325 || day > 0.9675 ? angle : angle + Math.PI;
    }

    private static Shade shade(ResourceManager resources, Shade shade)
    {
        if (heights == null) heights = read(resources);
        double lightX = -Math.sin(shade.angle), lightZ = Math.cos(shade.angle) * TILT_SOUTH, across = Math.max(Math.hypot(lightX, lightZ), 0.001);
        double rise = Math.max(Math.cos(shade.angle) * TILT_UP / across, LOWEST_RISE);
        float[] tops = new float[SIZE * SIZE], shadow = new float[SIZE * SIZE];
        for (int z = 0; z < SIZE; z++)
        {
            int row = shade.z + z - heights.z, column = shade.x - heights.x;
            int from = Math.max(0, -column), to = Math.min(SIZE, heights.width - column);
            Arrays.fill(tops, z * SIZE, z * SIZE + SIZE, NOTHING);
            if (row >= 0 && row < heights.depth && to > from)
                System.arraycopy(heights.tops, row * heights.width + column + from, tops, z * SIZE + from, to - from);
        }
        // Row by row away from the light. Each cell follows one straight lane of cells, without mixing: mixed, the shadow of
        // a tower grows wider with every row. The lanes lie still in the world while the window moves.
        boolean alongX = Math.abs(lightX) > Math.abs(lightZ);
        double main = (alongX ? lightX : lightZ) / across, side = (alongX ? lightZ : lightX) / across / Math.abs(main);
        float drop = (float)(rise * CELL / Math.abs(main));
        int step = main > 0 ? 1 : -1, origin = alongX ? shade.x : shade.z, next = alongX ? 1 : SIZE, beside = alongX ? SIZE : 1;
        int row = main > 0 ? SIZE - 1 : 0;
        for (int cell = 0; cell < SIZE; cell++) shadow[row * next + cell * beside] = NOTHING;
        for (int i = 1; i < SIZE; i++)
        {
            int before = row;
            row -= step;
            int shift = (int)(Math.round(side * step * (before + origin)) - Math.round(side * step * (row + origin)));
            for (int cell = 0; cell < SIZE; cell++)
            {
                int source = before * next + Mth.clamp(cell + shift, 0, SIZE - 1) * beside;
                shadow[row * next + cell * beside] = Math.max(tops[source], shadow[source]) - drop;
            }
        }
        for (int i = 0; i < shadow.length; i++) PIXELS.put(i, (short)Math.round(Mth.clamp((shadow[i] - LOW) / RANGE, 0, 1) * 65535));
        return shade;
    }

    private static Heights read(ResourceManager resources)
    {
        try (var in = new DataInputStream(new GZIPInputStream(resources.open(HEIGHTS))))
        {
            int x = in.readInt(), z = in.readInt(), width = in.readInt(), depth = in.readInt();
            float base = in.readFloat(), step = in.readFloat();
            byte[] changes = in.readNBytes(width * depth);
            if (changes.length != width * depth) throw new IOException("The far height map is cut off");
            float[] tops = new float[changes.length];
            for (int i = 0, level = 0; i < tops.length; i++)
            {
                level = (i % width == 0 ? 0 : level) + changes[i] & 255;
                tops[i] = base + level * step;
            }
            return new Heights(x, z, width, depth, tops);
        }
        catch (IOException failure)
        {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private static final class Texture extends AbstractTexture
    {
        private boolean made;

        @Override public void load(ResourceManager resources) {}

        @Override public void releaseId()
        {
            super.releaseId();
            made = false;
        }

        void upload()
        {
            GlStateManager._bindTexture(getId());
            GlStateManager._pixelStore(GL12.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_ALIGNMENT, 2);
            if (made)
            {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE, GL11.GL_RED, GL11.GL_UNSIGNED_SHORT, PIXELS);
                return;
            }
            made = true;
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R16, SIZE, SIZE, 0, GL11.GL_RED, GL11.GL_UNSIGNED_SHORT, PIXELS);
        }
    }

    private FarShadowR66() {}
}
