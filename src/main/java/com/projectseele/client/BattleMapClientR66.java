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
    /** The oblique map again in the reserve hall's corner screen's shape (CommandRoomR66), painted only while it is shown. */
    public static final int CORNER_WIDTH = 426, CORNER_HEIGHT = 630;
    public static final ResourceLocation CORNER_ID = new ResourceLocation(ProjectSeele.MODID, "dynamic/battle_map_corner_r66");
    private static final long CORNER_WANTED_NANOS = 2_000_000_000L;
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

    private static DynamicTexture oblique, plan, corner;
    private static long nextPaintNanos, cornerWantedNanos;
    private static final AtomicBoolean PAINTING = new AtomicBoolean();
    /** {@code corner} is null when no corner screen asked for it. */
    private record Painted(NativeImage oblique, NativeImage plan, NativeImage corner) {}
    private static final AtomicReference<Painted> PAINTED = new AtomicReference<>();
    private static boolean warnedEmbeddium, warnedShaders;
    private static long passNanos, passCount;
    private static final com.projectseele.client.map.BroadcastCostR66 COST = new com.projectseele.client.map.BroadcastCostR66();
    /** Review switch: a prologue viewer goes on drawing the broadcast under shaders, to measure what that does to the picture (FrameFlickerDiagR66). */
    private static final boolean PROLOGUE_BROADCAST = Boolean.getBoolean("projectseele.prologueBroadcastR66");
    /** What the current (or last) broadcast pass was about, for its log line. */
    private static BattleBroadcastR66.Pose passPose;
    private static double[] passLook;
    private static int passShot = -1, loggedShot = -1, passSubjectId = Integer.MIN_VALUE, passGiantsDrawn;
    private static boolean passSubjectDrawn;
    private static String passSubject = "", passDayNight = "";
    private static final StringBuilder PASS_DRAWN = new StringBuilder();

    private BattleMapClientR66() {}

    public static void accept(ClientboundBattleMapR66 packet)
    {
        long now = net.minecraft.Util.getNanos();
        flags = packet.flags;
        // A cut goes straight to the new shot's look point; within a shot the point is eased between packets.
        boolean cut = shot == null || packet.shot == null || shot.start() != packet.shot.start() || shot.kind() != packet.shot.kind();
        shot = packet.shot;
        contacts = packet.contacts;
        packetNanos = now;
        if (packet.shot != null)
        {
            double[] next = {packet.lookX, packet.lookY, packet.lookZ};
            lookFrom = lookTo == null || cut ? next : look(now);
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
        return packetNanos != 0L && net.minecraft.Util.getNanos() - packetNanos <= staleNanos;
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
        double[] at = look(net.minecraft.Util.getNanos());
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
        if (pose != null) event.setFOV(EvaCommandFeedClient.broadcastFov(pose.fov()));
    }

    /** Draws a broadcast frame before the normal frame when this client is the camera and allowed to be. */
    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent event)
    {
        if (event.phase != TickEvent.Phase.START) return;
        COST.frameStart(System.nanoTime());
        BroadcastReadbackR66.poll();
        if (!fresh(RENDER_STALE_NANOS) || (flags & ClientboundBattleMapR66.RENDER) == 0 || shot == null) return;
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
        // R66 (the owner, 2026-12-04: the screen kept flashing through the UN prologue seen from the command room).
        // A shader pack's pipeline has one set of buffers: for a broadcast frame they are resized and cleared, and
        // again for the frame after it, so whatever the pack carries from frame to frame (temporal anti-aliasing,
        // its cloud and reflection history) starts over at every broadcast frame. On the review rig 90 of the 154
        // prologue frames drawn right after a broadcast pass stood out from the frames round them, twice a second;
        // with no passes one frame of the whole prologue did. The server no longer counts a prologue viewer as the
        // room's audience (BattleMapDirectorR66); asked for another player's sake, his client sends nothing and the
        // server asks someone else.
        if (!PROLOGUE_BROADCAST && ShaderShadowPassR44.enabled() && SachielPrologueClientR66.directed()) return;
        int fps = SeeleConfig.BROADCAST_FPS.get(), width = SeeleConfig.BROADCAST_WIDTH.get();
        boolean async = SeeleConfig.BROADCAST_ASYNC_READBACK.get();
        // Without a shader pack nothing is resized for a small frame, and the window's size would only cost more.
        boolean windowSize = SeeleConfig.BROADCAST_WINDOW_SIZE.get() && ShaderShadowPassR44.enabled();
        // Out of view only where no other player can be waiting for the frames.
        boolean inViewOnly = SeeleConfig.BROADCAST_ONLY_IN_VIEW.get() && minecraft.hasSingleplayerServer()
                && !minecraft.getSingleplayerServer().isPublished();
        String closed = COST.switches(String.format(Locale.ROOT,
                "shaders %s, shadows %s, async readback %s, only in view %s, window size %s, %d fps, %d px",
                onOff(ShaderShadowPassR44.enabled()), onOff(SeeleConfig.BROADCAST_SHADOWS.get()), onOff(async),
                onOff(inViewOnly), onOff(windowSize), fps, width));
        if (closed != null) ProjectSeele.LOGGER.info(closed);
        EvaCommandFeedClient.captureBroadcastIfDue(event.renderTickTime, fps, width, overlay(minecraft),
                inViewOnly && !EvaCommandFeedClient.broadcastInView(), async, windowSize);
    }

    private static String onOff(boolean value)
    {
        return value ? "on" : "off";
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

    /**
     * Start of a broadcast pass (render thread): the surface's day and night from the news camera, and which of this
     * client's entities the shot is about, so the frame's log line can say whether it was drawn and where it fell.
     */
    static void beginBroadcastPass(Minecraft minecraft, float partial)
    {
        BattleBroadcastR66.Pose pose = broadcastPose(partial);
        passPose = pose;
        passLook = look(net.minecraft.Util.getNanos());
        passShot = shot == null ? -1 : shot.number();
        passSubjectId = Integer.MIN_VALUE;
        passSubjectDrawn = false;
        passGiantsDrawn = 0;
        PASS_DRAWN.setLength(0);
        passSubject = "none";
        passDayNight = "";
        if (pose == null || minecraft.level == null) return;
        SurfaceDayNightClientR66.beginCameraPass(pose.y());
        passDayNight = SurfaceDayNightClientR66.passState();
        BattleBroadcastR66.Contact primary = BattleBroadcastR66.primary(contacts);
        if (primary == null) return;
        net.minecraft.world.entity.Entity subject = null;
        double best = 32.0D * 32.0D;
        for (net.minecraft.world.entity.Entity entity : minecraft.level.entitiesForRendering())
        {
            if (!(entity instanceof com.projectseele.entity.Angel)) continue;
            double d = entity.distanceToSqr(primary.x(), primary.y(), primary.z());
            if (d < best)
            {
                best = d;
                subject = entity;
            }
        }
        if (subject == null)
        {
            passSubject = primary.name() + " not on this client";
            return;
        }
        passSubjectId = subject.getId();
        var centre = subject.getBoundingBox().getCenter();
        // The frame that goes out is 16:9 at the camera's field of view, whatever size the pass was drawn at.
        double[] screen = screen(pose, centre.x, centre.y, centre.z, 16F / 9F);
        passSubject = String.format(Locale.ROOT, "%s #%d %.0fm screen (%.2f, %.2f)", primary.name(), subject.getId(),
                Math.sqrt(subject.distanceToSqr(pose.x(), pose.y(), pose.z())), screen[0], screen[1]);
    }

    static void endBroadcastPass()
    {
        SurfaceDayNightClientR66.endCameraPass();
    }

    /** Each entity the broadcast pass's frustum test saw (LargeStructureRenderMixin): counts the giants it kept. */
    public static void noteBroadcastEntity(net.minecraft.world.entity.Entity entity, boolean drawn)
    {
        if (entity.getId() == passSubjectId) passSubjectDrawn = drawn;
        if (!drawn || !com.projectseele.world.FacilityVisibilityR54.giant(entity)) return;
        passGiantsDrawn++;
        if (PASS_DRAWN.length() < 160) PASS_DRAWN.append(PASS_DRAWN.length() == 0 ? "" : " ")
                .append(net.minecraft.world.entity.EntityType.getKey(entity.getType()).getPath());
    }

    /**
     * Where a point falls in the camera's frame: -1..1 across (right positive) and up (top positive); beyond 1 it is
     * out of the frame. NaN behind the camera.
     */
    static double[] screen(BattleBroadcastR66.Pose pose, double x, double y, double z, float aspect)
    {
        double yaw = Math.toRadians(pose.yaw()), pitch = Math.toRadians(pose.pitch());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        // Right = forward x world up; up = right x forward.
        double rx = -fz, rz = fx, rl = Math.sqrt(rx * rx + rz * rz);
        rx /= rl;
        rz /= rl;
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double dx = x - pose.x(), dy = y - pose.y(), dz = z - pose.z();
        double depth = dx * fx + dy * fy + dz * fz;
        if (depth <= 0) return new double[] {Double.NaN, Double.NaN};
        double half = Math.tan(Math.toRadians(pose.fov()) / 2.0D);
        return new double[] {(dx * rx + dz * rz) / depth / (half * aspect), (dx * ux + dy * uy + dz * uz) / depth / half};
    }

    /**
     * Called for each broadcast pass with its cost: the periodic mean, and a line per frame at each new shot and every
     * tenth frame with the camera, the look point, the subject (on this client, where in the frame, drawn) and the
     * giants the pass drew.
     */
    /** Broadcast frames this client has drawn so far (a review tool looks for flicker right after one). */
    public static int passCount()
    {
        return (int) passCount;
    }

    static void passCost(long nanos, long worldNanos, long readNanos)
    {
        passNanos += nanos;
        passCount++;
        if (passCount % 120 == 0)
        {
            ProjectSeele.LOGGER.info("NERV broadcast: {} frames drawn, mean pass {} ms", passCount,
                    String.format(Locale.ROOT, "%.1f", passNanos / 1e6 / passCount));
        }
        COST.pass(nanos, worldNanos, readNanos);
        String window = COST.afterPass();
        if (window != null) ProjectSeele.LOGGER.info(window);
        BattleBroadcastR66.Pose pose = passPose;
        if (pose == null || (passShot == loggedShot && passCount % 10 != 0)) return;
        loggedShot = passShot;
        double[] at = passLook == null ? new double[] {Double.NaN, Double.NaN, Double.NaN} : passLook;
        Minecraft minecraft = Minecraft.getInstance();
        ProjectSeele.LOGGER.info(String.format(Locale.ROOT,
                "NERV broadcast frame %d: shot %d %s camera (%.0f, %.0f, %.0f) yaw %.1f pitch %.1f fov %.1f look (%.0f, %.0f, %.0f)"
                        + " subject %s %s; giants drawn %d [%s]; %s; surface %s; %.1f ms",
                passCount, passShot, shot == null ? "" : shot.label(), pose.x(), pose.y(), pose.z(), pose.yaw(),
                pose.pitch(), pose.fov(), at[0], at[1], at[2], passSubject,
                passSubjectId == Integer.MIN_VALUE ? "" : passSubjectDrawn ? "drawn" : "NOT drawn", passGiantsDrawn,
                PASS_DRAWN, minecraft.levelRenderer.getEntityStatistics(), passDayNight, nanos / 1e6));
    }

    /** A broadcast frame read back later (BroadcastReadbackR66) was copied out of the card at this cost. */
    static void collectCost(long nanos)
    {
        COST.collect(nanos);
    }

    /**
     * Keeps the map textures current while a screen shows them: a finished background paint is uploaded here, on the
     * render thread, and the next paint starts once the configured interval has passed. {@code withCorner}: a corner
     * screen shows the map this frame, so the next paints draw its shape too.
     */
    public static void prepareMaps(Minecraft minecraft, boolean withCorner)
    {
        long now = net.minecraft.Util.getNanos();
        if (withCorner) cornerWantedNanos = now;
        Painted done = PAINTED.getAndSet(null);
        if (done != null)
        {
            oblique = upload(minecraft, oblique, OBLIQUE_ID, done.oblique());
            plan = upload(minecraft, plan, PLAN_ID, done.plan());
            if (done.corner() != null) corner = upload(minecraft, corner, CORNER_ID, done.corner());
        }
        if (oblique == null)
        {
            // A blank map until the first paint, so the screen never samples a missing texture.
            oblique = upload(minecraft, null, OBLIQUE_ID, blank(OBLIQUE_WIDTH, OBLIQUE_HEIGHT));
            plan = upload(minecraft, null, PLAN_ID, blank(PLAN_WIDTH, PLAN_HEIGHT));
        }
        if (withCorner && corner == null) corner = upload(minecraft, null, CORNER_ID, blank(CORNER_WIDTH, CORNER_HEIGHT));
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
        long millis = net.minecraft.Util.getMillis();
        boolean paintCorner = now - cornerWantedNanos < CORNER_WANTED_NANOS;
        Util.backgroundExecutor().execute(() ->
        {
            try
            {
                BattleMapViewR66.Terrain terrain = terrain();
                MonitorRasterR66 main = new MonitorRasterR66(OBLIQUE_WIDTH, OBLIQUE_HEIGHT);
                BattleMapViewR66.paint(main, BattleMapViewR66.OBLIQUE, frame, terrain, snapshot, caption, millis);
                MonitorRasterR66 flat = new MonitorRasterR66(PLAN_WIDTH, PLAN_HEIGHT);
                BattleMapViewR66.paint(flat, BattleMapViewR66.PLAN, frame, terrain, snapshot, caption, millis);
                NativeImage tall = null;
                if (paintCorner)
                {
                    MonitorRasterR66 side = new MonitorRasterR66(CORNER_WIDTH, CORNER_HEIGHT);
                    BattleMapViewR66.paint(side, BattleMapViewR66.OBLIQUE, frame, terrain, snapshot, caption, millis);
                    tall = image(side);
                }
                Painted old = PAINTED.getAndSet(new Painted(image(main), image(flat), tall));
                if (old != null)
                {
                    old.oblique().close();
                    old.plan().close();
                    if (old.corner() != null) old.corner().close();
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
