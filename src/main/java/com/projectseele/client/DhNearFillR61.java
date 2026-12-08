package com.projectseele.client;

import com.projectseele.ProjectSeele;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.Util;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** Keeps near LOD terrain on screen until the vanilla sections that replace it have been meshed. */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class DhNearFillR61
{
    private static final int SAMPLE_EVERY_FRAMES = 6;
    private static final int MINIMUM_COLUMNS = 6;
    private static final float BUILT_FRACTION = .85F;
    private static final float RELEASE_PER_SAMPLE = .08F;
    private static final int STALLED_SAMPLES = 3;
    private static final long STALLED_NANOS = 1_500_000_000L;
    /**
     * A cut or a teleport further than this, in blocks, since the last sample: nothing is known about what is drawn
     * at the new place. The prologue's cuts are 80 and 144 blocks. Six frames of flight only come near it when the
     * frame rate has collapsed, and then the far view is drawn a moment longer than it had to be.
     */
    private static final double JUMP = 48;

    /**
     * The hangar and the halls at its level are closed rooms of rock: the far view has nothing to fill there, and its
     * coarse LCL and floors came through the walls and walkways for up to ten seconds after an arrival (owner, 12-08).
     */
    private static final double HANGAR_BOTTOM = -1100, HANGAR_TOP = -940;

    private static Method instance;
    private static Method sectionReady;
    private static boolean unavailable;
    private static int frames;
    private static volatile float fill;
    // Columns in view that the last sample found undrawn, and how long since one of them was built.
    private static LongOpenHashSet waiting = new LongOpenHashSet(), found = new LongOpenHashSet();
    private static int idleSamples = STALLED_SAMPLES;
    private static long progressed;
    private static volatile Vec3 sampledAt;
    /** What the last sample from the eye found: some near ground in view not drawn yet. */
    private static volatile boolean eyeMissing = true;
    /**
     * Samples from the eye in a row that counted the ground in view column by column (not the shortcut for an eye
     * without sky, nor too few columns to judge) and found none of it missing.
     */
    private static volatile int eyeWhole;
    private static boolean eyeCounted;

    /** The pack reads this as each picture begins. */
    public static double current()
    {
        // The next sample is up to six frames away, and on arrival those frames are the slowest there are (the
        // Sachiel prologue's first shot, rig run s2: 1.5 s with the near ground the sky's colour).
        Vec3 last = sampledAt;
        if (last != null && !feedPass())
        {
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (closedHall(eye.y)) return 0;
            if (eye.distanceToSqr(last) > JUMP * JUMP) return 1;
        }
        return fill;
    }

    /** No other dimension reaches this deep. */
    static boolean closedHall(double y)
    {
        return y > HANGAR_BOTTOM && y < HANGAR_TOP;
    }

    /**
     * The near ground in view is drawn (the Sachiel prologue's opening waits for it, R66): 1 when the last two samples,
     * the last taken from within a jump of {@code camera}, counted the ground in view and found nothing missing, 0 when
     * not, -1 when it cannot tell (no Embeddium). One sample is not enough: on the rig (x0, 12-05) one said "nothing
     * missing" over a stage with 35 of 51 columns drawn, 2.5 s before the rest came.
     */
    public static int whole(Vec3 camera)
    {
        if (unavailable || !bind()) return -1;
        Vec3 last = sampledAt;
        return last != null && camera.distanceToSqr(last) <= JUMP * JUMP && !eyeMissing && eyeWhole >= 2 ? 1 : 0;
    }

    /** The command feed draws the world again inside a frame from a camera of its own, far from the eye. */
    private static boolean feedPass()
    {
        return EvaCommandFeedClient.isBroadcastRenderPass() || EvaCommandFeedClient.isOpticalRenderPass();
    }

    @SubscribeEvent
    public static void frame(RenderLevelStageEvent event)
    {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || unavailable || ++frames % SAMPLE_EVERY_FRAMES != 0) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !bind()) return;
        boolean missing;
        try
        {
            Object renderer = instance.invoke(null);
            missing = renderer != null && nearTerrainMissing(minecraft, event.getFrustum(), event.getCamera().getPosition(), renderer);
        }
        catch (ReflectiveOperationException failure)
        {
            unavailable = true;
            ProjectSeele.LOGGER.error("Embeddium section query rejected; LOD near fade left alone", failure);
            return;
        }
        fill = missing ? 1F : Math.max(0F, fill - RELEASE_PER_SAMPLE);
        if (!feedPass())
        {
            eyeMissing = missing;
            eyeWhole = !missing && eyeCounted ? eyeWhole + 1 : 0;
        }
    }

    private static boolean nearTerrainMissing(Minecraft minecraft, Frustum frustum, Vec3 camera, Object renderer)
            throws ReflectiveOperationException
    {
        var level = minecraft.level;
        int radius = (int) Math.ceil(minecraft.options.getEffectiveRenderDistance() * .7F);
        int centreX = SectionPos.blockToSectionCoord(camera.x), centreZ = SectionPos.blockToSectionCoord(camera.z);
        // A feed pass is judged as it always was and leaves the eye's own record alone.
        boolean eye = !feedPass(), arrived = false;
        if (eye)
        {
            arrived = sampledAt == null || camera.distanceToSqr(sampledAt) > JUMP * JUMP;
            sampledAt = camera;
            eyeCounted = false;
        }
        if (!level.canSeeSky(BlockPos.containing(camera)))
        {
            if (!level.dimension().location().toString().equals("projectseele:geofront")) return false;
            return interiorMissing(minecraft, frustum, renderer, centreX, centreZ, radius, camera.y);
        }
        int columns = 0, built = 0;
        boolean progress = false;
        if (eye) found.clear();
        for (int x = -radius; x <= radius; x++)
        {
            for (int z = -radius; z <= radius; z++)
            {
                if (x * x + z * z > radius * radius) continue;
                int cx = centreX + x, cz = centreZ + z;
                boolean loaded = level.hasChunk(cx, cz);
                int top = loaded ? level.getChunk(cx, cz).getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8) : level.getSeaLevel();
                if (top <= level.getMinBuildHeight()) continue;
                int cy = SectionPos.blockToSectionCoord(top - 1);
                var box = new AABB(cx * 16D, cy * 16D, cz * 16D, cx * 16D + 16D, cy * 16D + 16D, cz * 16D + 16D);
                if (!frustum.isVisible(box)) continue;
                columns++;
                long column = ChunkPos.asLong(cx, cz);
                if (loaded && (Boolean) sectionReady.invoke(renderer, cx, cy, cz))
                {
                    built++;
                    progress |= eye && waiting.contains(column);
                }
                else if (eye) found.add(column);
            }
        }
        if (!eye) return columns >= MINIMUM_COLUMNS && built < columns * BUILT_FRACTION;
        eyeCounted = columns >= MINIMUM_COLUMNS;
        LongOpenHashSet before = waiting;
        waiting = found;
        found = before;
        if (columns < MINIMUM_COLUMNS || built == columns) return false;
        long now = Util.getNanos();
        if (arrived || progress || built < columns * BUILT_FRACTION)
        {
            idleSamples = 0;
            progressed = now;
            return true;
        }
        // Most of the view is drawn. The columns still missing are either the far ones, which Embeddium builds last
        // (the owner's prologue, 12-04: the fill let go at 85% and the stage's far edge stood white for 2.5-7 s), or
        // hidden behind a hill, which it never builds. While columns that were missing keep arriving, and on
        // arrival at a new place, it is the former and the fill stays; once none has arrived for three samples
        // and 1.5 s it is the latter.
        return ++idleSamples < STALLED_SAMPLES || now - progressed < STALLED_NANOS;
    }

    private static boolean interiorMissing(Minecraft minecraft, Frustum frustum, Object renderer,
                                           int centreX, int centreZ, int radius, double eyeY)
            throws ReflectiveOperationException
    {
        var level = minecraft.level;
        if (level.getChunkSource().getChunkNow(centreX, centreZ) == null) return true;
        int eye = SectionPos.blockToSectionCoord(eyeY), sampled = 0, ready = 0;
        for (int dx = -radius; dx <= radius; dx += 2)
        {
            for (int dz = -radius; dz <= radius; dz += 2)
            {
                if (dx * dx + dz * dz > radius * radius) continue;
                int cx = centreX + dx, cz = centreZ + dz;
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null)
                {
                    if (frustum.isVisible(new AABB(cx * 16D, eyeY - 640, cz * 16D,
                            cx * 16D + 16, eyeY + 640, cz * 16D + 16))) sampled++;
                    continue;
                }
                for (int step = -1; step <= 1; step += 2)
                {
                    // A cave's exposed floor and roof can be hundreds of blocks apart.
                    int first = step < 0 ? eye : eye + 1;
                    for (int cy = first; Math.abs(cy - eye) <= 40; cy += step)
                    {
                        if (cy < level.getMinSection() || cy >= level.getMaxSection()) break;
                        if (chunk.getSection(level.getSectionIndexFromSectionY(cy)).hasOnlyAir()) continue;
                        var bounds = new AABB(cx * 16D, cy * 16D, cz * 16D,
                                cx * 16D + 16, cy * 16D + 16, cz * 16D + 16);
                        if (frustum.isVisible(bounds))
                        {
                            sampled++;
                            if ((Boolean) sectionReady.invoke(renderer, cx, cy, cz)) ready++;
                        }
                        break;
                    }
                }
            }
        }
        return sampled >= MINIMUM_COLUMNS && ready < sampled * BUILT_FRACTION;
    }

    private static boolean bind()
    {
        if (sectionReady != null) return true;
        if (!ModList.get().isLoaded("embeddium"))
        {
            unavailable = true;
            return false;
        }
        try
        {
            var type = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
            instance = type.getMethod("instanceNullable");
            sectionReady = type.getMethod("isSectionReady", int.class, int.class, int.class);
            return true;
        }
        catch (ReflectiveOperationException failure)
        {
            unavailable = true;
            ProjectSeele.LOGGER.error("Embeddium section query missing; LOD near fade left alone", failure);
            return false;
        }
    }

    private DhNearFillR61() { }
}
