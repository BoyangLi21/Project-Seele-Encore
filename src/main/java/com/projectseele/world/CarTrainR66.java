package com.projectseele.world;

import com.google.gson.JsonParser;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.CarTrainPlatformEntityR66;
import com.projectseele.network.ClientboundCarTrainRouteR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.registry.ModEntities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * The car train's server side (R66): reads car_train_r66.json from the world folder when the server starts, keeps the
 * one platform (CarTrainPlatformEntityR66) in existence and its chunks loaded, sends the route to every client, keeps
 * riders aboard while it runs, and answers `/seele cartrain`. Without the file the feature is off.
 *
 * The platform holds its own trip; this class only remembers which entity it is and where it last was (SavedData in
 * the route's level), so the right chunk is loaded at start and a lost platform can be replaced at the surface station.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class CarTrainR66
{
    private static final TicketType<ChunkPos> TICKET = TicketType.create("projectseele_car_train_r66", Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final String DATA_NAME = "projectseele_car_train_r66";

    private record Loaded(ResourceKey<Level> dimension, CarTrainRouteR66 route) {}

    private static volatile Loaded loaded;
    private static int missingChecks;
    private static boolean warnedLevel;
    // The client's copy, written on its main thread when the route packet arrives.
    private static volatile ResourceLocation clientDimension;
    private static volatile CarTrainRouteR66 clientRoute;

    private CarTrainR66()
    {
    }

    /** Where the platform is: kept in the route's level so the start-up ticket lands on it. */
    public static final class Data extends SavedData
    {
        UUID platform;
        double s = Double.NaN;
        double target = Double.NaN;
        boolean moving;

        static Data get(ServerLevel level)
        {
            return level.getDataStorage().computeIfAbsent(Data::load, Data::new, DATA_NAME);
        }

        static Data load(CompoundTag tag)
        {
            Data data = new Data();
            if (tag.hasUUID("Platform")) data.platform = tag.getUUID("Platform");
            if (tag.contains("S")) data.s = tag.getDouble("S");
            if (tag.contains("Target")) data.target = tag.getDouble("Target");
            data.moving = tag.getBoolean("Moving");
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag)
        {
            if (platform != null) tag.putUUID("Platform", platform);
            if (!Double.isNaN(s)) tag.putDouble("S", s);
            if (!Double.isNaN(target)) tag.putDouble("Target", target);
            tag.putBoolean("Moving", moving);
            return tag;
        }
    }

    // ---------------------------------------------------------------- route

    /** The route for this level, or null: on the server from the world file, on a client from the server's copy. */
    public static CarTrainRouteR66 route(Level level)
    {
        if (level == null) return null;
        if (!level.isClientSide)
        {
            Loaded l = loaded;
            return l != null && level.dimension().equals(l.dimension()) ? l.route() : null;
        }
        CarTrainRouteR66 route = clientRoute;
        return route != null && level.dimension().location().equals(clientDimension) ? route : null;
    }

    private static void load(MinecraftServer server)
    {
        loaded = null;
        missingChecks = 0;
        warnedLevel = false;
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(CarTrainRouteR66.FILE);
        if (!Files.isRegularFile(file))
        {
            ProjectSeele.LOGGER.info("R66 CAR TRAIN off: no {} in the world folder", CarTrainRouteR66.FILE);
            return;
        }
        try
        {
            var route = CarTrainRouteR66.parse(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
            loaded = new Loaded(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(route.dimension())), route);
            ProjectSeele.LOGGER.info("R66 CAR TRAIN route {}: {} rail points, {} blocks of rail ({} horizontal), stops surface s={} geofront s={}, speed {}",
                    route.dimension(), route.pointCount(), String.format("%.1f", route.length()), String.format("%.1f", route.horizontalLength()),
                    String.format("%.2f", route.station(0).s()), String.format("%.2f", route.station(1).s()), route.speed());
        }
        catch (Exception failure)
        {
            ProjectSeele.LOGGER.error("R66 CAR TRAIN off: {} unreadable", file, failure);
        }
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event)
    {
        load(event.getServer());
        Loaded l = loaded;
        if (l == null) return;
        ServerLevel level = event.getServer().getLevel(l.dimension());
        if (level != null) retain(level, l.route(), Data.get(level));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event)
    {
        loaded = null;
        missingChecks = 0;
    }

    // ---------------------------------------------------------------- keeping the platform

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 10 != 0) return;
        Loaded l = loaded;
        if (l == null) return;
        ServerLevel level = event.getServer().getLevel(l.dimension());
        if (level == null)
        {
            if (!warnedLevel) ProjectSeele.LOGGER.error("R66 CAR TRAIN level {} does not exist; the car train stays off", l.dimension().location());
            warnedLevel = true;
            return;
        }
        Data data = Data.get(level);
        retain(level, l.route(), data);
        Entity found = data.platform == null ? null : level.getEntity(data.platform);
        if (found instanceof CarTrainPlatformEntityR66)
        {
            missingChecks = 0;
            return;
        }
        if (data.platform == null)
        {
            spawn(level, l.route(), data, "none recorded");
            return;
        }
        // Only declare it lost once the entities of the chunk it was saved in have been loaded and it is not among them.
        var where = l.route().pose(Double.isNaN(data.s) ? l.route().station(0).s() : data.s);
        var chunk = new ChunkPos(BlockPos.containing(where.x(), where.y(), where.z()));
        if (level.areEntitiesLoaded(chunk.toLong()) && ++missingChecks >= 6)
            spawn(level, l.route(), data, "platform " + data.platform + " not found at s " + String.format("%.1f", data.s));
    }

    /** Region tickets on the platform's chunk, and ahead of it while it runs (renewed every 10 ticks, expire after 100). */
    private static void retain(ServerLevel level, CarTrainRouteR66 route, Data data)
    {
        double s = Double.isNaN(data.s) ? route.station(0).s() : data.s;
        ticket(level, route, s);
        if (data.moving && !Double.isNaN(data.target))
        {
            double dir = Math.signum(data.target - s);
            for (double ahead = 16; ahead <= 48; ahead += 16) ticket(level, route, s + dir * Math.min(ahead, Math.abs(data.target - s)));
        }
    }

    private static void ticket(ServerLevel level, CarTrainRouteR66 route, double s)
    {
        var p = route.pose(s);
        var chunk = new ChunkPos(BlockPos.containing(p.x(), p.y(), p.z()));
        // Distance 3 makes the ticket chunk and its eight neighbours entity-ticking, wider than the deck.
        level.getChunkSource().addRegionTicket(TICKET, chunk, 3, chunk);
    }

    private static CarTrainPlatformEntityR66 spawn(ServerLevel level, CarTrainRouteR66 route, Data data, String why)
    {
        var at = route.pose(route.station(0).s());
        level.getChunkAt(BlockPos.containing(at.x(), at.y(), at.z()));
        var platform = ModEntities.CAR_TRAIN_R66.get().create(level);
        if (platform == null) return null;
        platform.placeAtStation(route, 0);
        data.platform = platform.getUUID();
        data.s = route.station(0).s();
        data.target = data.s;
        data.moving = false;
        data.setDirty();
        missingChecks = 0;
        if (!level.addFreshEntity(platform))
        {
            ProjectSeele.LOGGER.error("R66 CAR TRAIN platform could not be added at the surface station");
            return null;
        }
        ProjectSeele.LOGGER.info("R66 CAR TRAIN platform {} placed at the surface station ({}): {}", platform.getUUID(),
                String.format("%.1f %.1f %.1f", at.x(), at.y(), at.z()), why);
        return platform;
    }

    /** Called by a platform each server tick: false means another platform owns the route and this one must go. */
    public static boolean adopt(ServerLevel level, CarTrainPlatformEntityR66 platform)
    {
        Data data = Data.get(level);
        if (data.platform == null)
        {
            data.platform = platform.getUUID();
            data.setDirty();
            ProjectSeele.LOGGER.info("R66 CAR TRAIN platform {} adopted", platform.getUUID());
        }
        return data.platform.equals(platform.getUUID());
    }

    public static void report(ServerLevel level, CarTrainPlatformEntityR66 platform)
    {
        Data data = Data.get(level);
        boolean moving = platform.tripState() != CarTrainPlatformEntityR66.IDLE;
        if (data.s != platform.s() || data.moving != moving || data.target != platform.targetS())
        {
            data.s = platform.s();
            data.moving = moving;
            data.target = platform.targetS();
            data.setDirty();
        }
    }

    private static CarTrainPlatformEntityR66 platform(MinecraftServer server)
    {
        Loaded l = loaded;
        if (l == null) return null;
        ServerLevel level = server.getLevel(l.dimension());
        if (level == null) return null;
        Data data = Data.get(level);
        return data.platform != null && level.getEntity(data.platform) instanceof CarTrainPlatformEntityR66 p ? p : null;
    }

    // ---------------------------------------------------------------- clients

    private static ClientboundCarTrainRouteR66 packet()
    {
        Loaded l = loaded;
        return l == null ? ClientboundCarTrainRouteR66.none() : new ClientboundCarTrainRouteR66(l.dimension().location(), l.route());
    }

    /** Client main thread: the server's route, or none. */
    public static void receive(ResourceLocation dimension, CarTrainRouteR66 route)
    {
        clientDimension = dimension;
        clientRoute = route;
        if (route != null) ProjectSeele.LOGGER.info("R66 CAR TRAIN client route for {}: {} points, {} blocks", dimension, route.pointCount(), String.format("%.1f", route.length()));
    }

    @SubscribeEvent
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player) SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet());
    }

    // ---------------------------------------------------------------- riders

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player && player.getRootVehicle() instanceof CarTrainPlatformEntityR66 platform) platform.releaseForLogout(player);
    }

    /**
     * While the deck runs nobody steps off it or out of a vehicle riding it, and nobody aboard mounts something else
     * (startRiding would drop the old vehicle without asking). A vehicle that is itself gone lets its riders go.
     */
    @SubscribeEvent
    public static void mount(EntityMountEvent event)
    {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        Entity rider = event.getEntityMounting(), target = event.getEntityBeingMounted();
        if (rider == null || target == null) return;
        if (event.isDismounting())
        {
            if (target instanceof CarTrainPlatformEntityR66 platform ? platform.dismountLocked(rider)
                    : !target.isRemoved() && target.getRootVehicle() instanceof CarTrainPlatformEntityR66 root && root.dismountLocked(rider))
                event.setCanceled(true);
        }
        else if (!(target instanceof CarTrainPlatformEntityR66) && rider.getVehicle() != null && rider.getRootVehicle() instanceof CarTrainPlatformEntityR66 platform
                && platform.dismountLocked(rider))
            event.setCanceled(true);
    }

    /** A teleport (command, pearl, chorus fruit) or a portal takes a rider off first: past the lock, at its place on the deck. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void teleported(EntityTeleportEvent event)
    {
        releaseTraveller(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void travelling(EntityTravelToDimensionEvent event)
    {
        releaseTraveller(event.getEntity());
    }

    private static void releaseTraveller(Entity e)
    {
        if (e != null && !e.level().isClientSide && e.getVehicle() != null && e.getRootVehicle() instanceof CarTrainPlatformEntityR66 platform) platform.release(e);
    }

    // ---------------------------------------------------------------- /seele cartrain

    public static LiteralArgumentBuilder<CommandSourceStack> carTrainCommand()
    {
        return Commands.literal("cartrain")
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("reset").executes(c -> reset(c.getSource())))
                .then(Commands.literal("go").executes(c -> go(c.getSource(), -1))
                        .then(Commands.literal(CarTrainRouteR66.SURFACE).executes(c -> go(c.getSource(), 0)))
                        .then(Commands.literal(CarTrainRouteR66.GEOFRONT).executes(c -> go(c.getSource(), 1))));
    }

    private static int status(CommandSourceStack source)
    {
        Loaded l = loaded;
        if (l == null)
        {
            source.sendFailure(Component.literal("Car train off: no usable " + CarTrainRouteR66.FILE + " in the world folder (see the server log)."));
            return 0;
        }
        var route = l.route();
        source.sendSuccess(() -> Component.literal(String.format("Car train route %s: %d points, %.1f blocks of rail, surface s=%.2f, geofront s=%.2f, %.1f blocks/s",
                route.dimension(), route.pointCount(), route.length(), route.station(0).s(), route.station(1).s(), route.speed())), false);
        ServerLevel level = source.getServer().getLevel(l.dimension());
        Data data = level == null ? null : Data.get(level);
        var platform = platform(source.getServer());
        if (platform == null)
        {
            source.sendSuccess(() -> Component.literal("Platform " + (data == null || data.platform == null ? "not placed yet" : data.platform + " not loaded")
                    + (data == null || Double.isNaN(data.s) ? "" : String.format(", last at s=%.2f", data.s))), false);
            return 1;
        }
        String[] states = {"idle", "departure warning", "moving"};
        int at = route.stationAt(platform.s(), 0.05);
        source.sendSuccess(() -> Component.literal(String.format("Platform %s: %s at s=%.2f (%s), target s=%.2f, %d passengers, %d carried by position, at %.1f %.1f %.1f",
                platform.getUUID(), states[platform.tripState()], platform.s(), at < 0 ? "between stations" : route.station(at).name() + " station",
                platform.targetS(), platform.passengerCount(), platform.carriedCount(), platform.getX(), platform.getY(), platform.getZ())), false);
        return 1;
    }

    private static int reset(CommandSourceStack source)
    {
        MinecraftServer server = source.getServer();
        load(server);
        SeeleNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet());
        Loaded l = loaded;
        if (l == null)
        {
            source.sendFailure(Component.literal("Car train off: no usable " + CarTrainRouteR66.FILE + " in the world folder (see the server log)."));
            return 0;
        }
        ServerLevel level = server.getLevel(l.dimension());
        if (level == null)
        {
            source.sendFailure(Component.literal("Level " + l.dimension().location() + " does not exist."));
            return 0;
        }
        int removed = 0;
        for (var old : level.getEntities(EntityTypeTest.forClass(CarTrainPlatformEntityR66.class), p -> true))
        {
            old.releaseAll();
            old.discard();
            removed++;
        }
        Data data = Data.get(level);
        data.platform = null;
        var fresh = spawn(level, l.route(), data, "/seele cartrain reset");
        int count = removed;
        source.sendSuccess(() -> Component.literal("Car train route re-read; removed " + count + " loaded platform(s); "
                + (fresh == null ? "no new platform could be placed." : "new platform idle at the surface station.")), true);
        return fresh == null ? 0 : 1;
    }

    private static int go(CommandSourceStack source, int station)
    {
        Loaded l = loaded;
        var platform = platform(source.getServer());
        if (l == null || platform == null)
        {
            source.sendFailure(Component.literal(l == null ? "Car train off." : "The car train platform is not loaded (try /seele cartrain status)."));
            return 0;
        }
        var route = l.route();
        int pressed = station;
        if (pressed < 0)
        {
            // Without a station: as if the button where it waits were pressed (between stations it returns to the surface).
            int at = route.stationAt(platform.s(), 0.05);
            pressed = at < 0 ? 0 : at;
        }
        var order = platform.press((ServerLevel) platform.level(), route, pressed, "/seele cartrain go by " + source.getTextName());
        String name = route.station(pressed).name();
        if (order == CarTrainRouteR66.Order.IGNORE)
        {
            source.sendFailure(Component.literal("The car train is busy (departure warning or moving)."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(order == CarTrainRouteR66.Order.DEPART ? "Car train departs from the " + name + " station in 5 s."
                : "Car train called to the " + name + " station; it leaves in 5 s."), true);
        return 1;
    }
}
