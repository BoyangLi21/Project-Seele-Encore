package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.SachielEntity;
import com.projectseele.entity.SachielTacticsR34;
import com.projectseele.network.ClientboundSachielPrologueR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * R66 UN prologue to the Sachiel chapter, played at every Sachiel start before the chapter's alert. It holds the chapter
 * inside its "alert" phase (AutoSortieR32 holds NPC units until the battle-stations line), keeps the real Sachiel from
 * spawning until the walking actor reaches its spawn, and then hands the alert back. The actor is tagged scenery: no
 * target, invulnerable, removed with discard() (not killed, so no Angel-death systems fire) and refused on reload. The
 * UN's aircraft, batteries and weapons are drawn by the clients from the timeline; the server only walks the actor,
 * says the lines and lets every mission participant in the dimension watch wherever they are (PrologueStageR66).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class SachielPrologueR66
{
    public static final String TAG = "seele_prologue_r66";
    private static final TicketType<ChunkPos> TICKET = TicketType.create("seele_prologue_r66", Comparator.comparingLong(ChunkPos::toLong), 60);
    /** Anyone else this close to the middle of the route sees the effects without the directed camera. */
    private static final double EFFECT_RANGE = 900;
    /** When the stage moves with the shots, it loads the next shot's chunks this long before the cut. */
    private static final int PRELOAD = 60;
    /**
     * The opening (R66, the owner 2026-12-05: the stage first, the static only when that runs late). The order is
     * given; the show waits on its first frame while the stage's chunks go to every viewer's client and are built in
     * the first shot's view, the clients covering it with the feed's static (SachielPrologueClientR66). It begins
     * when every viewer has said its picture is whole (ServerboundSachielPrologueReadyR66), or after
     * {@link #OPENING_MOST} ticks with the clients still covering what is missing.
     * -Dprojectseele.prologueOpeningWaitR66=false begins at once, as before.
     * The first picture took 93-114 ticks right after a join and 123-139 right after coming back from the overworld
     * on the review rig (12-05). Past the limit the show runs under the static, its first lines unseen, so the limit
     * sits above the slowest measured; the static lasts as long either way.
     */
    private static final boolean OPENING_WAIT = !"false".equals(System.getProperty("projectseele.prologueOpeningWaitR66"));
    private static final int OPENING_MOST = 100;

    private static final class Run
    {
        final long generation;
        /** The show's tick 0; while it waits on its first frame, the tick now. */
        long started;
        /** The show runs; false while it waits on its first frame for the viewers ({@link #OPENING_MOST}). */
        boolean rolling;
        int waited;
        final Set<UUID> ready = new HashSet<>();
        final Route route;
        final Vec3 centre;
        final Vec3[] shotCentres = new Vec3[CUTS.length];
        final boolean moves;
        UUID actor;
        /** The actor's network id, kept from its creation: level.getEntity(uuid) cannot see it until its section is accessible. */
        int actorId = -1;
        final Set<UUID> owned = new HashSet<>(), told = new HashSet<>(), watching = new HashSet<>();
        final Map<Long, Double> columns = new HashMap<>();
        final PrologueStageR66 stage;
        int nextLine, shot;
        double actorY;
        int actorLeg;
        float yaw;
        Vec3 actorAt;

        Run(ServerLevel level, long started, long generation, Route route)
        {
            this.started = started; this.generation = generation; this.route = route;
            this.centre = stageCentre(route, -1);
            for (int i = 0; i < CUTS.length; i++) shotCentres[i] = stageCentre(route, i);
            this.stage = new PrologueStageR66(level, centre, SachielPrologueTimelineR66.actor(route, 0));
            // One window when it holds the whole prologue (a long view distance, the owner's 32), else one per camera
            // shot, moved at each cut (chunks still inside stay on the client; the next shot's are loaded ahead).
            double need = 0;
            for (int t = 0; t < DURATION; t += 5)
            {
                Vec3 at = SachielPrologueTimelineR66.actor(route, t);
                Vec3 camera = SachielPrologueTimelineR66.camera(route, t, at, SachielPrologueTimelineR66.actor(route, N2_BLAST), Ground.ROUTE).position();
                need = Math.max(need, Math.max(Math.sqrt(at.subtract(centre).horizontalDistanceSqr()), Math.sqrt(camera.subtract(centre).horizontalDistanceSqr())));
            }
            this.moves = need > stage.reach() - 24;
            if (moves) stage.recentre(shotCentres[0]);
        }
    }

    private static final Map<ServerLevel, Run> RUNS = new WeakHashMap<>();

    private SachielPrologueR66() {}

    /** R66 broadcast: the stage of the prologue running in this level, or null. */
    static PrologueStageR66 stage(ServerLevel level)
    {
        Run run = RUNS.get(level);
        return run == null ? null : run.stage;
    }

    public static boolean running(ServerLevel level)
    {
        return RUNS.containsKey(level);
    }

    /** TvCampaignDirector calls this as the Sachiel chapter begins, before the surface Angel would spawn. */
    public static boolean start(ServerLevel level, TvCampaignSavedData data)
    {
        if (RUNS.containsKey(level)) return false;
        boolean surface = SurfaceAngelPlanR52.handles(level, data.active);
        if (!shouldPlay(data.active, surface)) return false;
        var site = SurfaceAngelPlanR52.site(level, data.active).orElse(null);
        if (site == null) return false;
        Vec3 spawn = site.spawn();
        // Elsewhere the actor comes straight down the real route's first leg reversed (its walk direction at the spawn).
        Vec3 dir = site.route().size() < 2 ? new Vec3(0, 0, 1) : site.route().get(1).subtract(site.route().get(0));
        Route route = Route.forSpawn(spawn, dir);
        data.sachielPrologueSeenR66 = true;
        data.setDirty();
        var run = new Run(level, level.getGameTime(), data.generationR43, route);
        run.rolling = !OPENING_WAIT;
        RUNS.put(level, run);
        Vec3 from = route.along(0, 0);
        retain(level, from);
        level.getChunkAt(BlockPos.containing(from)); // the actor must stand on the real ground
        double footing = footing(level, run, 0, 0);
        run.actorY = Double.isNaN(footing) ? ground(level, from, from.y) : footing;
        run.actorAt = new Vec3(from.x, run.actorY, from.z);
        run.yaw = yaw(route.heading(0, 0));
        var actor = ModEntities.SACHIEL.get().create(level);
        if (actor != null)
        {
            actor.moveTo(from.x, run.actorY, from.z, run.yaw, 0);
            actor.yBodyRot = actor.yHeadRot = run.yaw;
            actor.setNoAi(true);
            actor.setInvulnerable(true);
            actor.addTag(TAG);
            run.owned.add(actor.getUUID());
            if (level.addFreshEntity(actor)) { run.actor = actor.getUUID(); run.actorId = actor.getId(); run.stage.pair(actor); }
        }
        tell(level, run, true);
        // Nobody to wait for: no participant watches with the camera.
        if (!run.rolling && run.watching.isEmpty()) roll(level, run, "no viewer");
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue started: generation={} actor={} legA={}..{} legB={}..{} jump={} stage moves={} opening {}",
                run.generation, run.actor == null ? "refused" : actor.getId(), from, route.along(0, route.length(0)), route.along(1, 0), route.end(), route.jumps(), run.moves,
                run.rolling ? "at once" : "after the viewers' first picture, " + OPENING_MOST + " ticks at most");
        return true;
    }

    /** A viewer's client holds the first shot whole (ServerboundSachielPrologueReadyR66). */
    public static void ready(ServerPlayer player)
    {
        var run = RUNS.get(player.serverLevel());
        if (run != null && !run.rolling && run.watching.contains(player.getUUID())) run.ready.add(player.getUUID());
    }

    /** The show begins: its clock starts from this tick, and every client is told again (bystanders for the first time). */
    private static void roll(ServerLevel level, Run run, String why)
    {
        run.rolling = true;
        run.started = level.getGameTime();
        run.told.clear();
        tell(level, run, true);
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue opened after {} ticks on its first frame ({}): {} of {} viewers ready, stage {}",
                run.waited, why, run.ready.size(), run.watching.size(), run.stage.report());
    }

    /** One tick of the wait on the first frame: the stage goes on sending; the clock stays at 0. */
    private static void waitOpening(ServerLevel level, Run run)
    {
        run.started = level.getGameTime();
        run.waited++;
        if (run.waited % 40 == 0) tell(level, run, true);
        List<ServerPlayer> watching = new ArrayList<>();
        boolean all = true;
        for (var player : level.players())
            if (run.watching.contains(player.getUUID())) { watching.add(player); all &= run.ready.contains(player.getUUID()); }
        run.stage.tick(watching);
        if (watching.isEmpty()) roll(level, run, "no viewer left");
        else if (all) roll(level, run, "every picture whole");
        else if (run.waited >= OPENING_MOST) roll(level, run, "the most it waits");
    }

    /** Enter in the cinematic or /seele sortie skip: only a mission participant (or an operator) may cut it short. */
    public static boolean requestSkip(ServerPlayer player, ServerLevel level)
    {
        if (!RUNS.containsKey(level)) return false;
        if (!player.hasPermissions(2) && !CombatCommandBriefR47.recipients(level, null).contains(player)) return false;
        return skip(level);
    }

    public static boolean skip(ServerLevel level)
    {
        var run = RUNS.get(level);
        if (run == null) return false;
        finish(level, run, true);
        return true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        PrologueStageR66.tickRestores(event.getServer());
        if (RUNS.isEmpty()) return;
        for (var entry : List.copyOf(RUNS.entrySet()))
        {
            var level = entry.getKey();
            var run = entry.getValue();
            var data = TvCampaignSavedData.get(level);
            if (!"sachiel".equals(data.active) || !"alert".equals(data.phase) || data.generationR43 != run.generation)
            {
                finish(level, run, false);
                continue;
            }
            if (!run.rolling)
            {
                waitOpening(level, run);
                continue;
            }
            int elapsed = (int) (level.getGameTime() - run.started);
            if (elapsed >= DURATION)
            {
                finish(level, run, true);
                continue;
            }
            if (run.moves)
            {
                int shot = shotIndex(elapsed);
                if (shot != run.shot) { run.shot = shot; run.stage.recentre(run.shotCentres[shot]); }
                if (shot + 1 < CUTS.length && elapsed == Math.max(CUTS[shot] + 1, CUTS[shot + 1] - PRELOAD)) run.stage.preload(run.shotCentres[shot + 1]);
            }
            moveActor(level, run, elapsed);
            while (run.nextLine < LINES.size() && LINES.get(run.nextLine).tick() <= elapsed) say(level, LINES.get(run.nextLine++));
            if (elapsed % 40 == 0) tell(level, run, true);
            if (elapsed % 20 == 0 || elapsed == CUT) run.stage.focus(run.actorAt);
            List<ServerPlayer> watching = new ArrayList<>();
            for (var player : level.players()) if (run.watching.contains(player.getUUID())) watching.add(player);
            run.stage.tick(watching);
            if (elapsed % 400 == 200) ProjectSeele.LOGGER.info("R66 Sachiel UN prologue t={} actor={} stage {}", elapsed, run.actorAt, run.stage.report());
        }
    }

    private static void moveActor(ServerLevel level, Run run, int elapsed)
    {
        int leg = leg(elapsed);
        double walked = walked(run.route, elapsed);
        Vec3 point = run.route.along(leg, walked);
        if (elapsed % 20 == 0) retain(level, point);
        boolean jumped = leg != run.actorLeg;
        if (jumped)
        {
            // The cut: leg B starts somewhere else, so the actor stands there at once, on its ground and facing its way.
            retain(level, point);
            level.getChunkAt(BlockPos.containing(point));
            run.actorLeg = leg;
            double footing = footing(level, run, leg, walked);
            run.actorY = Double.isNaN(footing) ? ground(level, point, point.y) : footing;
            run.yaw = yaw(run.route.heading(leg, walked));
        }
        double groundY = footing(level, run, leg, walked);
        if (!Double.isNaN(groundY)) run.actorY += (groundY - run.actorY) * .2;
        Vec3 at = new Vec3(point.x, run.actorY, point.z);
        // The heading is smoothed along the route; the body turns after it a little at a time.
        float target = yaw(run.route.heading(leg, walked));
        run.yaw += net.minecraft.util.Mth.wrapDegrees(target - run.yaw) * .12F;
        if (run.actor != null && level.getEntity(run.actor) instanceof SachielEntity actor)
        {
            Vec3 delta = jumped ? Vec3.ZERO : at.subtract(actor.position());
            actor.setTarget(null);
            actor.setPos(at.x, at.y, at.z);
            actor.setYRot(run.yaw); actor.yBodyRot = actor.yHeadRot = run.yaw;
            // The client walks the actor and plays its steps from its own clock (SachielPrologueClientR66): no
            // gameplay foley here, or each step would sound twice and a tick apart.
            SachielTacticsR34.recordMotion(actor, delta, false);
        }
        run.actorAt = at;
    }

    private static void say(ServerLevel level, Line line)
    {
        Component name = Component.translatable(line.speaker()).append(" · ").append(Component.translatable(line.channel()));
        Component text = Component.translatable(line.key());
        for (var player : CombatCommandBriefR47.recipients(level, null)) NervStaffDialogue.say(player, name, text);
    }

    /**
     * Start (or stop) the client timeline: the directed camera for every participant in the dimension wherever they
     * are (the owner, 2026-12-01), the effects alone for anyone else near the route. Late arrivals join on the next pass.
     */
    private static void tell(ServerLevel level, Run run, boolean active)
    {
        // -1: the show waits on its first frame; only the participants are told, so that their camera goes there.
        int elapsed = run.rolling ? (int) (level.getGameTime() - run.started) : -1;
        var participants = new HashSet<>(CombatCommandBriefR47.recipients(level, null));
        int actorId = run.actorId;
        double[] route = run.route.encode();
        for (var player : level.players())
        {
            if (!active)
            {
                if (run.told.contains(player.getUUID()))
                    SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), ClientboundSachielPrologueR66.stop());
                continue;
            }
            boolean camera = participants.contains(player);
            double distance = Math.sqrt(player.position().subtract(run.centre).horizontalDistanceSqr());
            if (run.told.contains(player.getUUID()) || !camera && (distance > EFFECT_RANGE || !run.rolling)) continue;
            if (camera) run.watching.add(player.getUUID());
            SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ClientboundSachielPrologueR66(true, camera, elapsed, actorId, route));
            run.told.add(player.getUUID());
        }
    }

    private static void finish(ServerLevel level, Run run, boolean handBack)
    {
        RUNS.remove(level);
        int elapsed = run.rolling ? (int) (level.getGameTime() - run.started) : 0;
        run.stage.close();
        for (UUID id : run.owned) { Entity e = level.getEntity(id); if (e != null) e.discard(); }
        tell(level, run, false);
        var data = TvCampaignSavedData.get(level);
        // Only the mission that played it gets its alert back; a cancelled or replaced one keeps its own state.
        if (handBack && "sachiel".equals(data.active) && "alert".equals(data.phase) && data.generationR43 == run.generation)
        {
            data.alertStarted = level.getGameTime();
            data.alertLine = alertLineAfter(elapsed);
            data.setDirty();
        }
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue ended after {} ticks (handed back={})", elapsed, handBack);
    }

    /** Prologue scenery never outlives its run: a reloaded actor is refused. */
    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event)
    {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.getEntity().getTags().contains(TAG)) return;
        var run = RUNS.get(level);
        if (run == null || !run.owned.contains(event.getEntity().getUUID())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event)
    {
        if (event.getLevel() instanceof ServerLevel level) RUNS.remove(level);
    }

    /** Where the actor's feet land {@code walked} blocks along a leg (narrow decks and walls are stepped over). */
    private static double footing(ServerLevel level, Run run, int leg, double walked)
    {
        return SachielPrologueTimelineR66.footing(d -> column(level, run, leg, d), walked);
    }

    /** The ground across the leg {@code walked} blocks along it: the middle of three heights, so a ditch or post is ignored. */
    private static double column(ServerLevel level, Run run, int leg, double walked)
    {
        int step = (int) Math.round(walked);
        long key = (long) leg << 32 | (step & 0xffffffffL);
        var known = run.columns.get(key);
        if (known != null) return known;
        double length = run.route.length(leg);
        double s = Math.max(-12, Math.min(length + 12, step));
        Vec3 at = s < 0 ? run.route.along(leg, 0).subtract(run.route.heading(leg, 0).scale(-s))
                : s > length ? run.route.along(leg, length).add(run.route.heading(leg, length).scale(s - length)) : run.route.along(leg, s);
        Vec3 side = lateral(run.route.heading(leg, Math.max(0, Math.min(length, s))));
        double[] h = new double[3];
        for (int k = 0; k < 3; k++)
        {
            var pos = BlockPos.containing(at.add(side.scale(5 * (k - 1))));
            if (!level.hasChunkAt(pos)) return Double.NaN;
            h[k] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        }
        Arrays.sort(h);
        run.columns.put(key, h[1]);
        return h[1];
    }

    private static double ground(ServerLevel level, Vec3 at, double fallback)
    {
        var pos = BlockPos.containing(at);
        return level.hasChunkAt(pos) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) : fallback;
    }

    private static float yaw(Vec3 direction)
    {
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    private static void retain(ServerLevel level, Vec3 at)
    {
        var chunk = new ChunkPos(BlockPos.containing(at));
        level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk);
    }
}
