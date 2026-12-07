package com.projectseele.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.network.ClientboundLaunchBoardR66;
import com.projectseele.network.ClientboundLaunchTrackR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundEvaVideoFramePacket;
import com.projectseele.visual.GeoFrontCommands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * R66: reads the three Units' launch records for the cockpit's launch board (LaunchBoardR66) and tells the pilots.
 * <p>
 * The records are the logistics' own: the R52 route job of each Unit (its phase, its preparation or stowing step, its
 * distance along the route against the route's launch bank and length), the fleet's phase where there is no job, the
 * air transport carrying it, the Unit's own berserk and power. Nothing here changes them.
 * <p>
 * Only players in a plug are told, and only while someone is: the first time at once, then when the board has
 * changed, at most once every LaunchBoardR66.LEAST_TICKS. Every player is told the same board.
 * <p>
 * Players in the command room (ServerboundEvaVideoFramePacket.isCommandViewer) are told the same board for its
 * launch-track screen (ClientboundLaunchTrackR66), at the same rate, with each Unit's route (bank, recovery) and, the
 * first time and after the directory changes, the routes themselves (LaunchTrackR66.sample, read once per directory).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LaunchBoardServerR66
{
    /** An Angel this close to a Unit on the surface (blocks, across), or after the Unit or its pilot, is its fight. */
    private static final double COMBAT_RANGE = 320;

    private record Sent(LaunchBoardR66.Board board, long tick) {}
    /** What a player in the command room was last told: the board, the three routes packed a byte each, the routes' key. */
    private record TrackSent(LaunchBoardR66.Board board, int choices, long tick, int routes) {}

    private static final Map<UUID, Sent> SENT = new HashMap<>();
    private static final Map<UUID, TrackSent> TRACK_SENT = new HashMap<>();
    /** Each Unit's route as the last read() found it (LaunchTrackR66.choice). */
    private static final int[] CHOICE = new int[LaunchBoardR66.UNITS];
    /** The routes of the directory named ROUTES_FOR (null where it could not be read). */
    private static LaunchTrackR66.Routes routes;
    private static String routesFor = "";
    private static final Set<Entity> ANGELS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Per Unit: what its job last showed of its progress, and when that changed (for the hold). */
    private static final int[] PROGRESS = new int[LaunchBoardR66.UNITS];
    private static final long[] PROGRESSED = new long[LaunchBoardR66.UNITS];
    private static final LaunchBoardR66.Status[] LOGGED = new LaunchBoardR66.Status[LaunchBoardR66.UNITS];
    private static LaunchBoardR66.Board lastBoard;
    private static long lastRead;

    private LaunchBoardServerR66() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event)
    {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Angel) ANGELS.add(event.getEntity());
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event)
    {
        if (!event.getLevel().isClientSide()) ANGELS.remove(event.getEntity());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event)
    {
        ANGELS.clear();
        SENT.clear();
        TRACK_SENT.clear();
        routes = null;
        routesFor = "";
        java.util.Arrays.fill(LOGGED, null);
        lastBoard = null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % LaunchBoardR66.SAMPLE_TICKS != 0) return;
        List<ServerPlayer> pilots = new ArrayList<>(), viewers = new ArrayList<>();
        ServerLevel geofront = server.getLevel(GeoFrontCommands.GEOFRONT);
        for (ServerPlayer player : server.getPlayerList().getPlayers())
        {
            if (inPlug(player)) pilots.add(player);
            else if (geofront != null && player.level() == geofront && ServerboundEvaVideoFramePacket.isCommandViewer(geofront, player.position()))
                viewers.add(player);
        }
        // Nobody sees a board: whoever sits in a plug or comes into the command room next is told it afresh.
        if (pilots.isEmpty()) SENT.clear();
        if (viewers.isEmpty()) TRACK_SENT.clear();
        if (pilots.isEmpty() && viewers.isEmpty()) return;
        LaunchBoardR66.Board board = read(server, tick);
        if (!viewers.isEmpty()) track(geofront, viewers, board, tick);
        if (pilots.isEmpty()) return;
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : pilots)
        {
            present.add(player.getUUID());
            Sent sent = SENT.get(player.getUUID());
            if (!LaunchBoardR66.due(board, sent == null ? null : sent.board, sent == null ? 0 : sent.tick, tick)) continue;
            SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ClientboundLaunchBoardR66(board));
            SENT.put(player.getUUID(), new Sent(board, tick));
        }
        SENT.keySet().retainAll(present);
    }

    /** The command room's screen: the board, each Unit's route, the routes when the player has not got them yet. */
    private static void track(ServerLevel level, List<ServerPlayer> viewers, LaunchBoardR66.Board board, long tick)
    {
        LaunchTrackR66.Routes known = routes(level);
        int key = known == null ? 0 : known.key();
        int packed = CHOICE[0] | CHOICE[1] << 8 | CHOICE[2] << 16;
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : viewers)
        {
            present.add(player.getUUID());
            TrackSent sent = TRACK_SENT.get(player.getUUID());
            boolean withRoutes = known != null && (sent == null || sent.routes != key);
            boolean changed = sent == null || !board.equals(sent.board) || packed != sent.choices;
            if (!withRoutes && !(changed && (sent == null || tick - sent.tick >= LaunchBoardR66.LEAST_TICKS))) continue;
            SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new ClientboundLaunchTrackR66(board, CHOICE.clone(), withRoutes ? known : null));
            TRACK_SENT.put(player.getUUID(), new TrackSent(board, packed, tick, withRoutes ? key : sent == null ? 0 : sent.routes));
        }
        TRACK_SENT.keySet().retainAll(present);
    }

    /** The installed directory's routes, read once per directory; the last ones while it is not ready. */
    private static LaunchTrackR66.Routes routes(ServerLevel level)
    {
        var context = NervRouteRuntimeR52.claimed(level) ? NervRouteRuntimeR52.flightContext(level) : null;
        if (context == null) return routes;
        String fingerprint = context.directory().fingerprint();
        if (fingerprint.equals(routesFor)) return routes;
        routesFor = fingerprint;
        long start = System.nanoTime();
        try
        {
            routes = LaunchTrackR66.sample(context.directory());
            int points = 0, count = 0;
            for (LaunchTrackR66.Profile p : routes.profiles()) if (p != null) { points += p.h().length; count++; }
            ProjectSeele.LOGGER.info("R66 launch track: {} routes, {} points from directory {} in {} ms", count, points,
                    fingerprint.substring(0, Math.min(12, fingerprint.length())), (System.nanoTime() - start) / 1_000_000);
        }
        catch (RuntimeException unreadable)
        {
            routes = null;
            ProjectSeele.LOGGER.warn("R66 launch track: the directory's routes could not be read", unreadable);
        }
        return routes;
    }

    /** In a plug, inserted or not, or in a Unit's seat. */
    static boolean inPlug(ServerPlayer player)
    {
        return !player.isSpectator() && (player.getVehicle() instanceof EntryPlugCarrierEntity || EvaPilotResolver.controlTarget(player) != null);
    }

    /** The board as last read, read again once it is SAMPLE_TICKS old: for the command room's people, who only look. */
    static LaunchBoardR66.Board recent(MinecraftServer server)
    {
        long tick = server.getTickCount();
        return lastBoard != null && tick >= lastRead && tick - lastRead <= LaunchBoardR66.SAMPLE_TICKS ? lastBoard : read(server, tick);
    }

    /** The Unit's route as the last read found it (LaunchTrackR66.choice). */
    static int choice(int variant)
    {
        return CHOICE[variant];
    }

    static LaunchBoardR66.Board read(MinecraftServer server, long tick)
    {
        ServerLevel level = server.getLevel(GeoFrontCommands.GEOFRONT);
        if (level == null) return LaunchBoardR66.Board.NONE;
        EvaFleetSavedData fleet = EvaFleetSavedData.get(server);
        boolean claimed = NervRouteRuntimeR52.claimed(level);
        // (both records exist in a world the R52 routes have claimed; asking elsewhere would make empty ones)
        NervRouteRuntimeStateR52 routes = claimed ? level.getDataStorage().get(NervRouteRuntimeStateR52::load, NervRouteRuntimeStateR52.NAME) : null;
        NervAirTransportStateR52 air = claimed ? NervAirTransportRuntimeR52.state(level) : null;
        var context = claimed ? NervRouteRuntimeR52.flightContext(level) : null;
        NervRouteDirectoryR52 directory = context == null ? null : context.directory();
        List<LaunchBoardR66.Unit> units = new ArrayList<>(LaunchBoardR66.UNITS);
        for (int variant = 0; variant < LaunchBoardR66.UNITS; variant++)
        {
            LaunchBoardR66.Unit unit = LaunchBoardR66.map(facts(level, variant, fleet, routes, directory, air, tick));
            if (unit.status() != LOGGED[variant])
            {
                ProjectSeele.LOGGER.info("R66 launch board EVA-0{} {} -> {} place={} held={}", variant, LOGGED[variant], unit.status(), unit.place(), unit.held());
                LOGGED[variant] = unit.status();
            }
            units.add(unit);
        }
        lastRead = tick;
        return lastBoard = new LaunchBoardR66.Board(units);
    }

    private static LaunchBoardR66.Facts facts(ServerLevel level, int variant, EvaFleetSavedData fleet, NervRouteRuntimeStateR52 routes,
                                              NervRouteDirectoryR52 directory, NervAirTransportStateR52 air, long tick)
    {
        var f = new LaunchBoardR66.Facts();
        CHOICE[variant] = 0;
        var entry = fleet.entry(variant).orElse(null);
        if (entry == null)
        {
            f.registered = false;
            return f;
        }
        f.fleet = entry.phase().name();
        EvaUnit01Entity unit = EvaLogisticsDirector.canonicalUnit(level, variant);
        if (unit != null)
        {
            f.berserk = unit.isBerserk();
            f.noPower = unit.isPowerDepleted();
            f.combat = fighting(level, unit);
        }
        var job = routes == null ? null : routes.job(variant);
        if (job != null)
        {
            // (the job's own data, read in place: not copied, not changed)
            CompoundTag data = job.ownerData();
            var snapshot = job.snapshot();
            f.job = job.phase().name();
            f.prepare = data.getString("Prepare");
            f.prepared = data.getBoolean("Prepared");
            f.finish = data.getString("Finish");
            f.returning = data.getBoolean("Returning");
            f.motion = data.getCompound(NervLaunchPhasesR53.KEY).getString("Stage");
            f.waiting = !job.waiting().isEmpty();
            f.countdown = data.contains("PaCountdownTicksR53") ? data.getInt("PaCountdownTicksR53") : -1;
            f.recovery = f.returning;
            var route = directory == null ? null : directory.route(snapshot.route());
            if (route != null)
            {
                f.recovery = route.recovery();
                CHOICE[variant] = LaunchTrackR66.choice(route.bank(), route.recovery());
                try
                {
                    f.total = directory.routeLength(route);
                    f.at = directory.routeDistance(route, snapshot.leg(), snapshot.fraction());
                    if (route.phased()) f.ready = directory.readyDistanceR53(route);
                }
                catch (RuntimeException unreadable)
                {
                    f.at = f.ready = f.total = Double.NaN;
                }
            }
            else if (data.contains("ContinuousDistanceR52"))
            {
                // The routes are still loading: the distance the job last stood at, against its clock's length.
                f.at = data.getDouble("ContinuousDistanceR52");
                double total = data.getCompound("ContinuousClockR52").getDouble("TotalMetres");
                f.total = total > 0 ? total : Double.NaN;
            }
            int progress = Objects.hash(f.job, f.prepare, data.getInt("PrepareTicks"), f.finish, data.getInt("FinishTicks"),
                    snapshot.leg(), snapshot.fraction(), f.countdown, snapshot.route());
            if (progress != PROGRESS[variant] || tick < PROGRESSED[variant])
            {
                PROGRESS[variant] = progress;
                PROGRESSED[variant] = tick;
            }
            f.stalled = (int) Math.min(Integer.MAX_VALUE, tick - PROGRESSED[variant]);
        }
        if (air != null)
        {
            var flight = air.payload(entry.canonicalId());
            if (flight != null) f.air = flight.carrying() ? LaunchBoardR66.AIR_CARRYING : LaunchBoardR66.AIR_INBOUND;
        }
        return f;
    }

    /** An Angel near the Unit, or after it or its pilot. */
    private static boolean fighting(ServerLevel level, EvaUnit01Entity unit)
    {
        Entity pilot = unit.getPilotEntity();
        for (Entity angel : ANGELS)
        {
            if (angel.level() != level || !angel.isAlive()) continue;
            if (angel instanceof Mob mob && mob.getTarget() != null && (mob.getTarget() == unit || mob.getTarget() == pilot)) return true;
            double dx = angel.getX() - unit.getX(), dz = angel.getZ() - unit.getZ();
            if (dx * dx + dz * dz <= COMBAT_RANGE * COMBAT_RANGE) return true;
        }
        return false;
    }
}
