package com.projectseele.client;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.NativeImage;
import com.projectseele.ProjectSeele;
import com.projectseele.client.map.BattleMapViewR66;
import com.projectseele.client.map.MonitorRasterR66;
import com.projectseele.client.render.ShaderShadowPassR44;
import com.projectseele.config.SeeleConfig;
import com.projectseele.network.ClientboundBattleMapR66;
import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleTerrainR66;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Client side of the command room's battle screens (R66): holds what the server last reported, paints the
 * wireframe battle maps on a background thread, and, when this client is the one asked, draws the live broadcast
 * from the server's news camera (the pass itself is {@link EvaCommandFeedClient#captureBroadcastIfDue}).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BattleMapClientR66
{
    public static final int OBLIQUE_WIDTH = 512, OBLIQUE_HEIGHT = 630, PLAN_WIDTH = 640, PLAN_HEIGHT = 360;
    public static final float OBLIQUE_ASPECT = OBLIQUE_WIDTH / (float) OBLIQUE_HEIGHT;
    public static final ResourceLocation OBLIQUE_ID = new ResourceLocation(ProjectSeele.MODID, "dynamic/battle_map_r66");
    public static final ResourceLocation PLAN_ID = new ResourceLocation(ProjectSeele.MODID, "dynamic/battle_plan_r66");
    private static final long PACKET_STALE_NANOS = 30_000_000_000L, RENDER_STALE_NANOS = 2_000_000_000L;
    private static final long LOOK_EASE_NANOS = 250_000_000L;

    private static int flags;
    private static BattleBroadcastR66.Shot shot;
    private static double[] lookFrom, lookTo;
    private static long lookNanos;
    private static List<BattleBroadcastR66.Contact> contacts = List.of();
    private static long packetNanos;
    private static BattleMapViewR66.Frame shownFrame;
    private static long frameNanos;

    private static DynamicTexture oblique, plan;
    private static long nextPaintNanos;
    private static final AtomicBoolean PAINTING = new AtomicBoolean();
    private record Painted(NativeImage oblique, NativeImage plan) {}
    private static final AtomicReference<Painted> PAINTED = new AtomicReference<>();
    private static boolean warnedEmbeddium, warnedShaders;
    private static long passNanos, passCount;

    private BattleMapClientR66() {}

    public static void accept(ClientboundBattleMapR66 packet)
    {
        long now = System.nanoTime();
        flags = packet.flags;
        shot = packet.shot;
        contacts = packet.contacts;
        packetNanos = now;
        if (packet.shot != null)
        {
            double[] next = {packet.lookX, packet.lookY, packet.lookZ};
            lookFrom = lookTo == null ? next : look(now);
            lookTo = next;
            lookNanos = now;
        }
        else
        {
            lookFrom = lookTo = null;
        }
    }

    public static void reset()
    {
        flags = 0;
        shot = null;
        lookFrom = lookTo = null;
        contacts = List.of();
        packetNanos = 0L;
        shownFrame = null;
        BattleHologramClientR66.reset();
    }

    /** The last reported Angels and Units. */
    public static List<BattleBroadcastR66.Contact> contacts()
    {
        return contacts;
    }

    /** "LIVE HELI-1" while the broadcast arrives, "NO SIGNAL" in a battle without it, null with no Angel. */
    public static String broadcastCaption()
    {
        if (BattleBroadcastR66.primary(contacts) == null) return null;
        return liveReported() && shot != null ? "LIVE " + shot.label() : "NO SIGNAL";
    }

    private static boolean fresh(long staleNanos)
    {
        return packetNanos != 0L && System.nanoTime() - packetNanos <= staleNanos;
    }

    /** The server has the battle screens on (or this client has heard nothing yet, and keeps the pilot feeds). */
    public static boolean battleScreens()
    {
        return fresh(PACKET_STALE_NANOS) && (flags & ClientboundBattleMapR66.BATTLE_SCREENS) != 0;
    }

    public static boolean liveReported()
    {
        return (flags & ClientboundBattleMapR66.LIVE) != 0;
    }

    private static double[] look(long now)
    {
        if (lookTo == null) return null;
        if (lookFrom == null) return lookTo;
        double k = Math.min(1.0D, (now - lookNanos) / (double) LOOK_EASE_NANOS);
        return new double[] {lookFrom[0] + (lookTo[0] - lookFrom[0]) * k, lookFrom[1] + (lookTo[1] - lookFrom[1]) * k,
                lookFrom[2] + (lookTo[2] - lookFrom[2]) * k};
    }

    /** The broadcast camera, only inside the broadcast pass. */
    public static BattleBroadcastR66.Pose broadcastPose(float partial)
    {
        if (!EvaCommandFeedClient.isBroadcastRenderPass()) return null;
        Minecraft minecraft = Minecraft.getInstance();
        BattleBroadcastR66.Shot current = shot;
        double[] at = look(System.nanoTime());
        if (current == null || at == null || minecraft.level == null) return null;
        return current.pose(at[0], at[1], at[2], minecraft.level.getGameTime() + partial);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles event)
    {
        BattleBroadcastR66.Pose pose = broadcastPose((float) event.getPartialTick());
        if (pose == null) return;
        // Shakes and rolls belong to the pilot's own view, never to the news camera.
        event.setYaw(pose.yaw());
        event.setPitch(pose.pitch());
        event.setRoll(0.0F);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov event)
    {
        BattleBroadcastR66.Pose pose = broadcastPose((float) event.getPartialTick());
        if (pose != null) event.setFOV(pose.fov());
    }

    /** Draws a broadcast frame before the normal frame when this client is the camera and allowed to be. */
    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent event)
    {
        if (event.phase != TickEvent.Phase.START || !fresh(RENDER_STALE_NANOS)
                || (flags & ClientboundBattleMapR66.RENDER) == 0 || shot == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.isPaused()
                || !SeeleConfig.BROADCAST_RENDER.get()) return;
        if (!ModList.get().isLoaded("embeddium") && !ModList.get().isLoaded("rubidium"))
        {
            // Vanilla's section graph is rebuilt off-thread from the player's own view; a camera hundreds of
            // blocks away would draw holes. Sending nothing lets the server ask another client.
            if (!warnedEmbeddium) ProjectSeele.LOGGER.info("NERV broadcast: asked to draw, but Embeddium is not installed");
            warnedEmbeddium = true;
            return;
        }
        if (ShaderShadowPassR44.enabled() && !SeeleConfig.BROADCAST_WITH_SHADERS.get())
        {
            if (!warnedShaders) ProjectSeele.LOGGER.info("NERV broadcast: asked to draw, declined while a shader pack is in use");
            warnedShaders = true;
            return;
        }
        EvaCommandFeedClient.captureBroadcastIfDue(event.renderTickTime, SeeleConfig.BROADCAST_FPS.get(),
                SeeleConfig.BROADCAST_WIDTH.get(), overlay(minecraft));
    }

    /** The broadcast's on-screen captions: camera, subject and distance, local time. */
    private static String[] overlay(Minecraft minecraft)
    {
        BattleBroadcastR66.Contact primary = BattleBroadcastR66.primary(contacts);
        BattleBroadcastR66.Shot current = shot;
        long day = minecraft.level == null ? 0 : Math.floorMod(minecraft.level.getDayTime() + 6000L, 24000L);
        String clock = String.format(Locale.ROOT, "%02d:%02d", day / 1000, day % 1000 * 60 / 1000);
        return new String[] {current == null ? "" : current.label(),
                primary == null ? "" : primary.name() + String.format(Locale.ROOT, "  %dM", Math.round(current == null ? 0 : current.distance())),
                clock};
    }

    /** Called for each broadcast pass with its cost, for the periodic log line. */
    static void passCost(long nanos)
    {
        passNanos += nanos;
        passCount++;
        if (passCount % 120 == 0)
        {
            ProjectSeele.LOGGER.info("NERV broadcast: {} frames drawn, mean pass {} ms", passCount,
                    String.format(Locale.ROOT, "%.1f", passNanos / 1e6 / passCount));
        }
    }

    /**
     * Keeps the two map textures current while a screen shows them: a finished background paint is uploaded here,
     * on the render thread, and the next paint starts once the configured interval has passed.
     */
    public static void prepareMaps(Minecraft minecraft)
    {
        Painted done = PAINTED.getAndSet(null);
        if (done != null)
        {
            oblique = upload(minecraft, oblique, OBLIQUE_ID, done.oblique());
            plan = upload(minecraft, plan, PLAN_ID, done.plan());
        }
        if (oblique == null)
        {
            // A blank map until the first paint, so the screen never samples a missing texture.
            oblique = upload(minecraft, null, OBLIQUE_ID, blank(OBLIQUE_WIDTH, OBLIQUE_HEIGHT));
            plan = upload(minecraft, null, PLAN_ID, blank(PLAN_WIDTH, PLAN_HEIGHT));
        }
        long now = System.nanoTime();
        if (now < nextPaintNanos || !PAINTING.compareAndSet(false, true)) return;
        nextPaintNanos = now + 1_000_000_000L / SeeleConfig.BATTLE_MAP_FPS.get();
        List<BattleBroadcastR66.Contact> snapshot = contacts;
        BattleMapViewR66.Frame wanted = BattleMapViewR66.frame(snapshot);
        double k = shownFrame == null ? 1 : 1 - Math.exp(-(now - frameNanos) / 1e9 / 0.8D);
        shownFrame = BattleMapViewR66.ease(shownFrame, wanted, k);
        frameNanos = now;
        BattleMapViewR66.Frame frame = shownFrame;
        boolean battle = BattleBroadcastR66.primary(snapshot) != null;
        String broadcast = broadcastCaption();
        BattleMapViewR66.Caption caption = new BattleMapViewR66.Caption(battle, broadcast);
        long millis = System.currentTimeMillis();
        Util.backgroundExecutor().execute(() ->
        {
            try
            {
                BattleMapViewR66.Terrain terrain = terrain();
                MonitorRasterR66 main = new MonitorRasterR66(OBLIQUE_WIDTH, OBLIQUE_HEIGHT);
                BattleMapViewR66.paint(main, BattleMapViewR66.OBLIQUE, frame, terrain, snapshot, caption, millis);
                MonitorRasterR66 flat = new MonitorRasterR66(PLAN_WIDTH, PLAN_HEIGHT);
                BattleMapViewR66.paint(flat, BattleMapViewR66.PLAN, frame, terrain, snapshot, caption, millis);
                Painted old = PAINTED.getAndSet(new Painted(image(main), image(flat)));
                if (old != null)
                {
                    old.oblique().close();
                    old.plan().close();
                }
            }
            catch (RuntimeException failure)
            {
                ProjectSeele.LOGGER.warn("Battle map paint failed", failure);
            }
            finally
            {
                PAINTING.set(false);
            }
        });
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

    private static NativeImage blank(int width, int height)
    {
        MonitorRasterR66 raster = new MonitorRasterR66(width, height);
        raster.fill(BattleMapViewR66.BACK);
        return image(raster);
    }

    private static NativeImage image(MonitorRasterR66 raster)
    {
        // Built on the painting thread; only the upload needs the render thread.
        NativeImage image = new NativeImage(raster.width, raster.height, false);
        int[] pixels = raster.pixels;
        for (int y = 0, i = 0; y < raster.height; y++)
            for (int x = 0; x < raster.width; x++, i++) image.setPixelRGBA(x, y, pixels[i]);
        return image;
    }

    private static DynamicTexture upload(Minecraft minecraft, DynamicTexture texture, ResourceLocation id,
                                         NativeImage image)
    {
        if (texture == null)
        {
            texture = new DynamicTexture(image);
            minecraft.getTextureManager().register(id, texture);
        }
        else
        {
            NativeImage previous = texture.getPixels();
            texture.setPixels(image);
            if (previous != null && previous != image) previous.close();
        }
        texture.upload();
        texture.setFilter(true, false);
        return texture;
    }
}
