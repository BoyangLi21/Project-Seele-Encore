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
import com.projectseele.network.SeeleNetwork;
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
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LaunchBoardServerR66
{
    /** An Angel this close to a Unit on the surface (blocks, across), or after the Unit or its pilot, is its fight. */
    private static final double COMBAT_RANGE = 320;

    private record Sent(LaunchBoardR66.Board board, long tick) {}

    private static final Map<UUID, Sent> SENT = new HashMap<>();
    private static final Set<Entity> ANGELS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Per Unit: what its job last showed of its progress, and when that changed (for the hold). */
    private static final int[] PROGRESS = new int[LaunchBoardR66.UNITS];
    private static final long[] PROGRESSED = new long[LaunchBoardR66.UNITS];
    private static final LaunchBoardR66.Status[] LOGGED = new LaunchBoardR66.Status[LaunchBoardR66.UNITS];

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
        java.util.Arrays.fill(LOGGED, null);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % LaunchBoardR66.SAMPLE_TICKS != 0) return;
        List<ServerPlayer> pilots = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (inPlug(player)) pilots.add(player);
        if (pilots.isEmpty())
        {
            // Nobody sees the board: nothing is read, and whoever sits in a plug next is told it afresh.
            SENT.clear();
            return;
        }
        LaunchBoardR66.Board board = read(server, tick);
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

    /** In a plug, inserted or not, or in a Unit's seat. */
    static boolean inPlug(ServerPlayer player)
    {
        return !player.isSpectator() && (player.getVehicle() instanceof EntryPlugCarrierEntity || EvaPilotResolver.controlTarget(player) != null);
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
        return new LaunchBoardR66.Board(units);
    }

    private static LaunchBoardR66.Facts facts(ServerLevel level, int variant, EvaFleetSavedData fleet, NervRouteRuntimeStateR52 routes,
                                              NervRouteDirectoryR52 directory, NervAirTransportStateR52 air, long tick)
    {
        var f = new LaunchBoardR66.Facts();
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
