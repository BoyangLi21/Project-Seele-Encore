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
 * R66 UN prologue to the Sachiel chapter, played once per world before the chapter's alert. It holds the chapter
 * inside its "alert" phase (AutoSortieR32 holds NPC units until the battle-stations line), keeps the real Sachiel from
 * spawning until the walking actor reaches its spawn, and then hands the alert back. The actor and the gunships are
 * tagged scenery: no target, invulnerable, removed with discard() (not killed, so no Angel-death systems fire) and
 * refused on reload. Every mission participant in the dimension watches it wherever they are (PrologueStageR66).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class SachielPrologueR66
{
    public static final String TAG = "seele_prologue_r66";
    private static final TicketType<ChunkPos> TICKET = TicketType.create("seele_prologue_r66", Comparator.comparingLong(ChunkPos::toLong), 60);
    /** Anyone else this close to the path sees the effects without the directed camera. */
    private static final double EFFECT_RANGE = 768;

    private static final class Run
    {
        final long started, generation;
        final Vec3 end, dir;
        UUID actor;
        final UUID[] craft = new UUID[CRAFTS];
        final boolean[] craftDone = new boolean[CRAFTS];
        final Set<UUID> owned = new HashSet<>(), told = new HashSet<>(), watching = new HashSet<>();
        final Map<Integer, Double> columns = new HashMap<>();
        final PrologueStageR66 stage;
        int nextLine;
        double actorY;
        Vec3 actorAt;

        Run(ServerLevel level, long started, long generation, Vec3 end, Vec3 dir)
        {
            this.started = started; this.generation = generation; this.end = end; this.dir = dir;
            this.stage = new PrologueStageR66(level, end.subtract(dir.scale(STAGE_BACK)), pathPoint(end, dir, 0));
        }

        Vec3 centre() { return end.subtract(dir.scale(PATH / 2)); }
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
        if (!shouldPlay(data.active, surface, data.sachielPrologueSeenR66)) return false;
        var site = SurfaceAngelPlanR52.site(level, data.active).orElse(null);
        if (site == null) return false;
        Vec3 end = site.spawn();
        Vec3 dir = site.route().isEmpty() ? new Vec3(0, 0, 1) : site.route().get(0).subtract(end).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : dir.normalize();
        data.sachielPrologueSeenR66 = true;
        data.setDirty();
        var run = new Run(level, level.getGameTime(), data.generationR43, end, dir);
        RUNS.put(level, run);
        Vec3 from = pathPoint(end, dir, 0);
        retain(level, from);
        level.getChunkAt(BlockPos.containing(from)); // the actor must stand on the real ground
        double footing = footing(level, run, 0);
        run.actorY = Double.isNaN(footing) ? ground(level, from, end.y) : footing;
        run.actorAt = new Vec3(from.x, run.actorY, from.z);
        var actor = ModEntities.SACHIEL.get().create(level);
        if (actor != null)
        {
            float yaw = yaw(dir);
            actor.moveTo(from.x, run.actorY, from.z, yaw, 0);
            actor.yBodyRot = actor.yHeadRot = yaw;
            actor.setNoAi(true);
            actor.setInvulnerable(true);
            actor.addTag(TAG);
            run.owned.add(actor.getUUID());
            if (level.addFreshEntity(actor)) { run.actor = actor.getUUID(); run.stage.pair(actor); }
        }
        tell(level, run, true);
        ProjectSeele.LOGGER.info("R66 Sachiel UN prologue started: generation={} from={} to={}", run.generation, from, end);
        return true;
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
            int elapsed = (int) (level.getGameTime() - run.started);
            if (elapsed >= DURATION)
            {
                finish(level, run, true);
                continue;
            }
            moveActor(level, run, elapsed);
            moveCraft(level, run, elapsed);
            while (run.nextLine < LINES.size() && LINES.get(run.nextLine).tick() <= elapsed) say(level, LINES.get(run.nextLine++));
            if (elapsed % 40 == 0) tell(level, run, true);
            if (elapsed % 20 == 0) run.stage.focus(run.actorAt);
            List<ServerPlayer> watching = new ArrayList<>();
            for (var player : level.players()) if (run.watching.contains(player.getUUID())) watching.add(player);
            run.stage.tick(watching);
        }
    }

    private static void moveActor(ServerLevel level, Run run, int elapsed)
    {
        Vec3 point = pathPoint(run.end, run.dir, elapsed);
        if (elapsed % 20 == 0) retain(level, point);
        double groundY = footing(level, run, walked(elapsed));
        if (!Double.isNaN(groundY)) run.actorY += (groundY - run.actorY) * .2;
        Vec3 at = new Vec3(point.x, run.actorY, point.z);
        if (run.actor != null && level.getEntity(run.actor) instanceof SachielEntity actor)
        {
            Vec3 delta = at.subtract(actor.position());
            float yaw = yaw(run.dir);
            actor.setTarget(null);
            actor.setPos(at.x, at.y, at.z);
            actor.setYRot(yaw); actor.yBodyRot = actor.yHeadRot = yaw;
            SachielTacticsR34.recordMotion(actor, delta);
        }
        run.actorAt = at;
    }

    private static void moveCraft(ServerLevel level, Run run, int elapsed)
    {
        for (int i = 0; i < CRAFTS; i++)
        {
            Vec3 station = craftStation(i, elapsed, run.actorAt, run.dir);
            Vec3 at = craftPosition(i, elapsed, run.actorAt, run.dir, ground(level, station, run.actorAt.y));
            Entity craft = run.craft[i] == null ? null : level.getEntity(run.craft[i]);
            if (at == null)
            {
                if (run.craft[i] != null)
                {
                    if (craft != null) { run.stage.unpair(craft); craft.discard(); }
                    run.craft[i] = null;
                    run.craftDone[i] = true;
                }
                continue;
            }
            if (craft == null)
            {
                if (run.craftDone[i] || run.craft[i] != null) continue;
                var created = ModEntities.UN_TRANSPORT.get().create(level);
                if (created == null) continue;
                created.configure(0, false);
                created.addTag(TAG);
                created.setPos(at);
                run.owned.add(created.getUUID());
                if (level.addFreshEntity(created)) { run.craft[i] = created.getUUID(); run.stage.pair(created); }
                else run.craftDone[i] = true;
                continue;
            }
            Vec3 facing = elapsed >= CRAFT_DEPART ? at.subtract(craft.position()) : run.actorAt.subtract(at);
            float yaw = facing.horizontalDistanceSqr() < 1e-4 ? craft.getYRot() : yaw(facing);
            craft.setPos(at.x, at.y, at.z);
            craft.setYRot(yaw);
            craft.setXRot(i == DOWNED && elapsed >= BEAM ? Math.min(35, (elapsed - BEAM) * .8F) : 0);
            if (elapsed % 20 == 0) retain(level, at);
        }
    }

    private static void say(ServerLevel level, Line line)
    {
        Component name = Component.translatable(line.speaker()).append(" · ").append(Component.translatable(line.channel()));
        Component text = Component.translatable(line.key());
        for (var player : CombatCommandBriefR47.recipients(level, null)) NervStaffDialogue.say(player, name, text);
    }

    /**
     * Start (or stop) the client timeline: the directed camera for every participant in the dimension wherever they
     * are (the owner, 2026-12-01), the effects alone for anyone else near the path. Late arrivals join on the next pass.
     */
    private static void tell(ServerLevel level, Run run, boolean active)
    {
        int elapsed = (int) (level.getGameTime() - run.started);
        var participants = new HashSet<>(CombatCommandBriefR47.recipients(level, null));
        Vec3 centre = run.centre();
        Entity actor = run.actor == null ? null : level.getEntity(run.actor);
        int actorId = actor != null ? actor.getId() : -1;
        for (var player : level.players())
        {
            double distance = Math.sqrt(player.position().subtract(centre).horizontalDistanceSqr());
            if (!active)
            {
                if (run.told.contains(player.getUUID()))
                    SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), ClientboundSachielPrologueR66.stop());
                continue;
            }
            boolean camera = participants.contains(player);
            if (run.told.contains(player.getUUID()) || !camera && distance > EFFECT_RANGE) continue;
            if (camera) run.watching.add(player.getUUID());
            SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ClientboundSachielPrologueR66(true, camera, elapsed,
                    actorId, run.end.x, run.end.y, run.end.z, (float) run.dir.x, (float) run.dir.z));
            run.told.add(player.getUUID());
        }
    }

    private static void finish(ServerLevel level, Run run, boolean handBack)
    {
        RUNS.remove(level);
        int elapsed = (int) (level.getGameTime() - run.started);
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

    /** Prologue scenery never outlives its run: a reloaded actor or gunship is refused. */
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

    /** Where the actor's feet land {@code walked} blocks along its path (narrow decks and walls are stepped over). */
    private static double footing(ServerLevel level, Run run, double walked)
    {
        return SachielPrologueTimelineR66.footing(d -> column(level, run, d), walked);
    }

    /** The ground across the path {@code walked} blocks along it: the middle of three heights, so a ditch or post is ignored. */
    private static double column(ServerLevel level, Run run, double walked)
    {
        int key = (int) Math.round(walked);
        var known = run.columns.get(key);
        if (known != null) return known;
        Vec3 at = run.end.subtract(run.dir.scale(PATH - key)), side = lateral(run.dir);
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
