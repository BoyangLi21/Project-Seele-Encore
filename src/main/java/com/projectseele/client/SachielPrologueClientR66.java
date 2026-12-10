package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.fx.ClientFxManager;
import com.projectseele.client.fx.SachielPrologueFxR66;
import com.projectseele.client.screen.StaffConversationScreen;
import com.projectseele.entity.FirstBattleClip;
import com.projectseele.entity.SachielEntity;
import com.projectseele.entity.SachielGameplayMotionR32;
import com.projectseele.entity.SachielTacticsR34;
import com.projectseele.network.ClientboundAtFieldRipplePacket;
import com.projectseele.network.ClientboundCrossExplosionPacket;
import com.projectseele.network.ClientboundSachielPrologueR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundSachielPrologueSkipR66;
import com.projectseele.registry.ModSounds;
import com.projectseele.world.SachielPrologueTimelineR66;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * R66 Sachiel UN prologue, client side: the directed camera and letterbox for mission participants wherever they are
 * (the server moves their chunk window onto the stage and sends the actor), and for everyone near the route the whole
 * UN battle from the shared timeline: the client turns its shots, lances, kills and the N² mine into effects and sounds
 * (SachielPrologueFxR66 draws them; server particles and sounds cannot reach a commander deep below the city). Enter
 * asks the server to skip.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class SachielPrologueClientR66
{
    private static boolean active, camera;
    private static long origin;
    private static int actorId = -1, processed = -1, steps = -1;
    /**
     * The prologue's clock on this client, in ticks: a tick a tick, eased toward the server's time instead of jumping
     * with every time packet and every resent start packet (those jumps stuttered the walk, owner 2026-12-02).
     * {@link #elapsed} reads between the last two ticks' values, like an entity's position between its old and new.
     */
    private static double clock, clockBefore;
    private static boolean clocked;
    /** The actor as this client last placed it: the next tick's old position, so it is drawn moving smoothly. */
    private static int drivenId = -1, drivenLeg = -1;
    private static double drivenX, drivenZ;
    private static float drivenYaw;
    /** When the blast's shock front reached the camera (the roar and the shaking start), or -1. */
    private static int shockAt = -1;
    private static Route route;
    private static Vec3 blast, lastActor;
    private static CameraType savedCamera;
    private static ClientLevel world;
    private static final Random RANDOM = new Random();
    /** Sounds waiting for the distance between their source and the camera (the N² roar, far explosions). */
    private record Delayed(int tick, Vec3 at, Supplier<SoundEvent> sound, float gain, float pitch) {}
    private static final List<Delayed> DELAYED = new ArrayList<>();
    /**
     * The hand-back check (the owner, 2026-12-04: after the prologue the whole map round him stayed unloaded): how
     * many chunks this client held round the player when the directed view began, and when to count them again
     * after it ended. The last shot whose chunks were counted is {@link #shotCounted}.
     */
    private static int heldBefore = -1, shotCounted = -1;
    private static long handBackCheck = Long.MIN_VALUE;
    private static boolean handBackRetried;
    /**
     * The opening (R66, the owner 2026-12-05: the stage first, the static only when that runs late). The stage's
     * chunks reach this client and are built in the first shot's view over its first seconds; until then that shot
     * is pieces of ground over white (under a shader pack the far view is left out near the camera). The server waits
     * on the first frame ({@code holding}: start packets with elapsed -1) while the camera stands there and the
     * ground is built; static lies over the picture, as over a cut, from the moment the view is taken. Once the near
     * ground in view is drawn (DhNearFillR61.whole) this client tells the server, which begins the show when every
     * viewer has, or after its own limit; the static lifts as the show begins with the picture whole, or, when the
     * server began first, once the picture is whole and {@link #COVER_AFTER} ticks of the show at most.
     * {@link #COVER_LEAST} ticks at least, {@link #COVER_MOST} ticks from the view taken at most (the owner 2026-12-05:
     * five seconds of static at the longest). {@code coverFrom} and {@code rolledAt} are game ticks (the view taken, the
     * show begun); {@code coverTo} is the prologue's clock when the static began to lift (NaN before).
     * -Dprojectseele.prologueOpeningCoverR66=false leaves the static out (the wait on the server still happens).
     */
    private static final boolean COVER = !"false".equals(System.getProperty("projectseele.prologueOpeningCoverR66"));
    /** Review switch: a log line every 5 ticks of what the opening goes by, until the static lifts. */
    private static final boolean COVER_TRACE = Boolean.getBoolean("projectseele.prologueOpeningTraceR66");
    private static final int COVER_LEAST = 10, COVER_AFTER = 80, COVER_MOST = 100, COVER_FADE = 12;
    private static double coverTo = Double.NaN;
    private static long coverFrom = Long.MIN_VALUE, rolledAt = Long.MIN_VALUE;
    private static boolean holding, readySent;

    private SachielPrologueClientR66() {}

    public static void accept(ClientboundSachielPrologueR66 packet)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!packet.active()) { stop(); return; }
        Route next;
        try { next = Route.decode(packet.route()); }
        catch (RuntimeException bad) { ProjectSeele.LOGGER.warn("R66 prologue route rejected", bad); return; }
        boolean fresh = !active || world != mc.level;
        // elapsed -1: the show waits on its first frame for the stage (the opening above).
        int elapsed = Math.max(0, packet.elapsed());
        boolean wasHolding = holding;
        holding = packet.elapsed() < 0;
        if (fresh)
        {
            blast = null; lastActor = null; steps = -1; shockAt = -1; drivenId = -1; clocked = false;
            DELAYED.clear(); SachielPrologueFxR66.clear();
            processed = elapsed - 1;
        }
        if (wasHolding && !holding) rolledAt = mc.level.getGameTime();
        world = mc.level;
        active = true;
        route = next;
        // The start packet comes again every two seconds: only the clock's target moves, never the clock itself.
        origin = mc.level.getGameTime() - elapsed;
        actorId = packet.actor();
        SachielTacticsR34.walkSource = WALK;
        if (blast == null && elapsed > N2_BLAST)
        {
            // Joined after the mine went off: the cloud still stands where the actor stood.
            Vec3 at = SachielPrologueTimelineR66.actor(route, N2_BLAST);
            blast = new Vec3(at.x, ground().y(at.x, at.z, at.y), at.z);
        }
        if (packet.camera() && !camera)
        {
            // The start packet is sent before the stage moves the window, so this is the player's own surroundings.
            heldBefore = mc.player == null ? -1 : held(mc, mc.player.chunkPosition(), mc.options.getEffectiveRenderDistance())[0];
            handBackCheck = Long.MIN_VALUE;
            shotCounted = -1;
            coverTo = Double.NaN;
            coverFrom = mc.level.getGameTime();
            rolledAt = holding ? Long.MIN_VALUE : coverFrom;
            readySent = false;
            camera = true;
            savedCamera = mc.options.getCameraType();
            if (mc.screen instanceof StaffConversationScreen) mc.setScreen(null);
        }
    }

    private static void stop()
    {
        var mc = Minecraft.getInstance();
        if (camera && savedCamera != null) mc.options.setCameraType(savedCamera);
        if (camera && mc.level != null) { handBackCheck = mc.level.getGameTime() + 100; handBackRetried = false; }
        active = camera = holding = false;
        savedCamera = null;
        actorId = -1;
        route = null;
        DELAYED.clear();
    }

    /** Chunks the client holds in the square of {@code radius} round {@code centre}: held, cells, and the nearest missing one's offset. */
    private static int[] held(Minecraft mc, ChunkPos centre, int radius)
    {
        int held = 0, cells = 0, nearX = 0, nearZ = 0, near = Integer.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
            {
                cells++;
                if (mc.level.getChunkSource().hasChunk(centre.x + dx, centre.z + dz)) { held++; continue; }
                if (dx * dx + dz * dz < near) { near = dx * dx + dz * dz; nearX = dx; nearZ = dz; }
            }
        return new int[] {held, cells, nearX, nearZ};
    }

    /**
     * One tick of the opening: tells the server once the first picture is whole (or this client cannot tell), and
     * lifts the static once the show has begun and the picture is whole, or {@link #COVER_AFTER} ticks into the show.
     */
    private static void opening(Minecraft mc)
    {
        long now = mc.level.getGameTime(), since = now - coverFrom;
        int whole = DhNearFillR61.whole(mc.gameRenderer.getMainCamera().getPosition());
        if (COVER_TRACE && since % 5 == 0)
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue opening trace t={} holding={} whole={} fill={} chunks={}", since, holding, whole,
                    String.format("%.2f", DhNearFillR61.current()), mc.level.getChunkSource().getLoadedChunksCount());
        if (since < COVER_LEAST) return;
        if (whole != 0 && !readySent)
        {
            readySent = true;
            com.projectseele.network.SeeleNetwork.CHANNEL.sendToServer(new com.projectseele.network.ServerboundSachielPrologueReadyR66());
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue opening: first picture {} after {} ticks on the stage{}", whole > 0 ? "whole" : "not judged (no Embeddium)",
                    since, holding ? ", told the server" : " (the show had begun)");
        }
        if (holding || rolledAt == Long.MIN_VALUE) return;
        boolean late = now - rolledAt >= COVER_AFTER || since >= COVER_MOST;
        if (whole == 0 && !late) return;
        coverTo = clock;
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue opening cover lifted {} ticks after the view was taken, {} after the show began ({})",
                since, now - rolledAt, whole != 0 ? "picture whole" : "the most it stays into the show");
    }

    /** The opening cover's strength now: 1 until the picture is whole, then down to 0 over {@link #COVER_FADE} ticks. */
    private static float cover(double t)
    {
        if (!COVER || !camera) return 0;
        if (Double.isNaN(coverTo)) return 1;
        return 1 - (float) Mth.smoothstep(Mth.clamp((t - coverTo) / COVER_FADE, 0, 1));
    }

    /** Five seconds after the directed view ends, and once more ten seconds later if chunks are still missing. */
    private static void checkHandBack(Minecraft mc)
    {
        if (mc.level == null || mc.level != world || mc.player == null) { handBackCheck = Long.MIN_VALUE; return; }
        if (mc.level.getGameTime() < handBackCheck) return;
        int[] h = held(mc, mc.player.chunkPosition(), mc.options.getEffectiveRenderDistance());
        boolean whole = h[0] >= heldBefore;
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue hand-back: player chunk {} has {} of {} chunks in view, {} before the prologue, nearest missing {}{}",
                mc.player.chunkPosition(), h[0], h[1], heldBefore, h[0] == h[1] ? "none" : "(" + h[2] + ", " + h[3] + ") from the player",
                whole ? "" : handBackRetried ? " - STILL SHORT" : " - short, counting again in 10 s");
        if (whole || handBackRetried) handBackCheck = Long.MIN_VALUE;
        else { handBackRetried = true; handBackCheck = mc.level.getGameTime() + 200; }
    }

    /** The directed view is on: the camera, letterbox and Enter belong to the prologue. */
    public static boolean directed()
    {
        return active && camera;
    }

    /** The prologue's scene is being drawn here (with or without the camera). */
    public static boolean running()
    {
        return active && route != null;
    }

    public static Route route()
    {
        return active ? route : null;
    }

    public static double elapsed(float partial)
    {
        return clockBefore + (clock - clockBefore) * partial;
    }

    /** One client tick of the prologue's clock: a tick forward, pulled a little toward the server's time. */
    private static void advanceClock(Minecraft mc)
    {
        if (holding) { clock = clockBefore = 0; clocked = true; return; }
        double target = mc.level.getGameTime() - origin;
        clockBefore = clock;
        if (!clocked || Math.abs(target - clock) > 30) { clock = clockBefore = target; clocked = true; return; }
        if (mc.isPaused()) return;
        clock += 1 + Mth.clamp((target - clock) * .1, -.4, .4);
    }

    /** The walk cycle of the actor this client moves, from the same clock as its position (SachielTacticsR34). */
    private static final SachielTacticsR34.WalkSource WALK = new SachielTacticsR34.WalkSource()
    {
        @Override
        public boolean drives(SachielEntity actor)
        {
            return active && route != null && actor.getId() == actorId && drivenId == actorId;
        }

        @Override
        public float phase(float partial)
        {
            return (float) Mth.positiveModulo(strideDistance(route, elapsed(partial)) / SachielGameplayMotionR32.stride(), 1);
        }

        @Override
        public Vector3f motion(float partial)
        {
            // Full pace is the full walk (the locomotion blends to it at 0.35); slowing for the mine eases into the guard.
            double t = elapsed(partial);
            double full = speed(route, leg(t));
            return new Vector3f(0, 0, full <= 0 ? 0 : (float) (.35 * pace(route, t) / full));
        }
    };

    /**
     * Walk the actor on this client from the clock: the server's teleports arrive a tick apart and bunch up, so its
     * position and the walk cycle came apart and the legs caught (owner 2026-12-02). The height stays the server's
     * (its footing over the real ground, eased in by the entity's own interpolation).
     */
    private static void driveActor(Minecraft mc)
    {
        Entity e = actorId < 0 ? null : mc.level.getEntity(actorId);
        if (!(e instanceof SachielEntity angel) || !angel.isAlive()) { drivenId = -1; return; }
        double t = Math.min(clock, DURATION);
        int legNow = leg(t);
        Vec3 at = SachielPrologueTimelineR66.actor(route, t);
        Vec3 heading = forward(route, t);
        float yaw = (float) Math.toDegrees(Math.atan2(-heading.x, heading.z));
        boolean fresh = drivenId != angel.getId() || drivenLeg != legNow;
        double oldX = fresh ? at.x : drivenX, oldZ = fresh ? at.z : drivenZ;
        float oldYaw = fresh ? yaw : drivenYaw;
        yaw = oldYaw + Mth.wrapDegrees(yaw - oldYaw);
        angel.setPos(at.x, angel.getY(), at.z);
        angel.xo = angel.xOld = oldX;
        angel.zo = angel.zOld = oldZ;
        angel.setYRot(yaw);
        angel.yRotO = oldYaw;
        angel.yBodyRot = angel.yHeadRot = yaw;
        angel.yBodyRotO = angel.yHeadRotO = oldYaw;
        drivenId = angel.getId(); drivenLeg = legNow; drivenX = at.x; drivenZ = at.z; drivenYaw = yaw;
    }

    /** HybridAddonRenderer: the actor is not drawn while the blast's smoke is solid round it. */
    public static boolean hides(Entity entity)
    {
        return running() && entity.getId() == actorId && actorHidden(elapsed(Minecraft.getInstance().getFrameTime()));
    }

    /** HybridAddonRenderer: the actor's light, darkened to a silhouette against its own fire as the smoke opens. */
    public static int actorLight(Entity entity, float partial, int packed)
    {
        if (!running() || entity.getId() != actorId) return packed;
        float dark = silhouette(elapsed(partial));
        if (dark <= 0) return packed;
        int level = Math.round(15 * (1 - dark));
        return LightTexture.pack(Math.min(LightTexture.block(packed), level), Math.min(LightTexture.sky(packed), level));
    }

    /** Where the mine went off (the actor's feet then), once it has. */
    public static Vec3 blast()
    {
        return blast;
    }

    /** The actor's feet: the entity when this client has it, else the timeline on the last known ground. */
    public static Vec3 actorAt(float partial)
    {
        var mc = Minecraft.getInstance();
        Entity e = mc.level == null || actorId < 0 ? null : mc.level.getEntity(actorId);
        if (e != null && e.isAlive()) return e.getPosition(partial);
        if (route == null) return Vec3.ZERO;
        Vec3 point = SachielPrologueTimelineR66.actor(route, elapsed(partial));
        return new Vec3(point.x, ground().y(point.x, point.z, lastActor != null && leg(elapsed(partial)) == 0 ? lastActor.y : point.y), point.z);
    }

    /** The real ground where this client holds the chunk, else the route's own height. */
    public static Ground ground()
    {
        return (x, z, fallback) ->
        {
            var level = Minecraft.getInstance().level;
            var pos = BlockPos.containing(x, 0, z);
            if (level == null || !level.hasChunkAt(pos)) return fallback;
            // A client chunk carries only the MOTION_BLOCKING and WORLD_SURFACE height maps (the others read as the
            // bottom of the world); a chunk still empty reads as the bottom too.
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
            return y <= level.getMinBuildHeight() ? fallback : y;
        };
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level != null && !mc.isPaused()) SachielPrologueFxR66.tick(mc.level);
        if (!active && handBackCheck != Long.MIN_VALUE) checkHandBack(mc);
        if (!active) return;
        if (mc.level == null || mc.level != world) { stop(); return; }
        advanceClock(mc);
        int now = (int) Math.floor(clock);
        // A lost stop packet must not leave the camera parked on the hills.
        if (now > DURATION + 40) { stop(); return; }
        if (camera) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        driveActor(mc);
        Vec3 a = actorAt(1);
        lastActor = a;
        if (camera && Double.isNaN(coverTo)) opening(mc);
        // On the first frame nothing happens yet: no events, sounds or steps before the show begins.
        if (holding) return;
        for (int t = Math.max(processed + 1, now - 40); t <= now; t++) events(mc, t, a);
        processed = Math.max(processed, now);
        if (now % 400 == 210)
        {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue client t={} player={} actor={} entity={} actor chunk={} camera={} camera chunk={} loaded chunks={}", now, mc.player == null ? null : mc.player.position(), a,
                    actorId >= 0 && mc.level.getEntity(actorId) != null, mc.level.hasChunkAt(BlockPos.containing(a)), cam,
                    mc.level.hasChunkAt(BlockPos.containing(cam)), mc.level.getChunkSource().getLoadedChunksCount());
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue walk t={} clock={} server={} walked by client={} steps={} shock heard at={}", now, String.format("%.2f", clock),
                    mc.level.getGameTime() - origin, drivenId == actorId, steps, shockAt);
        }
        int shot = shotIndex(now);
        if (camera && shot != shotCounted && (now + 2 >= DURATION || shotIndex(now + 2) != shot))
        {
            // The last ticks of a shot: everything the stage meant to show is on the client by now, or never will be.
            shotCounted = shot;
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            var at = new ChunkPos(BlockPos.containing(cam));
            int[] h = held(mc, at, 8);
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue shot {} ends at t={}: camera chunk {} has {} of {} chunks within 8, nearest missing {}",
                    shot, now, at, h[0], h[1], h[0] == h[1] ? "none" : "(" + h[2] + ", " + h[3] + ") from it");
        }
        continuous(mc, now, a);
        footsteps(mc, a);
        aftershock(mc, now);
        for (var it = DELAYED.iterator(); it.hasNext(); )
        {
            var d = it.next();
            if (d.tick() > now) continue;
            play(mc, d.at(), d.sound().get(), d.gain(), d.pitch());
            it.remove();
        }
    }

    /**
     * The Angel's tread (owner 2026-12-02: the walk had no sound): a step each time a foot comes down in the walk
     * cycle (the cycle at 0 and at a half), on the same clock as the legs. Heavy near the camera, falling off far more
     * than the battle's sounds so the shots' distances are heard; a footfall close by dips the directed camera.
     */
    private static void footsteps(Minecraft mc, Vec3 a)
    {
        double t = Math.min(clock, DURATION);
        int n = (int) Math.floor(strideDistance(route, t) / (SachielGameplayMotionR32.stride() * .5));
        if (steps >= 0 && n > steps && n - steps < 3 && clock < DURATION)
        {
            Vec3 side = lateral(forward(route, t));
            Vec3 foot = a.add(side.scale(n % 2 == 0 ? 4.5 : -4.5)).add(0, 1, 0);
            double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(foot);
            float heard = (float) (.14 + .84 * Math.exp(-distance / 150));
            playHeard(mc, foot, ModSounds.PROLOGUE_STEP.get(), heard, .9F + .1F * RANDOM.nextFloat());
            if (distance < 140)
            {
                float k = (float) ((1 - distance / 140) * (1 - distance / 140));
                jolt(.9F * k, (n % 2 == 0 ? .3F : -.3F) * k, .01F * k, 5, 1.1F);
            }
        }
        steps = n;
    }

    /**
     * After the shock front has passed the camera: the ground goes on shaking for four seconds, then a low tremor while
     * the cloud climbs.
     */
    private static void aftershock(Minecraft mc, int now)
    {
        if (shockAt < 0 || mc.isPaused()) return;
        int k = now - shockAt;
        if (k > 0 && k < 80 && k % 4 == 0)
        {
            float a = (float) Math.exp(-k / 26.0);
            jolt(1.8F * a, 1.2F * a, .015F * a, 5, 2.4F);
        }
        else if (k >= 80 && k < 320 && k % 9 == 0)
        {
            float a = (float) (.5 * Math.exp(-(k - 80) / 110.0));
            jolt(a, .6F * a, 0, 8, 1.6F);
        }
    }

    // ------------------------------------------------------------------ shaking the directed camera

    /**
     * CameraKickR58 only moves a piloted Unit's view; the directed camera shakes here, on its own pose. Each shake is a
     * wobble dying away (degrees of pitch and of yaw, a share of field of view, a decay in ticks, a rate in radians a
     * tick); together they bend over toward a most, so a run of them never spins the picture.
     */
    private static final int SHAKES = 6;
    private static final double[] shakeStart = new double[SHAKES];
    private static final float[] shakePitch = new float[SHAKES], shakeYaw = new float[SHAKES], shakeFov = new float[SHAKES],
            shakeDecay = new float[SHAKES], shakeRate = new float[SHAKES];
    private static final float MOST_PITCH = 5, MOST_YAW = 3.5F, MOST_FOV = .16F;
    static { java.util.Arrays.fill(shakeStart, -1e9); java.util.Arrays.fill(shakeDecay, 1); }

    /** A jolt to whoever watches: the directed camera's own shake, else a piloted Unit's view kick. */
    private static void jolt(float pitch, float yaw, float fov, float decay, float rate)
    {
        if (!directed()) { CameraKickR58.kick(pitch, yaw, fov, decay); return; }
        float scale = com.projectseele.config.SeeleConfig.FX_INTENSITY.get().floatValue();
        if (scale <= 0) return;
        int slot = 0;
        float weakest = Float.MAX_VALUE;
        for (int i = 0; i < SHAKES; i++)
        {
            float left = (Math.abs(shakePitch[i]) + Math.abs(shakeYaw[i]) + shakeFov[i] * 20) * shakeLeft(i, clock);
            if (left < weakest) { weakest = left; slot = i; }
        }
        shakeStart[slot] = clock; shakePitch[slot] = pitch * scale; shakeYaw[slot] = yaw * scale; shakeFov[slot] = fov * scale;
        shakeDecay[slot] = Math.max(1, decay); shakeRate[slot] = rate;
    }

    private static float shakeLeft(int slot, double t)
    {
        double age = t - shakeStart[slot];
        return age < 0 || age > shakeDecay[slot] * 8 ? 0 : (float) Math.exp(-age / shakeDecay[slot]);
    }

    private static float bend(float sum, float most)
    {
        float plain = most * .7F, size = Math.abs(sum);
        return size <= plain ? sum : Math.copySign(plain + (most - plain) * (float) Math.tanh((size - plain) / (most - plain)), sum);
    }

    /** The directed pose shaken: the look turned by the running shakes, the view widened by their punch. */
    private static FirstBattleClip.CameraPose shaken(Vec3 position, Vec3 target, float fov, double t)
    {
        float pitch = 0, yaw = 0, widen = 0;
        for (int i = 0; i < SHAKES; i++)
        {
            float left = shakeLeft(i, t);
            if (left <= 0) continue;
            double age = t - shakeStart[i];
            pitch += shakePitch[i] * left * (float) Math.cos(age * shakeRate[i]);
            yaw += shakeYaw[i] * left * (float) Math.sin(age * shakeRate[i] * 1.31 + i * 1.7);
            widen += shakeFov[i] * left;
        }
        if (pitch == 0 && yaw == 0 && widen == 0) return new FirstBattleClip.CameraPose(position, target, fov);
        Vec3 look = target.subtract(position);
        double length = look.length();
        if (length < 1e-3) return new FirstBattleClip.CameraPose(position, target, fov);
        double lookYaw = Math.atan2(look.z, look.x) + Math.toRadians(bend(yaw, MOST_YAW));
        double lookPitch = Math.asin(Mth.clamp(look.y / length, -1, 1)) - Math.toRadians(bend(pitch, MOST_PITCH));
        lookPitch = Mth.clamp(lookPitch, -1.5, 1.5);
        Vec3 turned = new Vec3(Math.cos(lookPitch) * Math.cos(lookYaw), Math.sin(lookPitch), Math.cos(lookPitch) * Math.sin(lookYaw)).scale(length);
        return new FirstBattleClip.CameraPose(position, position.add(turned), fov * (1 + bend(widen, MOST_FOV)));
    }

    /** Per-tick spawns: smoke trails, burning wrecks and sites, the regeneration, the falling mine's trail. */
    private static void continuous(Minecraft mc, int t, Vec3 a)
    {
        var g = ground();
        for (var shot : shots(route))
        {
            if (shot.launch() > t) break;
            if (shot.tracer() || t >= shot.launch() + shot.flight()) continue;
            double k = (t - shot.launch()) / (double) shot.flight();
            Vec3 p = shotPoint(shotOrigin(route, shot, g), shotTarget(route, shot, g), k, shot);
            SachielPrologueFxR66.trail(p, shot.source() == Source.SITE ? 1.7F : 1.3F, false);
        }
        if (t < CUT)
        {
            var fw = fighterWreck(route);
            int fFall = wreckFall(fw, g);
            double since = t - fw.hitTick();
            if (since >= 0 && since < fFall) SachielPrologueFxR66.trail(wreckAt(fw, since), 3.2F, true);
            else if (since >= fFall && t % 2 == 0 && t < N2_BLAST) SachielPrologueFxR66.trail(wreckLanding(fw, g).add(0, 2, 0), 5, true);
            var gw = gunshipWreck(route);
            int gFall = wreckFall(gw, g);
            double gs = t - gw.hitTick();
            if (gs >= 0 && gs < gFall) SachielPrologueFxR66.trail(wreckAt(gw, gs), 4, true);
            else if (gs >= gFall && t % 2 == 0 && t < N2_BLAST) SachielPrologueFxR66.trail(wreckLanding(gw, g).add(0, 3, 0), 6, true);
            for (int i = 0; i < SITES.size(); i++)
                if (siteShown(i, t) && !siteStanding(i, t) && t % 3 == i % 3)
                    SachielPrologueFxR66.trail(sitePosition(route, i, g).add(0, 3, 0), i == SITE_DOWNED && t < N2_BLAST ? 4.5F : 3.5F, true);
        }
        Vec3 mine = n2Mine(route, t);
        if (mine != null) SachielPrologueFxR66.trail(mine.add(0, 4, 0), 2.2F, false);
        if (t >= REGEN_FROM && t < REGEN_UNTIL && t % 2 == 0) SachielPrologueFxR66.regen(a);
    }

    private static void events(Minecraft mc, int t, Vec3 a)
    {
        var g = ground();
        for (var shot : shots(route))
        {
            if (shot.launch() > t) break;
            Vec3 from = null;
            if (shot.launch() == t)
            {
                from = shotOrigin(route, shot, g);
                Vec3 dir = shotTarget(route, shot, g).subtract(from).normalize();
                if (shot.tracer())
                {
                    if (shot.slot() == 0) play(mc, from, ModSounds.PROLOGUE_GUN_BURST.get(), .75F, .95F + .1F * RANDOM.nextFloat());
                }
                else
                {
                    SachielPrologueFxR66.muzzle(from, dir, shot.source() == Source.SITE ? 1.6F : 1);
                    if (shot.slot() % 2 == 0)
                        play(mc, from, ModSounds.PROLOGUE_MISSILE_LAUNCH.get(), shot.source() == Source.SITE ? .7F : .5F, .9F + .2F * RANDOM.nextFloat());
                }
            }
            if (shot.launch() + shot.flight() == t)
            {
                if (from == null) from = shotOrigin(route, shot, g);
                Vec3 to = shotTarget(route, shot, g);
                Vec3 normal = to.subtract(a.add(0, FIELD_HEIGHT, 0)).normalize();
                if (shot.tracer())
                {
                    if (shot.slot() % 3 == 0)
                        ClientFxManager.addAtFieldRipple(new ClientboundAtFieldRipplePacket(to.x, to.y, to.z, (float) normal.x, (float) normal.y, (float) normal.z, 6));
                    SachielPrologueFxR66.impact(to, normal, .45F);
                }
                else
                {
                    // R66: the UN's missiles are ordinary shots: the barrier shows (AtFieldCueRulesR66), the burst is heard.
                    ClientFxManager.addAtFieldRipple(new ClientboundAtFieldRipplePacket(to.x, to.y, to.z, (float) normal.x, (float) normal.y, (float) normal.z, 18));
                    SachielPrologueFxR66.impact(to, normal, shot.source() == Source.SITE ? 2.6F : 2.0F);
                    play(mc, to, impactSound(), .8F, .9F + .2F * RANDOM.nextFloat());
                }
            }
        }
        for (var lance : LANCES)
        {
            if (lance.tick() == t)
            {
                Vec3 face = face(a, forward(route, t));
                play(mc, face, ModSounds.PROLOGUE_LIGHT_LANCE.get(), 1, 1);
            }
            if (lance.tick() + LANCE_TRAVEL == t)
            {
                Vec3 target = lanceTarget(route, lance, g);
                boolean craft = lance.target() != Target.SITE;
                SachielPrologueFxR66.explosion(target, craft ? 4.5F : 3.8F, craft ? (lance.target() == Target.FIGHTER ? fighterWreck(route).velocity().scale(.5) : Vec3.ZERO) : Vec3.ZERO);
                ClientFxManager.addDirectedBattleCross(new ClientboundCrossExplosionPacket(target.x, target.y, target.z, .32F));
                later(mc, t, target, ModSounds.PROLOGUE_CRAFT_EXPLOSION::get, 1, .95F + .1F * RANDOM.nextFloat());
                if (mc.gameRenderer.getMainCamera().getPosition().distanceTo(target) < 90) jolt(-1.4F, .9F, .06F, 9F, 1.4F);
            }
        }
        if (t < CUT)
        {
            for (var w : new Wreck[] {fighterWreck(route), gunshipWreck(route)})
                if (t == w.hitTick() + wreckFall(w, g))
                {
                    Vec3 at = wreckLanding(w, g);
                    SachielPrologueFxR66.groundBlast(at, w.spin() ? 5.5F : 4.5F);
                    later(mc, t, at, ModSounds.PROLOGUE_CRASH::get, 1, .9F + .15F * RANDOM.nextFloat());
                }
        }
        if (t == FIGHTER_FROM + 30)
        {
            // The strike's roar follows the formation past the camera.
            mc.getSoundManager().play(new Following(ModSounds.PROLOGUE_JET_PASS.get(), () ->
            {
                double now = elapsed(mc.getFrameTime());
                Vec3 lead = fighter(route, 0, now);
                return lead != null ? lead : fighter(route, 1, now);
            }));
        }
        if (t == N2_BLAST)
        {
            blast = a;
            SachielPrologueFxR66.groundBlast(a.add(0, 2, 0), 15);
            // The flash itself is silent; the camera only twitches with the light.
            jolt(-.8F, .4F, .1F, 6, 2F);
        }
        if (blast != null && t > N2_BLAST && shockAt < 0)
        {
            // Light first; the roar, the rumble and the shaking when the shock front the camera can see reaches it.
            double since = t - N2_BLAST;
            double distance = Math.sqrt(mc.gameRenderer.getMainCamera().getPosition().subtract(blast).horizontalDistanceSqr());
            if (SachielPrologueFxR66.shockRadius(since) >= distance || since > 200)
            {
                shockAt = t;
                if (since <= 200)
                {
                    float near = (float) Mth.clamp(1.15 - distance / 1400, .6, 1);
                    playAround(mc, ModSounds.PROLOGUE_N2_BLAST.get(), near, 1);
                    playAround(mc, ModSounds.PROLOGUE_N2_RUMBLE.get(), near * .95F, 1);
                    jolt(-4.5F, 3F, .16F, 18F, 2.2F);
                    jolt(2.5F, -2F, .05F, 10F, 3.1F);
                }
            }
        }
    }

    private static SoundEvent impactSound()
    {
        return switch (RANDOM.nextInt(3)) { case 0 -> ModSounds.PROLOGUE_IMPACT_1.get(); case 1 -> ModSounds.PROLOGUE_IMPACT_2.get(); default -> ModSounds.PROLOGUE_IMPACT_3.get(); };
    }

    /** Plays when the sound would reach the camera: big blasts far off are heard after they are seen. */
    private static void later(Minecraft mc, int t, Vec3 at, Supplier<SoundEvent> sound, float gain, float pitch)
    {
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        int delay = (int) Math.min(20, distance / 24);
        if (delay <= 0) play(mc, at, sound.get(), gain, pitch);
        else DELAYED.add(new Delayed(t + delay, at, sound, gain, pitch));
    }

    /**
     * Positional, loud near and quieter far but never lost: a sound's reach is its volume times the attenuation
     * distance in sounds.json (64 for the prologue's), so the volume is stretched until the camera hears the source at
     * {@code gain} times a distance curve.
     */
    private static void play(Minecraft mc, Vec3 at, SoundEvent sound, float gain, float pitch)
    {
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        playHeard(mc, at, sound, (float) (gain * (.38 + .62 * Math.exp(-distance / 200))), pitch);
    }

    /** Positional, heard at the camera at {@code heard} (0..0.95) of full volume whatever the distance. */
    private static void playHeard(Minecraft mc, Vec3 at, SoundEvent sound, float heard, float pitch)
    {
        if (mc.level == null) return;
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        double reach = Math.max(64, distance / (1 - Mth.clamp(heard, 0, .95)));
        mc.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.HOSTILE, (float) (reach / 64), pitch, false);
    }

    /** All round the listener at full {@code volume}: the blast's roar, which fills the whole valley when it comes. */
    private static void playAround(Minecraft mc, SoundEvent sound, float volume, float pitch)
    {
        mc.getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.HOSTILE, volume, pitch, RandomSource.create(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    /** A sound that follows a moving source (the fighters' roar). */
    private static final class Following extends AbstractTickableSoundInstance
    {
        private final Supplier<Vec3> source;

        Following(SoundEvent sound, Supplier<Vec3> source)
        {
            super(sound, SoundSource.HOSTILE, RandomSource.create());
            this.source = source;
            this.attenuation = SoundInstance.Attenuation.LINEAR;
            this.volume = 6;
            Vec3 at = source.get();
            if (at != null) { x = at.x; y = at.y; z = at.z; }
        }

        @Override
        public void tick()
        {
            Vec3 at = active ? source.get() : null;
            if (at == null) { stop(); return; }
            x = at.x; y = at.y; z = at.z;
        }
    }

    /** CameraMixin asks this when no other directed scene owns the camera. */
    public static FirstBattleClip.CameraPose camera(Camera ignored, float partial)
    {
        if (!directed() || route == null) return null;
        double t = elapsed(partial);
        Vec3 a = actorAt(partial);
        var shot = SachielPrologueTimelineR66.camera(route, t, a, blast == null ? a : blast, ground());
        // The Angel must stay in view; what the shot looks at may lie past it among the towers.
        return shaken(clear(a.add(0, 34, 0), lift(shot.position(), shotIndex(t))), shot.target(), shot.fov(), t);
    }

    private static int liftShot = -1;
    private static double liftNow;

    /**
     * Never under the ground: at least four blocks over the highest point within three blocks of the camera. Within a
     * shot the lift eases toward that, so a tree or roof sliding under a moving camera does not jolt the picture.
     */
    private static Vec3 lift(Vec3 at, int shot)
    {
        var g = ground();
        double top = at.y - 100;
        for (int dx = -3; dx <= 3; dx += 3)
            for (int dz = -3; dz <= 3; dz += 3) top = Math.max(top, g.y(at.x + dx, at.z + dz, at.y - 100));
        double need = Math.max(0, top + 4 - at.y);
        if (shot != liftShot) { liftShot = shot; liftNow = need; }
        else liftNow += (need - liftNow) * (need > liftNow ? .25 : .04);
        return at.add(0, Math.max(liftNow, Math.max(0, g.y(at.x, at.z, at.y - 100) + 2 - at.y)), 0);
    }

    /** Keep hills and buildings out from between the camera and the Angel: lift it, else bring it in. */
    private static Vec3 clear(Vec3 target, Vec3 desired)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return desired;
        var hit = mc.level.clip(new ClipContext(target, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return desired;
        for (int lift = 15; lift <= 75; lift += 15)
        {
            Vec3 raised = desired.add(0, lift, 0);
            if (mc.level.clip(new ClipContext(target, raised, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS)
                return raised;
        }
        // Never pulled in against the obstacle (that put the camera in a tree looking up): a partly hidden Angel is better.
        return desired;
    }

    public static final IGuiOverlay OVERLAY = (gui, g, partial, width, height) ->
    {
        if (!directed() || route == null) return;
        double t = elapsed(partial);
        float flash = n2Flash(t);
        if (flash > 0) g.fill(0, 0, width, height, (Math.round(flash * 255) << 24) | 0xFFF8EC);
        float noise = signalLoss(t), cover = cover(t);
        if (noise > 0 || cover > 0) staticScreen(gui, g, width, height, Math.max(noise, cover), t,
                cover > noise ? "hud.projectseele.prologue.acquire" : "hud.projectseele.prologue.signal");
        float k = letterbox(t);
        int bars = Math.round(height * .1F * k), alpha = Math.round(k * 235);
        g.fill(0, 0, width, bars, alpha << 24);
        g.fill(0, height - bars, width, height, alpha << 24);
        if (bars <= 14) return;
        var font = gui.getFont();
        String skip = I18n.get("hud.projectseele.prologue.skip");
        g.drawString(font, I18n.get("hud.projectseele.prologue.title"), 14, Math.max(4, bars - 15), 0xFFFF8250, false);
        // Promo capture films the prologue without the key hint.
        if (!com.projectseele.cinema.CinemaClock.ACTIVE)
            g.drawString(font, skip, width - 14 - font.width(skip), Math.max(4, bars - 15), 0xFFB5BABE, false);
        var line = lineAt((int) t);
        if (line == null || t - line.tick() > 170) return;
        String text = I18n.get("hud.projectseele.prologue.subtitle", I18n.get(line.speaker()), I18n.get(line.key()));
        var rows = font.split(net.minecraft.network.chat.Component.literal(text), width - 60);
        int y = height - bars + Math.max(4, (bars - rows.size() * 10) / 2);
        for (var row : rows) { g.drawString(font, row, (width - font.width(row)) / 2, y, 0xFFFFFFFF, false); y += 10; }
    };

    /** The picture breaking up over the cut, or not yet come at the opening: grey snow, rolling bars and the feed's caption. */
    private static void staticScreen(net.minecraftforge.client.gui.overlay.ForgeGui gui, net.minecraft.client.gui.GuiGraphics g, int width, int height, float k, double t, String caption)
    {
        int a = Math.round(k * 255);
        g.fill(0, 0, width, height, (Math.min(255, a) << 24) | 0x101214);
        var rng = new Random((long) Math.floor(t * 3));
        int cell = Math.max(3, width / 160);
        for (int i = 0, n = Math.min(4000, width * height / (cell * cell * 6)); i < n; i++)
        {
            int x = rng.nextInt(width), y = rng.nextInt(height), v = 60 + rng.nextInt(170);
            g.fill(x, y, x + cell, y + cell, (Math.round(k * 230) << 24) | v << 16 | v << 8 | v);
        }
        int band = (int) ((t * 37) % height);
        g.fill(0, band, width, band + height / 9, (Math.round(k * 90) << 24) | 0xD0D4D8);
        if (k > .6F)
        {
            String text = I18n.get(caption);
            var font = gui.getFont();
            g.drawString(font, text, (width - font.width(text)) / 2, height / 2 - 4, 0xFFE8ECEE, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void directedHud(RenderGuiOverlayEvent.Pre event)
    {
        // The letterbox carries the lines; the usual readouts return when the prologue ends.
        if (!directed() || Minecraft.getInstance().screen != null) return;
        String id = event.getOverlay().id().toString();
        if (!java.util.Set.of("projectseele:sachiel_prologue_r66", "projectseele:nuclear_flash", "minecraft:subtitles").contains(id)) event.setCanceled(true);
    }

    /** The player stays put while the camera is away (a seated commander must not stand up blind). */
    @SubscribeEvent
    public static void hold(MovementInputUpdateEvent event)
    {
        if (!directed()) return;
        var in = event.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event)
    {
        if (event.getKey() == GLFW.GLFW_KEY_ENTER && event.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().screen == null && directed())
            SeeleNetwork.CHANNEL.sendToServer(new ServerboundSachielPrologueSkipR66());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event)
    {
        stop();
        SachielPrologueFxR66.clear();
    }
}
