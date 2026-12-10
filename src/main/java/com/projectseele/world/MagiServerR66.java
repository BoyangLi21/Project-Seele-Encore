package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.projectseele.ProjectSeele;
import com.projectseele.alarm.AngelAlarmSystem;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.RamielEntity;
import com.projectseele.network.ClientboundMagiR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundEvaVideoFramePacket;
import com.projectseele.visual.GeoFrontCommands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * R66: reads the game for the command rooms' MAGI screen (MagiR66) and tells the players there, only while someone is
 * in a room or in a plug. Read only: the launch's own job, the Yashima gun's service, the city's lifts, the Angels; nothing here is
 * asked by any of them.
 * <p>
 * The motion shown is the most pressing one: the Yashima gun once it is manned, a Unit on its way up, the city on the
 * move, an Angel, else the self check. The main screen carries the vote for MAIN_TICKS when a launch is called (the
 * countdown starts) or the manned gun begins its charge with all three votes, or is triggered while it is refused. A
 * shot takes the main screen back at once, and it stays free for AFTER_SHOT_TICKS: the hit is what the room watches.
 * <p>
 * Ritsuko reads the decisions out to the rooms and the plugs (MagiReportR66): an Angel found, a launch with all three
 * votes (a few seconds before its countdown) or without power, the gun's shot once a charge, the city on the move.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagiServerR66
{
    private static final int SAMPLE_TICKS = 5, CITY_TICKS = 20, RELEASED_TICKS = 100;

    private static final Map<UUID, ClientboundMagiR66> SENT = new HashMap<>();
    /** Per Unit: since when its launch has been under way up the shaft, and the launch already put to the main screen. */
    private static final long[] RELEASED = new long[LaunchBoardR66.UNITS];
    private static final UUID[] CALLED = new UUID[LaunchBoardR66.UNITS];
    /** Per Unit: the launch Ritsuko has reported. */
    private static final UUID[] REPORTED = new UUID[LaunchBoardR66.UNITS];
    private static int subject = -1, shots;
    private static boolean chargeShown, triggerShown, chargeReported, angelReported;
    private static long mainUntil = Long.MIN_VALUE / 2, shotAt = Long.MIN_VALUE / 2, cityRead = Long.MIN_VALUE / 2;
    private static Tokyo3RetractionDirector.Status city;
    private static String logged = "";

    private MagiServerR66() {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event)
    {
        SENT.clear();
        java.util.Arrays.fill(RELEASED, 0);
        java.util.Arrays.fill(CALLED, null);
        java.util.Arrays.fill(REPORTED, null);
        MagiReportR66.clear();
        subject = -1;
        shots = 0;
        chargeShown = triggerShown = chargeReported = angelReported = false;
        mainUntil = shotAt = cityRead = Long.MIN_VALUE / 2;
        city = null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % SAMPLE_TICKS != 0) return;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.getLevel(GeoFrontCommands.GEOFRONT);
        if (level == null) return;
        List<ServerPlayer> viewers = new ArrayList<>(), listeners = new ArrayList<>();
        for (ServerPlayer player : level.players())
        {
            boolean viewer = ServerboundEvaVideoFramePacket.isCommandViewer(level, player.position());
            if (viewer) viewers.add(player);
            if (viewer || EvaPilotResolver.controlTarget(player) != null) listeners.add(player);
        }
        if (viewers.isEmpty()) SENT.clear();
        if (listeners.isEmpty()) return;
        long now = server.getTickCount();
        MagiR66.State state = read(level, now, !viewers.isEmpty());
        report(state, now);
        MagiReportR66.tick(level, listeners, now);
        if (viewers.isEmpty()) return;
        boolean main = now < mainUntil;
        ClientboundMagiR66 packet = new ClientboundMagiR66(state, main);
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : viewers)
        {
            present.add(player.getUUID());
            if (packet.equals(SENT.get(player.getUUID()))) continue;
            SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
            SENT.put(player.getUUID(), packet);
        }
        SENT.keySet().retainAll(present);
        String note = state.title() + " " + state.result() + " " + state.votes() + "/3" + (main ? " main" : "");
        if (!note.equals(logged)) ProjectSeele.LOGGER.info("R66 MAGI: {}", logged = note);
    }

    /** The reports that follow from the motion alone; a launch's and the gun's are made where they are read. */
    private static void report(MagiR66.State state, long now)
    {
        switch (state.motion())
        {
            case SELF_CHECK -> angelReported = false;
            case ANGEL ->
            {
                if (!angelReported) MagiReportR66.make(MagiReportR66.Line.ANGEL, now);
                angelReported = true;
            }
            case CITY_DOWN, CITY_UP ->
            {
                if (state.result() != MagiR66.Result.REFUSED)
                    MagiReportR66.make(state.motion() == MagiR66.Motion.CITY_DOWN ? MagiReportR66.Line.CITY_DOWN : MagiReportR66.Line.CITY_UP, now);
            }
            default -> {}
        }
    }

    /** {@code room}: someone looks at the screens; the pilots alone do not need the city read. */
    private static MagiR66.State read(ServerLevel level, long now, boolean room)
    {
        // (the moving city is read from its 96 towers: once a second will do)
        if (!room)
        {
            city = null;
            cityRead = Long.MIN_VALUE / 2;
        }
        else if (now - cityRead >= CITY_TICKS || now < cityRead)
        {
            cityRead = now;
            try
            {
                city = Tokyo3RetractionDirector.status(level, IntegratedNervMapBuilder.tokyo3Origin(level));
            }
            catch (RuntimeException loading)
            {
                city = null;
            }
        }
        float lowered = city == null ? -1 : city.physicalRetractionFraction();
        MagiR66.State shot = yashima(level, now);
        if (shot != null) return shot;
        BattleBroadcastR66.Contact angel = angel(level);
        LaunchBoardR66.Board board = LaunchBoardServerR66.recent(level.getServer());
        MagiR66.State launch = launch(level, board, angel, lowered, now);
        if (launch != null) return launch;
        if (city != null && city.targetDepth() != city.depth()) return MagiR66.city(city.targetDepth() > city.depth(), lowered, city.phase());
        if (angel != null)
        {
            var centre = IntegratedNervMapBuilder.tokyo3Origin(level);
            return MagiR66.angel((angel.flags() & BattleBroadcastR66.FIELD_DOWN) != 0, angel.height(),
                    Math.hypot(angel.x() - centre.getX(), angel.z() - centre.getZ()));
        }
        int caged = 0;
        for (LaunchBoardR66.Unit unit : board.units()) if (unit.status() == LaunchBoardR66.Status.STANDBY) caged++;
        return MagiR66.selfCheck(lowered, caged, AngelAlarmSystem.sounding());
    }

    /** The Angel the battle screens follow, while it lives. */
    private static BattleBroadcastR66.Contact angel(ServerLevel level)
    {
        BattleBroadcastR66.Contact primary = BattleBroadcastR66.primary(BattleMapDirectorR66.contacts(level));
        return primary == null || primary.health() <= 0 ? null : primary;
    }

    private static MagiR66.State launch(ServerLevel level, LaunchBoardR66.Board board, BattleBroadcastR66.Contact angel, float lowered, long now)
    {
        int best = -1;
        double most = 0;
        for (int i = 0; i < LaunchBoardR66.UNITS; i++)
        {
            LaunchBoardR66.Unit unit = board.unit(i);
            boolean up = unit.status() == LaunchBoardR66.Status.LAUNCHING || unit.status() == LaunchBoardR66.Status.OUTLET;
            if (!up) RELEASED[i] = 0;
            else if (RELEASED[i] == 0) RELEASED[i] = now;
            double score = switch (unit.status())
            {
                case PREPARING, ENTRY, DRAINING, GATES, RELEASE, TRANSFER -> 10 + unit.position() * 10;
                case LAUNCH_STANDBY -> unit.countdown() ? 100 : 50;
                // A Unit just released keeps its vote on the screen a while; then one still below comes first.
                case LAUNCHING, OUTLET -> now - RELEASED[i] < RELEASED_TICKS ? 90 : 5;
                default -> 0;
            };
            if (score > 0 && i == subject) score += 2;
            if (score <= most) continue;
            most = score;
            best = i;
        }
        subject = best;
        if (best < 0) return null;
        LaunchBoardR66.Unit unit = board.unit(best);
        EvaUnit01Entity eva = EvaLogisticsDirector.canonicalUnit(level, best);
        if (eva == null) return null;
        boolean up = RELEASED[best] != 0;
        NervRouteRuntimeStateR52 routes = NervRouteRuntimeR52.claimed(level)
                ? level.getDataStorage().get(NervRouteRuntimeStateR52::load, NervRouteRuntimeStateR52.NAME) : null;
        var job = routes == null ? null : routes.job(best);
        // (the job's own data, read in place: not copied, not changed)
        CompoundTag data = job == null ? null : job.ownerData();
        // The launch's own release waits for this flag: every leaf open, or on time to be clear of the Unit on its way.
        MagiR66.Exit exit = up || data != null && data.getBoolean("LaunchDoorsOpenR60") ? MagiR66.Exit.CLEAR
                : data != null && data.contains("LaunchDoorsStartedR54") ? MagiR66.Exit.OPENING : MagiR66.Exit.CLOSED;
        boolean occupied = data == null || !data.contains("AssemblyKindR52") || data.getString("AssemblyKindR52").equals("OCCUPIED");
        int bank = LaunchTrackR66.bank(LaunchBoardServerR66.choice(best));
        MagiR66.State state = MagiR66.launch(new MagiR66.Launch(best, eva.getPowerTicks() / (float) Math.max(1, eva.getPowerCapacityTicks()),
                eva.isUmbilicalConnected(), EvaPilotResolver.pilot(eva) != null, occupied, exit, unit.position(),
                eva.synchronizationUnavailable(0) ? -1 : eva.getSynchronizationRatio(0), bank == 0 ? "" : LaunchTrackR66.EXITS[bank - 1] + " B" + bank,
                angel == null ? Double.NaN : Math.hypot(angel.x() - eva.getX(), angel.z() - eva.getZ()), lowered));
        if (job != null && (up || unit.countdown()) && state.result() != MagiR66.Result.WAIT && !job.snapshot().task().equals(CALLED[best]))
        {
            CALLED[best] = job.snapshot().task();
            // (someone who comes in while it is already in the shaft sees the side screen only)
            if (!up || now - RELEASED[best] < SAMPLE_TICKS) mainUntil = now + MagiR66.MAIN_TICKS;
        }
        if (job != null && state.result() != MagiR66.Result.WAIT && !job.snapshot().task().equals(REPORTED[best]))
        {
            REPORTED[best] = job.snapshot().task();
            if (!up || now - RELEASED[best] < SAMPLE_TICKS)
                MagiReportR66.make(state.result() == MagiR66.Result.REFUSED ? MagiReportR66.Line.LAUNCH_NO
                        : MagiReportR66.Line.values()[MagiReportR66.Line.LAUNCH_0.ordinal() + best], now);
        }
        return state;
    }

    private static MagiR66.State yashima(ServerLevel level, long now)
    {
        TvCampaignSavedData data = TvCampaignSavedData.peek(level);
        if (data == null || !data.active.equals("ramiel") || !data.phase.equals("combat") || data.targetDeathConfirmedR45 || data.angel == null
                || TvYashimaStationR52.plan(level).isEmpty()) return null;
        TvYashimaSavedDataR50 gun = TvYashimaSavedDataR50.peek(level);
        EvaUnit01Entity shooter = TvSortiesR32.assignedUnit(level, data, 1);
        Entity target = level.getEntity(data.angel);
        if (gun == null || !gun.matches(data) || shooter == null || !(target instanceof RamielEntity ramiel) || !ramiel.isAlive()) return null;
        boolean manned = shooter.fixedCannonOperatingR52();
        if (!manned && gun.shots == 0) return null;
        int[] power = TvYashimaDirectorR50.powerR64(level, shooter);
        if (power == null) return null;
        int total = Math.max(1, SeeleConfig.CANNON_CHARGE_TICKS.get()), charge = Math.min(total, shooter.getCannonCharge());
        // Its core opens for the last twenty ticks of its own charge (RamielEntity.tick).
        int opens = ramiel.isCharging() ? Math.max(0, TvYashimaCombatCommsR54.chargeRemainingR54(ramiel) - 20) : 0;
        YashimaCannonPosition at = new YashimaCannonPosition(TvYashimaStationR52.gun(level), shooter);
        MagiR66.State state = MagiR66.yashima(new MagiR66.Yashima(power[0], TvYashimaDirectorR50.GRID_LINES_R66, power[2] == 1,
                manned && at.ready(), gun.coolantReady, gun.reloadReady, Math.max(0, gun.serviceTicksR53), charge / (float) total, total - charge,
                ramiel.isExposed(), opens, SeeleConfig.YASHIMA_BEAM_CHARGE_TICKS.get(), at.position().distanceTo(target.position())));
        if (gun.shots != shots)
        {
            if (gun.shots > shots)
            {
                shotAt = now;
                mainUntil = now;
            }
            shots = gun.shots;
        }
        MagiR66.Result result = state.result();
        boolean trigger = shooter.chargingHeldR66();
        // (one report for a charge: what the vote is as it begins)
        if (charge == 0) chargeReported = false;
        else if (!chargeReported && result != MagiR66.Result.REFUSED)
        {
            chargeReported = true;
            MagiReportR66.make(result == MagiR66.Result.GO ? MagiReportR66.Line.SHOT : MagiReportR66.Line.SHOT_WAIT, now);
        }
        if (charge == 0) chargeShown = false;
        else if (!chargeShown && result == MagiR66.Result.GO)
        {
            chargeShown = true;
            mainUntil = now + MagiR66.MAIN_TICKS;
        }
        if (!trigger) triggerShown = false;
        else if (!triggerShown && result == MagiR66.Result.REFUSED && now - shotAt >= MagiR66.AFTER_SHOT_TICKS)
        {
            triggerShown = true;
            mainUntil = now + MagiR66.MAIN_TICKS;
            MagiReportR66.make(MagiReportR66.Line.SHOT_NO, now);
        }
        return state;
    }

    /** Where the range is measured from: the gun, or its shooter while it is not loaded. */
    private record YashimaCannonPosition(com.projectseele.entity.YashimaCannonEntityR52 gun, EvaUnit01Entity shooter)
    {
        boolean ready()
        {
            return gun != null && gun.readyR52();
        }

        net.minecraft.world.phys.Vec3 position()
        {
            return Objects.requireNonNullElse(gun, shooter).position();
        }
    }
}
