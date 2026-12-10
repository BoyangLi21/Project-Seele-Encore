package com.projectseele.client.cinema;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.projectseele.ProjectSeele;
import com.projectseele.cinema.CinemaClock;
import com.projectseele.cinema.CinemaServerSync;
import com.projectseele.client.EvaCommandFeedClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.lwjgl.glfw.GLFW;

/**
 * Runs the shot list of a lockstep capture (-Dprojectseele.cinema), one shot after another, then quits the game.
 *
 * Per shot: the player (a spectator, invisible) is sent to the shot's dimension and start, the set-up commands run,
 * the shot settles in real time (a path is flown once ahead so what it passes loads), the terrain compiler and Distant
 * Horizons are waited for, then the clock is locked and the shot is drawn frame by frame. Before frame n is drawn the
 * clock is moved to n/fps after the start and every server tick due by then has run and its packets have been
 * handled, so motion in the film never depends on how long a frame took to draw.
 */
public final class CinemaDirector
{
    private enum Phase { BOOT, PREPARE, SETTLE, IDLE_WAIT, RECORD, DONE }

    private static final long SECOND = 1_000_000_000L;
    private static final long WAIT_LIMIT = 120 * SECOND, PREPARE_LIMIT = 120 * SECOND, IDLE_STABLE = 3 * SECOND / 2;

    private static CinemaShotList list;
    private static Phase phase = Phase.BOOT;
    private static long phaseStart = System.nanoTime();
    private static int shotIndex = -1;
    private static CinemaShotList.Shot shot;
    private static volatile CinemaPose pose;
    private static volatile int lastFence = -1;
    private static volatile long fencesSeen;
    private static boolean optionsApplied, windowSized, stopped;
    private static long bootReady = -1;
    private static CompletableFuture<Void> serverStep;
    private static long fencesAtStep = -1;
    private static long terrainIdleSince = -1, dhIdleSince = -1, lastDhSample, lastSettleFrame;
    private static String dhBusyThread;
    private static final java.util.Map<Long, Long> DH_CPU = new java.util.HashMap<>();
    private static long dhCpuSampled;
    private static double dhCores;
    private static boolean idleTimedOut;
    /**
     * A pilot shot: the placing and boarding steps on the server and their outcome. pilotPlaced is the placed unit's
     * entity id (-1 before), pilotThereSince when the client first had it where the server has it.
     */
    private static CompletableFuture<Void> pilotStep;
    private static volatile boolean pilotBoarded;
    private static volatile String pilotFailure;
    private static volatile int pilotPlaced = -1;
    private static long pilotThereSince = -1;
    /** Server thread: doDaylightCycle as the shot's set-up left it, held off through the settle of a shot with a time. */
    private static Boolean daylightAfterSetup;

    /**
     * frame counts from -preroll: the pre-roll is drawn on the locked clock but not filmed. Before it, leadFrames frames
     * fast-forward the shot's lead (leadIndex counts them), the camera held at its start.
     */
    private static int frames, frame, preroll, leadFrames, leadIndex, ticksThisFrame, lateFrames;
    private static long vLock, v0, waitNanos, maxWaitNanos, frameRealStart, lastFrameRealStart, recordRealStart;
    private static CinemaRecorder recorder;
    private static CinemaSoundLog sounds;
    private static StringBuilder csv;
    private static final List<CompletableFuture<Void>> WRITING = new ArrayList<>();
    private static final List<String> FAILED = new ArrayList<>();

    private CinemaDirector() {}

    public static void install()
    {
        CinemaClock.install();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, CinemaDirector::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, CinemaDirector::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, CinemaDirector::onFov);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, CinemaDirector::onAngles);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, CinemaDirector::onSound);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, CinemaDirector::onOverlay);
        try
        {
            list = CinemaShotList.load(Path.of(CinemaClock.SHOT_LIST));
            ProjectSeele.LOGGER.info("CINEMA shot list {}: {} shot(s) at {}x{} {} fps into {}", CinemaClock.SHOT_LIST,
                    list.shots.size(), list.width, list.height, list.fps, list.out);
        }
        catch (Exception problem)
        {
            ProjectSeele.LOGGER.error("CINEMA shot list {} could not be read; the game quits once a world is open", CinemaClock.SHOT_LIST, problem);
        }
    }

    /** The shot's camera this frame, or null to leave the camera alone. */
    public static CinemaPose cameraPose()
    {
        return pose;
    }

    /** A shot camera draws this frame, not the player's eyes (the cockpit and game views hand it back to the game). */
    public static boolean shotCameraActive()
    {
        return CinemaClock.ACTIVE && pose != null;
    }

    /** Main thread, from the fence ping: every packet of that server tick has been handled. */
    public static void fence(int id)
    {
        lastFence = id;
        fencesSeen++;
    }

    /** Main thread, head of every frame (before the frame timer is read). */
    public static void beforeFrame()
    {
        Minecraft mc = Minecraft.getInstance();
        try
        {
            switch (phase)
            {
                case BOOT -> boot(mc);
                case PREPARE -> prepare(mc);
                case SETTLE -> settle(mc);
                case IDLE_WAIT -> idleWait(mc);
                case RECORD -> stepClock(mc);
                case DONE -> done(mc);
            }
        }
        catch (Throwable problem)
        {
            ProjectSeele.LOGGER.error("CINEMA failed in {}", phase, problem);
            failShot(mc, problem.toString());
        }
    }

    private static void enter(Phase next)
    {
        phase = next;
        phaseStart = System.nanoTime();
    }

    private static double seconds(long since)
    {
        return (System.nanoTime() - since) / (double) SECOND;
    }

    private static void boot(Minecraft mc)
    {
        if (list == null)
        {
            if (mc.level != null) enter(Phase.DONE);
            return;
        }
        if (mc.level == null || mc.player == null || CinemaServerSync.server() == null || mc.getOverlay() != null
                || mc.screen instanceof ReceivingLevelScreen) return;
        if (!optionsApplied) applyOptions(mc);
        if (bootReady < 0)
        {
            bootReady = System.nanoTime();
            // A spectator loads chunks only with this rule; the copy of the world may have it off.
            CinemaServerSync.command(CinemaServerSync.ASAP, "gamerule spectatorsGenerateChunks true");
            ProjectSeele.LOGGER.info("CINEMA world open, settling {} s before the first shot", list.bootSettle);
        }
        if (!windowSized && seconds(bootReady) > 1) sizeWindow(mc);
        if (seconds(bootReady) >= list.bootSettle) nextShot(mc);
    }

    private static void applyOptions(Minecraft mc)
    {
        optionsApplied = true;
        Options o = mc.options;
        o.hideGui = true;
        o.pauseOnLostFocus = false;
        o.renderDebug = false;
        o.bobView().set(false);
        o.framerateLimit().set(260);
        o.enableVsync().set(false);
        o.setCameraType(CameraType.FIRST_PERSON);
        if (list.renderDistance > 0 && o.renderDistance().get() != list.renderDistance) o.renderDistance().set(list.renderDistance);
    }

    /** The capture is the window's frame buffer: make it the film's size when the launcher could not. */
    private static void sizeWindow(Minecraft mc)
    {
        windowSized = true;
        RenderTarget target = mc.getMainRenderTarget();
        ProjectSeele.LOGGER.info("CINEMA frame buffer {}x{}, film {}x{}", target.width, target.height, list.width, list.height);
        if (target.width != list.width || target.height != list.height)
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), list.width, list.height);
    }

    private static void nextShot(Minecraft mc)
    {
        pose = null;
        shotIndex++;
        if (shotIndex >= list.shots.size())
        {
            enter(Phase.DONE);
            return;
        }
        shot = list.shots.get(shotIndex);
        shot.camera.reset();
        if (shot.inputs != null) shot.inputs.reset();
        pilotStep = null;
        pilotBoarded = false;
        pilotFailure = null;
        pilotPlaced = -1;
        CinemaPilot.refusal = null;
        pilotThereSince = -1;
        if (shot.hud) mc.gui.getChat().clearMessages(false);
        CinemaShotList.Shot s = shot;
        serverStep = CinemaServerSync.submit(CinemaServerSync.ASAP, server -> prepareOnServer(server, s));
        terrainIdleSince = dhIdleSince = -1;
        dhBusyThread = null;
        idleTimedOut = false;
        fencesAtStep = -1;
        enter(Phase.PREPARE);
        RenderTarget target = mc.getMainRenderTarget();
        ProjectSeele.LOGGER.info("CINEMA shot {} ({}/{}): {} s = {} frames, {}, frame buffer {}x{}", s.id, shotIndex + 1,
                list.shots.size(), s.seconds, s.frames(list.fps), s.dimension, target.width, target.height);
    }

    private static void prepareOnServer(MinecraftServer server, CinemaShotList.Shot s)
    {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) throw new IllegalStateException("no player to stand in for the camera");
        ServerPlayer player = players.get(0);
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(s.dimension));
        ServerLevel level = server.getLevel(key);
        if (level == null) throw new IllegalArgumentException("no dimension " + s.dimension);
        // The last shot's pilot leaves its unit (which goes home) before the camera player becomes a spectator again.
        CinemaPilot.release(server);
        player.setGameMode(GameType.SPECTATOR);
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
        Vec3 a = s.anchor;
        player.teleportTo(level, a.x, a.y - player.getEyeHeight(), a.z, player.getYRot(), player.getXRot());
        if (s.time != null) CinemaServerSync.run(server, "time set " + s.time);
        if (s.weather != null) CinemaServerSync.run(server, "weather " + s.weather);
        for (String command : s.setup) CinemaServerSync.run(server, command);
        daylightAfterSetup = null;
        if (s.time != null)
        {
            // Without this the settle's real time moves the sun, and the step back to the shot's time at its first
            // frame jumps the sky (the shader's exposure then takes a second to recover).
            GameRules.BooleanValue rule = server.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
            daylightAfterSetup = rule.get();
            rule.set(false, server);
        }
    }

    /** Server thread: the pilot shot's unit put in place (tried once a tick until it has loaded), then the boarding. */
    private static void boardOnServer(MinecraftServer server, CinemaShotList.Shot s, boolean board)
    {
        try
        {
            List<ServerPlayer> players = server.getPlayerList().getPlayers();
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(s.dimension)));
            if (players.isEmpty() || level == null) return;
            if (!board) pilotPlaced = s.pilot.place(server, level, players.get(0));
            else if (s.pilot.board(server, level, players.get(0))) pilotBoarded = true;
        }
        catch (RuntimeException problem)
        {
            ProjectSeele.LOGGER.error("CINEMA shot {}: boarding failed", s.id, problem);
            pilotFailure = String.valueOf(problem.getMessage());
        }
    }

    private static void prepare(Minecraft mc)
    {
        if (!serverStep.isDone())
        {
            if (System.nanoTime() - phaseStart > PREPARE_LIMIT) failShot(mc, "the server did not run the set-up");
            return;
        }
        if (serverStep.isCompletedExceptionally())
        {
            failShot(mc, "set-up failed (see the log above)");
            return;
        }
        boolean arrived = mc.level != null && mc.player != null && !(mc.screen instanceof ReceivingLevelScreen)
                && mc.level.dimension().location().toString().equals(shot.dimension);
        if (!arrived)
        {
            if (System.nanoTime() - phaseStart > PREPARE_LIMIT) failShot(mc, "the client never arrived in " + shot.dimension);
            return;
        }
        if (shot.pilot != null && !(pilotBoarded && mc.player.isPassenger()))
        {
            if (pilotFailure != null) failShot(mc, "boarding failed: " + pilotFailure);
            else if (System.nanoTime() - phaseStart > PREPARE_LIMIT && !pilotBoarded && CinemaPilot.refusal != null)
                failShot(mc, "boarding never allowed: " + CinemaPilot.refusal);
            else if (System.nanoTime() - phaseStart > PREPARE_LIMIT)
                failShot(mc, shot.pilot.unitName() + (pilotPlaced < 0 ? " never loaded" : pilotBoarded ? " boarded, but not on the client"
                        : " never stood on the client where the server put it (" + pilotPositions(mc, mc.level.getEntity(pilotPlaced)) + ")"));
            else if (!pilotBoarded && (pilotStep == null || pilotStep.isDone()))
            {
                CinemaShotList.Shot s = shot;
                if (pilotPlaced < 0) pilotStep = CinemaServerSync.submit(CinemaServerSync.ASAP, server -> boardOnServer(server, s, false));
                else
                {
                    // Boarded, the unit moves where the pilot's client has it: the client must have it where the server
                    // put it first, steady for half a second (the teleport's few ticks of interpolation are over).
                    Entity unit = mc.level.getEntity(pilotPlaced);
                    Entity served = servedTwin(mc, unit);
                    boolean there = unit != null && served != null && unit.position().distanceToSqr(served.position()) < 0.25
                            && mc.level.hasChunkAt(unit.blockPosition());
                    long now = System.nanoTime();
                    pilotThereSince = !there ? -1 : pilotThereSince < 0 ? now : pilotThereSince;
                    if (there && now - pilotThereSince > SECOND / 2)
                        pilotStep = CinemaServerSync.submit(CinemaServerSync.ASAP, server -> boardOnServer(server, s, true));
                }
            }
            return;
        }
        if (shot.pilot != null)
            ProjectSeele.LOGGER.info("CINEMA shot {}: aboard, the unit at {}", shot.id, pilotPositions(mc, mc.player.getRootVehicle()));
        enter(Phase.SETTLE);
        lastSettleFrame = System.nanoTime();
    }

    /** The integrated server's entity for a client one (read across threads: for a check and the log only). */
    private static Entity servedTwin(Minecraft mc, Entity entity)
    {
        MinecraftServer server = CinemaServerSync.server();
        ServerLevel level = entity == null || server == null ? null : server.getLevel(mc.level.dimension());
        return level == null ? null : level.getEntity(entity.getId());
    }

    private static String pilotPositions(Minecraft mc, Entity unit)
    {
        Entity served = servedTwin(mc, unit);
        return String.format(Locale.ROOT, "client %s, server %s", unit == null ? "none" : unit.position(),
                served == null ? "none" : served.position());
    }

    private static void settle(Minecraft mc)
    {
        if (seconds(phaseStart) >= shot.settle) enter(Phase.IDLE_WAIT);
    }

    /** Waits until the terrain compiler and Distant Horizons have stood idle a moment, then syncs the server once more. */
    private static void idleWait(Minecraft mc) throws Exception
    {
        long now = System.nanoTime();
        if (fencesAtStep < 0)
        {
            boolean terrain = mc.levelRenderer.hasRenderedAllChunks();
            terrainIdleSince = terrain ? (terrainIdleSince < 0 ? now : terrainIdleSince) : -1;
            if (now - lastDhSample > SECOND / 4)
            {
                lastDhSample = now;
                String busy = dhBusy();
                if (busy != null) dhBusyThread = busy;
                dhIdleSince = busy == null ? (dhIdleSince < 0 ? now : dhIdleSince) : -1;
            }
            boolean idle = terrainIdleSince >= 0 && now - terrainIdleSince >= IDLE_STABLE && dhIdleSince >= 0 && now - dhIdleSince >= IDLE_STABLE;
            boolean timeout = shot.settle + seconds(phaseStart) >= shot.settleMax;
            if (!idle && !timeout) return;
            idleTimedOut = !idle;
            if (idleTimedOut)
                ProjectSeele.LOGGER.warn("CINEMA shot {}: not idle after {} s (terrain done {}, Distant Horizons {}); recording anyway",
                        shot.id, Math.round(shot.settle + seconds(phaseStart)), terrainIdleSince >= 0, dhBusyThread);
            else ProjectSeele.LOGGER.info("CINEMA shot {}: idle after {} s (Distant Horizons {} cores)", shot.id,
                    String.format(Locale.ROOT, "%.1f", shot.settle + seconds(phaseStart)), String.format(Locale.ROOT, "%.2f", dhCores));
            // The shot's time of day is for its first frame, not the settle's start.
            CinemaShotList.Shot s = shot;
            serverStep = CinemaServerSync.submit(CinemaServerSync.ASAP, server ->
            {
                if (s.time != null) CinemaServerSync.run(server, "time set " + s.time);
                if (daylightAfterSetup != null) server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylightAfterSetup, server);
                daylightAfterSetup = null;
            });
            fencesAtStep = Long.MAX_VALUE;
            return;
        }
        if (fencesAtStep == Long.MAX_VALUE)
        {
            if (!serverStep.isDone()) return;
            fencesAtStep = fencesSeen;
            return;
        }
        // Two fences after the step: the tick that ran it has reached the client with everything it sent.
        if (fencesSeen < fencesAtStep + 2) return;
        startRecording(mc);
    }

    /**
     * Distant Horizons is busy while its workers together use more than a quarter of a core: thread states alone say
     * little, its task pickers stay runnable while they generate terrain far beyond anything a shot shows.
     */
    private static String dhBusy()
    {
        ThreadGroup root = Thread.currentThread().getThreadGroup();
        while (root.getParent() != null) root = root.getParent();
        Thread[] threads = new Thread[root.activeCount() + 32];
        int n = root.enumerate(threads, true);
        var bean = java.lang.management.ManagementFactory.getThreadMXBean();
        long now = System.nanoTime(), cpu = 0;
        String busiest = null;
        long most = 0;
        java.util.Map<Long, Long> seen = new java.util.HashMap<>();
        for (int i = 0; i < n; i++)
        {
            Thread t = threads[i];
            if (t == null || !t.getName().startsWith("DH-")) continue;
            long used = bean.getThreadCpuTime(t.getId());
            if (used < 0) continue;
            seen.put(t.getId(), used);
            long delta = used - DH_CPU.getOrDefault(t.getId(), used);
            cpu += delta;
            if (delta > most)
            {
                most = delta;
                busiest = t.getName();
            }
        }
        long window = now - dhCpuSampled;
        boolean first = dhCpuSampled == 0;
        DH_CPU.clear();
        DH_CPU.putAll(seen);
        dhCpuSampled = now;
        if (first || window <= 0) return "(first sample)";
        double cores = cpu / (double) window;
        dhCores = cores;
        return cores > 0.25 ? busiest + String.format(Locale.ROOT, " (%.2f cores)", cores) : null;
    }

    private static void startRecording(Minecraft mc) throws Exception
    {
        frames = shot.frames(list.fps);
        preroll = (int) Math.round(shot.preroll * list.fps);
        frame = -preroll;
        leadFrames = shot.lead > 0 ? (int) Math.ceil(shot.lead / shot.leadStep) : 0;
        leadIndex = 0;
        lateFrames = 0;
        maxWaitNanos = 0;
        RenderTarget target = mc.getMainRenderTarget();
        recorder = new CinemaRecorder(list, shot.id, frames);
        recorder.begin(target);
        sounds = new CinemaSoundLog();
        csv = new StringBuilder("frame,t,virtual_ms,client_ticks,partial,server_tick,wait_ms,frame_real_ms,x,y,z,yaw,pitch,roll,fov,subject_x,subject_y,subject_z\n");
        // v0 is the first filmed frame; the lead (or the pre-roll) starts the moment the clock locked.
        vLock = CinemaClock.lock();
        v0 = vLock + Math.round(shot.lead * SECOND) + Math.round(preroll * (double) SECOND / list.fps);
        for (CinemaShotList.Event e : shot.events)
            CinemaServerSync.command((v0 + Math.round(e.t() * SECOND)) / 1_000_000L, e.command());
        recordRealStart = lastFrameRealStart = System.nanoTime();
        frameRealStart = 0;
        enter(Phase.RECORD);
        ProjectSeele.LOGGER.info("CINEMA shot {} recording {} frames after {} s of lead in {} frames and {} pre-roll, from virtual {} ms ({}x{} buffer)",
                shot.id, frames, shot.lead, leadFrames, preroll, v0 / 1_000_000L, target.width, target.height);
        if (shot.pilot != null && mc.player != null && mc.player.isPassenger())
            ProjectSeele.LOGGER.info("CINEMA shot {}: the pilot's unit at {}", shot.id, pilotPositions(mc, mc.player.getRootVehicle()));
        stepClock(mc);
    }

    private static long frameTime(int n)
    {
        return v0 + Math.round(n * (double) SECOND / list.fps);
    }

    /** The time of the frame being drawn: a step of the lead, or a frame of the pre-roll and the film. */
    private static long currentFrameTime()
    {
        if (leadIndex < leadFrames) return vLock + Math.round(leadIndex * shot.lead / leadFrames * SECOND);
        return frameTime(frame);
    }

    /** Moves the clock to this frame's time and waits until the server has run, and the client handled, all ticks due by then. */
    private static void stepClock(Minecraft mc)
    {
        long at = currentFrameTime();
        CinemaClock.advanceTo(at);
        long millis = at / 1_000_000L;
        long start = System.nanoTime();
        lastFrameRealStart = frameRealStart == 0 ? start : frameRealStart;
        frameRealStart = start;
        ticksThisFrame = 0;
        mc.managedBlock(() -> caughtUp(millis) || System.nanoTime() - start > WAIT_LIMIT);
        waitNanos = System.nanoTime() - start;
        maxWaitNanos = Math.max(maxWaitNanos, waitNanos);
        if (!caughtUp(millis))
        {
            lateFrames++;
            CinemaServerSync.Mark m = CinemaServerSync.published();
            ProjectSeele.LOGGER.warn("CINEMA shot {} frame {}: the server did not catch up in {} s (tick {}, next due {} ms, frame {} ms, fence {})",
                    shot.id, frame, WAIT_LIMIT / SECOND, m.tick(), m.nextTickMillis(), millis, Integer.toHexString(lastFence));
        }
    }

    private static boolean caughtUp(long millis)
    {
        CinemaServerSync.Mark m = CinemaServerSync.published();
        return m.nextTickMillis() > millis && lastFence == CinemaServerSync.fenceId(m.tick());
    }

    private static void onRenderTick(TickEvent.RenderTickEvent event)
    {
        Minecraft mc = Minecraft.getInstance();
        try
        {
            if (event.phase == TickEvent.Phase.START)
            {
                tidyScreen(mc);
                pose = switch (phase)
                {
                    case SETTLE -> settlePose(mc, event.renderTickTime);
                    case IDLE_WAIT -> shot.camera.pose(mc, -shot.preroll, event.renderTickTime, realStep());
                    // A follow camera keeps up with its subject through the lead: each lead frame is leadStep of game time.
                    case RECORD -> leadIndex < leadFrames ? shot.camera.pose(mc, -shot.preroll, event.renderTickTime, shot.lead / leadFrames)
                            : shot.camera.pose(mc, frame / (double) list.fps, event.renderTickTime, frame == -preroll ? 0 : 1.0 / list.fps);
                    default -> null;
                };
                // The cockpit view is the game's own camera (the pilot's eyes); the shot camera only stood in until then.
                if (shot != null && shot.cockpit && mc.player != null && mc.player.isPassenger()) pose = null;
                // The game view hands the picture to the game's own camera once the clock is locked (lead included).
                if (shot != null && shot.game && phase == Phase.RECORD) pose = null;
                if (phase == Phase.RECORD && shot.inputs != null) shot.inputs.look(mc, shotTime());
                if (phase == Phase.RECORD && leadIndex >= leadFrames && frame >= 0) csvRowStart(event.renderTickTime);
            }
            else if (phase == Phase.RECORD && recorder != null) captureFrame(mc);
        }
        catch (Throwable problem)
        {
            ProjectSeele.LOGGER.error("CINEMA failed drawing in {}", phase, problem);
            failShot(mc, problem.toString());
        }
    }

    private static double realStep()
    {
        long now = System.nanoTime();
        double dt = (now - lastSettleFrame) / (double) SECOND;
        lastSettleFrame = now;
        return Math.min(dt, .25);
    }

    /** The first half of the settle flies the shot once (it loads what the camera will pass); the rest holds the start. */
    private static CinemaPose settlePose(Minecraft mc, float partial)
    {
        double dt = realStep();
        double half = shot.settle / 2, e = seconds(phaseStart);
        double t = shot.camera.canPrewalk() && half > 0 && e < half ? shot.seconds * e / half : -shot.preroll;
        return shot.camera.pose(mc, t, partial, dt);
    }

    private static void tidyScreen(Minecraft mc)
    {
        mc.getToasts().clear();
        if (mc.level != null && mc.screen != null && !(mc.screen instanceof ReceivingLevelScreen) && phase != Phase.BOOT
                && !(phase == Phase.RECORD && shot != null && shot.screens))
            mc.setScreen(null);
        if (optionsApplied) mc.options.hideGui = !hudShown();
    }

    private static boolean hudShown()
    {
        return shot != null && shot.hud && (phase == Phase.SETTLE || phase == Phase.IDLE_WAIT || phase == Phase.RECORD);
    }

    /** With the HUD in a shot: no chat, titles, boss bars, subtitles or debug text over it (the pilot's chat panel only if asked). */
    private static void onOverlay(RenderGuiOverlayEvent.Pre event)
    {
        if (!hudShown()) return;
        ResourceLocation id = event.getOverlay().id();
        if (shot.overlays != null)
        {
            if (!shot.overlays.contains(id.toString())) event.setCanceled(true);
            return;
        }
        if (id.equals(VanillaGuiOverlay.CHAT_PANEL.id()) || id.equals(VanillaGuiOverlay.TITLE_TEXT.id())
                || id.equals(VanillaGuiOverlay.RECORD_OVERLAY.id()) || id.equals(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id())
                || id.equals(VanillaGuiOverlay.SUBTITLES.id()) || id.equals(VanillaGuiOverlay.DEBUG_TEXT.id())
                || id.equals(VanillaGuiOverlay.PLAYER_LIST.id())
                || !shot.chat && id.equals(new ResourceLocation(ProjectSeele.MODID, "eva_plug_chat_r64")))
            event.setCanceled(true);
    }

    /** The shot's own clock for the frame being drawn (negative through the lead and the pre-roll). */
    private static double shotTime()
    {
        return (currentFrameTime() - v0) / (double) SECOND;
    }

    /** The shot camera's pose, or in the cockpit and game views where the game's camera was last drawn. */
    private static CinemaPose drawnPose(Minecraft mc)
    {
        CinemaPose p = pose;
        if (p != null) return p;
        var c = mc.gameRenderer.getMainCamera();
        return new CinemaPose(c.getPosition().x, c.getPosition().y, c.getPosition().z, c.getYRot(), c.getXRot(), 0,
                mc.options.fov().get().floatValue());
    }

    private static void csvRowStart(float partial)
    {
        CinemaPose p = drawnPose(Minecraft.getInstance());
        Vec3 subject = shot.camera.subject();
        long now = System.nanoTime();
        csv.append(String.format(Locale.ROOT, "%d,%.6f,%.3f,%d,%.6f,%d,%.3f,%.3f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,",
                frame, frame / (double) list.fps, (frameTime(frame) - v0) / 1.0e6, ticksThisFrame, partial,
                CinemaServerSync.published().tick(), waitNanos / 1.0e6, (frameRealStart - lastFrameRealStart) / 1.0e6,
                p.x(), p.y(), p.z(), p.yaw(), p.pitch(), p.roll(), p.fov()));
        if (subject != null) csv.append(String.format(Locale.ROOT, "%.4f,%.4f,%.4f\n", subject.x, subject.y, subject.z));
        else csv.append(",,\n");
        if (now - recordRealStart > 0 && frame > 0 && frame % (list.fps * 5) == 0)
            ProjectSeele.LOGGER.info("CINEMA shot {} frame {}/{} ({} real fps)", shot.id, frame, frames,
                    String.format(Locale.ROOT, "%.1f", frame / seconds(recordRealStart)));
    }

    private static void captureFrame(Minecraft mc) throws Exception
    {
        RenderTarget target = mc.getMainRenderTarget();
        if (!recorder.sameSize(target))
        {
            failShot(mc, "the frame buffer changed size to " + target.width + "x" + target.height + " during the shot");
            return;
        }
        if (leadIndex < leadFrames)
        {
            leadIndex++;
            if (leadIndex % 200 == 0 || leadIndex == leadFrames)
                ProjectSeele.LOGGER.info("CINEMA shot {} lead {}/{} frames ({} s)", shot.id, leadIndex, leadFrames,
                        String.format(Locale.ROOT, "%.1f", leadIndex * shot.lead / leadFrames));
            return;
        }
        if (frame < 0)
        {
            if (++frame == 0) recordRealStart = System.nanoTime();
            return;
        }
        recorder.capture(target);
        sounds.endFrame(mc, frame, drawnPose(mc).position());
        if (recorder.failure() != null && recorder.failure().startsWith("ffmpeg pipe"))
        {
            failShot(mc, recorder.failure());
            return;
        }
        frame++;
        if (frame >= frames) finishShot(mc);
    }

    private static void finishShot(Minecraft mc) throws Exception
    {
        if (shot.inputs != null) shot.inputs.reset();
        CinemaClock.unlock();
        CinemaServerSync.clearPending();
        double real = seconds(recordRealStart);
        String id = shot.id;
        WRITING.add(recorder.finish(csv.toString()));
        sounds.write(list.out.resolve(id + ".sounds.json"), id, list.fps, frames);
        JsonObject meta = new JsonObject();
        meta.addProperty("shot", id);
        meta.addProperty("fps", list.fps);
        meta.addProperty("frames", frames);
        meta.addProperty("seconds", frames / (double) list.fps);
        meta.addProperty("preroll_frames", preroll);
        meta.addProperty("lead_seconds", shot.lead);
        meta.addProperty("dimension", shot.dimension);
        meta.addProperty("real_seconds", real);
        meta.addProperty("real_fps", frames / real);
        meta.addProperty("max_server_wait_ms", maxWaitNanos / 1.0e6);
        meta.addProperty("late_frames", lateFrames);
        meta.addProperty("idle_timed_out", idleTimedOut);
        meta.addProperty("buffer", mc.getMainRenderTarget().width + "x" + mc.getMainRenderTarget().height);
        Files.writeString(list.out.resolve(id + ".meta.json"), new GsonBuilder().setPrettyPrinting().create().toJson(meta), StandardCharsets.UTF_8);
        ProjectSeele.LOGGER.info("CINEMA shot {} drawn: {} frames in {} s real ({} fps), longest server wait {} ms, {} late frame(s)",
                id, frames, String.format(Locale.ROOT, "%.1f", real), String.format(Locale.ROOT, "%.1f", frames / real),
                String.format(Locale.ROOT, "%.1f", maxWaitNanos / 1.0e6), lateFrames);
        recorder = null;
        sounds = null;
        nextShot(mc);
    }

    private static void failShot(Minecraft mc, String reason)
    {
        String id = shot == null ? "(none)" : shot.id;
        ProjectSeele.LOGGER.error("CINEMA shot {} failed: {}", id, reason);
        FAILED.add(id + ": " + reason);
        if (shot != null && shot.inputs != null) shot.inputs.reset();
        if (recorder != null) recorder.abort();
        recorder = null;
        sounds = null;
        CinemaClock.unlock();
        CinemaServerSync.clearPending();
        if (list == null) enter(Phase.DONE);
        else nextShot(mc);
    }

    private static void done(Minecraft mc)
    {
        pose = null;
        if (stopped) return;
        for (CompletableFuture<Void> f : WRITING) if (!f.isDone()) return;
        stopped = true;
        ProjectSeele.LOGGER.info("CINEMA all shots done ({} failed{})", FAILED.size(), FAILED.isEmpty() ? "" : ": " + String.join("; ", FAILED));
        if (list == null || list.quit) mc.stop();
    }

    private static void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase == TickEvent.Phase.END)
        {
            ticksThisFrame++;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (phase == Phase.RECORD && shot.inputs != null && mc.player != null) shot.inputs.tick(mc, shotTime());
        CinemaPose p = pose;
        if (p == null || mc.player == null || mc.level == null || mc.player.isPassenger()) return;
        if (phase != Phase.SETTLE && phase != Phase.IDLE_WAIT && phase != Phase.RECORD) return;
        // The player rides along with the camera (spectators pass through anything) so the chunks and entities it sees load.
        mc.player.setPos(p.x(), p.y() - mc.player.getEyeHeight(), p.z());
        mc.player.setDeltaMovement(Vec3.ZERO);
    }

    private static void onFov(ViewportEvent.ComputeFov event)
    {
        CinemaPose p = pose;
        if (p != null && event.usedConfiguredFov() && EvaCommandFeedClient.captureTargetOverride() == null) event.setFOV(p.fov());
    }

    private static void onAngles(ViewportEvent.ComputeCameraAngles event)
    {
        CinemaPose p = pose;
        if (p == null || EvaCommandFeedClient.captureTargetOverride() != null) return;
        event.setYaw(p.yaw());
        event.setPitch(p.pitch());
        event.setRoll(p.roll());
    }

    private static void onSound(PlaySoundEvent event)
    {
        CinemaSoundLog log = sounds;
        if (log != null && phase == Phase.RECORD && leadIndex >= leadFrames && frame >= 0) log.heard(event.getSound(), frame);
    }
}
