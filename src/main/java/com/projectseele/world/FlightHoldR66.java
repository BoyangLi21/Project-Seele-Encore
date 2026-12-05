package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.projectseele.ProjectSeele;
import com.projectseele.compat.MtrFlightHoldR66;
import com.projectseele.network.ClientboundFlightHoldR66;
import com.projectseele.network.SeeleNetwork;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * R66 (the owner, 2026-12-05): while a mission runs, the airliners of its level stand where they are, and fly on when
 * it ends (MtrFlightHoldR66 does the holding). Every airliner of that level's MTR simulator, not only those the
 * prologue's cameras see: one line flies between both airports, and an airliner kept flying would close up behind
 * a held one in mid-air.
 * <p>
 * Nothing of the hold is saved. Each tick it is read again from the level's campaign (TvCampaignSavedData), so a
 * restart, a cancel, a failure or a mission cleared in any other way lets go by itself. While nobody of the mission is
 * online it lapses after {@link MtrFlightHoldR66#GRACE_TICKS}; a server start counts as their last sighting, so a
 * mission saved mid-way holds its airliners through MTR's catch-up at start-up (MTR's own ServerStarted handler, at
 * normal priority, creates the simulators after this one).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlightHoldR66
{
    private static final int TRACE_TICKS = 100;
    private static final Map<ResourceKey<Level>, MtrFlightHoldR66.Clock> CLOCKS = new HashMap<>();
    private static final Map<ResourceKey<Level>, String> HELD = new HashMap<>();
    /** Each simulator's airliners' progress at the last look; the inner maps are touched on that simulator's thread. */
    private static final Map<String, Map<Long, Double>> LAST = new ConcurrentHashMap<>();
    private static int traceTicks;

    private FlightHoldR66() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void started(ServerStartedEvent event)
    {
        reset();
        if (!MtrFlightHoldR66.ENABLED)
        {
            ProjectSeele.LOGGER.info("R66 flight hold off (-Dprojectseele.flightHoldR66=false)");
            return;
        }
        MinecraftServer server = event.getServer();
        for (ServerLevel level : server.getAllLevels())
            if (TvCampaignSavedData.peek(level) != null) clock(level).started(server.getTickCount());
        evaluate(server);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || !MtrFlightHoldR66.ENABLED) return;
        MinecraftServer server = event.getServer();
        evaluate(server);
        if (!MtrFlightHoldR66.TRACE || ++traceTicks < TRACE_TICKS) return;
        traceTicks = 0;
        for (ServerLevel level : server.getAllLevels())
            if (HELD.containsKey(level.dimension()) || TvCampaignSavedData.peek(level) != null)
                snapshot(key(level), HELD.containsKey(level.dimension()) ? "trace, held" : "trace, free");
    }

    private static void evaluate(MinecraftServer server)
    {
        long now = server.getTickCount();
        List<ServerLevel> changed = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels())
        {
            TvCampaignSavedData data = TvCampaignSavedData.peek(level);
            boolean mission = data != null && MtrFlightHoldR66.missionHolds(data.active, data.phase, data.targetDeathConfirmedR45);
            if (!mission && !CLOCKS.containsKey(level.dimension())) continue;
            MtrFlightHoldR66.Clock clock = clock(level);
            boolean before = clock.held();
            if (clock.update(now, mission, mission && present(server, data)) == before) continue;
            if (clock.held()) HELD.put(level.dimension(), key(level));
            else HELD.remove(level.dimension());
            changed.add(level);
        }
        if (changed.isEmpty()) return;
        MtrFlightHoldR66.serverHold(new HashSet<>(HELD.values()));
        for (ServerLevel level : changed) announce(server, level);
    }

    private static void announce(MinecraftServer server, ServerLevel level)
    {
        TvCampaignSavedData data = TvCampaignSavedData.peek(level);
        boolean held = HELD.containsKey(level.dimension());
        boolean mission = data != null && MtrFlightHoldR66.missionHolds(data.active, data.phase, data.targetDeathConfirmedR45);
        String why = held ? "mission running" : mission ? "nobody of the mission online for 60 s" : "mission over";
        ProjectSeele.LOGGER.info("R66 flight hold {} in {}: {} (mission '{}', phase {}), held steps so far server {} client {}",
                held ? "ON" : "OFF", level.dimension().location(), why, data == null ? "" : data.active,
                data == null ? "idle" : data.phase, MtrFlightHoldR66.heldSteps(false), MtrFlightHoldR66.heldSteps(true));
        snapshot(key(level), held ? "at hold" : "at release");
        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new ClientboundFlightHoldR66(level.dimension().location(), held));
    }

    /** One look at a simulator's airliners, logged from its own thread between two steps. */
    private static void snapshot(String key, String label)
    {
        Object simulator = MtrFlightHoldR66.simulator(key);
        if (simulator == null)
        {
            ProjectSeele.LOGGER.info("R66 flight hold {} {}: no MTR simulator (yet)", label, key);
            return;
        }
        MtrFlightHoldR66.runOn(simulator, () ->
        {
            MtrFlightHoldR66.Snapshot look = MtrFlightHoldR66.describeServer(simulator, LAST.computeIfAbsent(key, k -> new HashMap<>()));
            ProjectSeele.LOGGER.info("R66 flight hold {} {} (server): {} airliners, {} moved since the last look, largest step {} blocks, held steps {}{}",
                    label, key, look.airliners(), look.moved(), String.format(Locale.ROOT, "%.3f", look.largestStep()),
                    MtrFlightHoldR66.heldSteps(false), look.lines());
        });
    }

    /** Someone the mission belongs to is on the server: its owner, a commander or a pilot (anyone, if it names nobody). */
    private static boolean present(MinecraftServer server, TvCampaignSavedData data)
    {
        if (data.owner == null && data.sorties.isEmpty()) return !server.getPlayerList().getPlayers().isEmpty();
        if (online(server, data.owner)) return true;
        for (TvCampaignSavedData.Sortie sortie : data.sorties.values())
            if (online(server, sortie.commander) || online(server, sortie.pilotR45)) return true;
        return false;
    }

    private static boolean online(MinecraftServer server, UUID id)
    {
        return id != null && server.getPlayerList().getPlayer(id) != null;
    }

    @SubscribeEvent
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event)
    {
        tell(event.getEntity());
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event)
    {
        tell(event.getEntity());
    }

    @SubscribeEvent
    public static void respawned(PlayerEvent.PlayerRespawnEvent event)
    {
        tell(event.getEntity());
    }

    private static void tell(Player player)
    {
        if (!MtrFlightHoldR66.ENABLED || !(player instanceof ServerPlayer serverPlayer)) return;
        ResourceKey<Level> dimension = serverPlayer.level().dimension();
        SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> serverPlayer),
                new ClientboundFlightHoldR66(dimension.location(), HELD.containsKey(dimension)));
    }

    @SubscribeEvent
    public static void unloaded(LevelEvent.Unload event)
    {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        CLOCKS.remove(level.dimension());
        if (HELD.remove(level.dimension()) != null) MtrFlightHoldR66.serverHold(new HashSet<>(HELD.values()));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event)
    {
        reset();
    }

    private static void reset()
    {
        CLOCKS.clear();
        HELD.clear();
        LAST.clear();
        traceTicks = 0;
        MtrFlightHoldR66.serverHold(Set.of());
    }

    private static MtrFlightHoldR66.Clock clock(ServerLevel level)
    {
        return CLOCKS.computeIfAbsent(level.dimension(), k -> new MtrFlightHoldR66.Clock());
    }

    private static String key(ServerLevel level)
    {
        return MtrFlightHoldR66.simulatorKey(level.dimension().location().getNamespace(), level.dimension().location().getPath());
    }
}
