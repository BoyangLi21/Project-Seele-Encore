package com.projectseele.entity;

import com.projectseele.ProjectSeele;
import com.projectseele.registry.ModSounds;
import com.projectseele.world.CarTrainR66;
import com.projectseele.world.CarTrainRouteR66;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The episode-1 car train (R66): one level deck that shuttles on the straight track between the surface station and
 * the GeoFront floor station, moved only by its distance s along the route polyline (CarTrainRouteR66).
 *
 * Server and client both compute the pose from s. The server syncs the trip (state, from, to, elapsed ticks) and the
 * client runs its own trip clock, kept within a few ticks of the server's, so the deck and everything riding it move
 * smoothly at 10 blocks/s without position packets (which the client ignores once it has the route).
 *
 * Riding: at departure everything resting on the deck footprint (players, mobs, vehicles; not projectiles, items or
 * orbs) is made a passenger at its own deck offset; a player driving a vehicle stays in the vehicle, which rides the
 * deck. An entity whose startRiding refuses is carried instead by setPos every tick with matching motion. Nobody can
 * leave while it moves (CarTrainR66 cancels the dismount); on arrival everything is let off where it stands.
 */
public final class CarTrainPlatformEntityR66 extends Entity
{
    public static final int IDLE = 0;
    public static final int WARNING = 1;
    public static final int MOVING = 2;
    public static final int WARNING_TICKS = 100;
    public static final double RAMP_SECONDS = 2.0;
    /** Deck structure below the top: the chevron side panels and the collision slab. */
    public static final double DECK_DEPTH = 1.25;

    private static final EntityDataAccessor<Integer> DATA_STATE = SynchedEntityData.defineId(CarTrainPlatformEntityR66.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_FROM = SynchedEntityData.defineId(CarTrainPlatformEntityR66.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TO = SynchedEntityData.defineId(CarTrainPlatformEntityR66.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_ELAPSED = SynchedEntityData.defineId(CarTrainPlatformEntityR66.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> DATA_SEATS = SynchedEntityData.defineId(CarTrainPlatformEntityR66.class, EntityDataSerializers.COMPOUND_TAG);

    /** A rider's place on the deck: deck-local lateral/up/along offsets and its yaw relative to the deck. */
    public record Seat(double lateral, double up, double along, float yaw) {}

    // The live deck on each side, for Superb Warfare's terrain sampler (deckTerrainTop); a route has one.
    private static volatile WeakReference<CarTrainPlatformEntityR66> serverDeck = new WeakReference<>(null);
    private static volatile WeakReference<CarTrainPlatformEntityR66> clientDeck = new WeakReference<>(null);

    private int state = IDLE;
    private double fromS = Double.NaN;
    private double toS = Double.NaN;
    private int elapsed;
    private double s = Double.NaN;
    private double prevS = Double.NaN;
    private CarTrainRouteR66.Pose pose;
    private double deckWidth;
    private double deckLength;
    private double cullDepth = 16;
    private Vec3 velocity = Vec3.ZERO;
    private final Map<UUID, Seat> seats = new HashMap<>();
    private final Set<UUID> carried = new LinkedHashSet<>();
    private final CarTrainRouteR66.ButtonEdge[] buttons = {new CarTrainRouteR66.ButtonEdge(), new CarTrainRouteR66.ButtonEdge()};
    private boolean releasing;
    private boolean warnedNoRoute;
    private double clientElapsed = -1;

    public CarTrainPlatformEntityR66(EntityType<? extends CarTrainPlatformEntityR66> type, Level level)
    {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData()
    {
        this.entityData.define(DATA_STATE, IDLE);
        this.entityData.define(DATA_FROM, 0F);
        this.entityData.define(DATA_TO, 0F);
        this.entityData.define(DATA_ELAPSED, 0);
        this.entityData.define(DATA_SEATS, new CompoundTag());
    }

    // ---------------------------------------------------------------- route and pose

    /** The route of this level (server: the world-root file; client: the copy the server sent), or null. */
    public CarTrainRouteR66 route()
    {
        return CarTrainR66.route(this.level());
    }

    /** Parks the deck idle at a station; used when the runtime places a new platform. */
    public void placeAtStation(CarTrainRouteR66 route, int station)
    {
        double at = route.station(station).s();
        this.state = IDLE;
        this.fromS = at;
        this.toS = at;
        this.elapsed = 0;
        this.s = at;
        this.prevS = at;
        applyPose(route);
        syncTrip();
    }

    public double s()
    {
        return this.s;
    }

    public int tripState()
    {
        return this.level().isClientSide ? this.entityData.get(DATA_STATE) : this.state;
    }

    public double targetS()
    {
        return this.level().isClientSide ? this.entityData.get(DATA_TO) : this.toS;
    }

    public int passengerCount()
    {
        return this.getPassengers().size();
    }

    public int carriedCount()
    {
        return this.carried.size();
    }

    /** Distance along the rail at this frame, for drawing. */
    public double renderS(float partialTick)
    {
        if (Double.isNaN(this.s)) return Double.NaN;
        return Double.isNaN(this.prevS) ? this.s : Mth.lerp(partialTick, this.prevS, this.s);
    }

    /** Amber edge lights: blinking during the departure warning, steady while running, off at rest. */
    public boolean lightsOn(float partialTick)
    {
        int st = tripState();
        if (st == WARNING) return ((this.tickCount + partialTick) % 10F) < 5F;
        return st == MOVING;
    }

    private void applyPose(CarTrainRouteR66 route)
    {
        this.deckWidth = route.deck().width();
        this.deckLength = route.deck().length();
        var next = route.pose(this.s);
        if (this.pose != null)
            this.velocity = new Vec3(next.x() - this.pose.x(), next.y() - this.pose.y(), next.z() - this.pose.z());
        this.pose = next;
        this.setYRot(next.yaw());
        this.setPos(next.x(), next.y(), next.z());
        this.cullDepth = route.maxFrameHeight(this.s) + 1.5;
    }

    @Override
    protected AABB makeBoundingBox()
    {
        // Runs from Entity's constructor too, before this class's fields exist.
        if (this.pose == null || this.deckWidth <= 0) return super.makeBoundingBox();
        double fx = Math.abs(this.pose.fx()), fz = Math.abs(this.pose.fz());
        double ex = fx * this.deckLength / 2 + fz * this.deckWidth / 2;
        double ez = fz * this.deckLength / 2 + fx * this.deckWidth / 2;
        Vec3 at = this.position();
        return new AABB(at.x - ex, at.y - DECK_DEPTH, at.z - ez, at.x + ex, at.y, at.z + ez);
    }

    @Override
    public AABB getBoundingBoxForCulling()
    {
        AABB deck = this.getBoundingBox();
        return new AABB(deck.minX - 1, deck.maxY - this.cullDepth, deck.minZ - 1, deck.maxX + 1, deck.maxY + 1.5, deck.maxZ + 1);
    }

    /**
     * Owner 12-10: a Superb Warfare car on the deck tilted and bounced, and kept the tilt when locked. Superb Warfare
     * sets a car's pitch and roll from the block tops under its wheels (VehicleMotionUtils.sampleTerrainTop) and never
     * looks at entities, so on the deck it read the station pit's rails 2 below on some wheels and nothing on the others
     * and leaned the car towards 45 degrees, while its collision box rested on the deck: the tilted box dug into the
     * deck and was pushed up again. Its sampler asks here (SbwTerrainBoxesR53Mixin): over the deck's collision box the
     * deck top is terrain, so the wheels read the same flat floor that holds the car up.
     *
     * @param blocks the highest block top Superb Warfare found in the column, or null
     * @return the higher of that and the deck top, when the deck top lies in the span it scans (y - down .. y + up)
     */
    public static Double deckTerrainTop(Level level, double x, double y, double z, double up, double down, Double blocks)
    {
        CarTrainPlatformEntityR66 deck = (level.isClientSide ? clientDeck : serverDeck).get();
        if (deck == null || deck.isRemoved() || deck.level() != level || deck.pose == null) return blocks;
        AABB box = deck.getBoundingBox();
        if (x < box.minX || x > box.maxX || z < box.minZ || z > box.maxZ) return blocks;
        double top = box.maxY;
        // Superb Warfare scans whole blocks from floor(y - down) and keeps tops no higher than y + up.
        if (top > y + up + 1e-6 || top < Math.floor(y - down)) return blocks;
        return blocks != null && blocks >= top ? blocks : Double.valueOf(top);
    }

    // ---------------------------------------------------------------- ticking

    @Override
    public void tick()
    {
        super.tick();
        CarTrainRouteR66 route = route();
        if (route == null)
        {
            if (!this.level().isClientSide && !this.warnedNoRoute)
            {
                this.warnedNoRoute = true;
                ProjectSeele.LOGGER.warn("R66 CAR TRAIN platform {} has no route in {}; it stays where it is", this.getUUID(), this.level().dimension().location());
            }
            return;
        }
        if (this.level().isClientSide) clientTick(route);
        else serverTick((ServerLevel) this.level(), route);
    }

    private void clientTick(CarTrainRouteR66 route)
    {
        int st = this.entityData.get(DATA_STATE);
        double from = this.entityData.get(DATA_FROM), to = this.entityData.get(DATA_TO);
        double now;
        if (st == MOVING)
        {
            int server = this.entityData.get(DATA_ELAPSED);
            // The client keeps its own clock so packet jitter never shows; it only leans towards the server's count.
            if (this.clientElapsed < 0 || Math.abs(this.clientElapsed + 1 - server) > 8) this.clientElapsed = server;
            else this.clientElapsed += 1 + Mth.clamp((server - (this.clientElapsed + 1)) * 0.05, -0.25, 0.25);
            now = from + Math.signum(to - from) * CarTrainRouteR66.Motion.distanceAt(this.clientElapsed / 20.0, Math.abs(to - from), route.speed(), RAMP_SECONDS);
        }
        else
        {
            this.clientElapsed = -1;
            now = st == WARNING ? from : to;
        }
        this.prevS = Double.isNaN(this.s) ? now : this.s;
        this.s = now;
        applyPose(route);
        if (Double.isNaN(this.prevS)) this.prevS = this.s;
        if (clientDeck.get() != this) clientDeck = new WeakReference<>(this);
    }

    private void serverTick(ServerLevel level, CarTrainRouteR66 route)
    {
        if (!CarTrainR66.adopt(level, this))
        {
            ProjectSeele.LOGGER.warn("R66 CAR TRAIN second platform {} removed; the route has one", this.getUUID());
            releaseAll();
            this.discard();
            return;
        }
        if (Double.isNaN(this.fromS) || Double.isNaN(this.toS))
        {
            // A summoned platform: park it at the nearer station.
            var a = route.pose(route.station(0).s());
            var b = route.pose(route.station(1).s());
            int nearer = this.distanceToSqr(a.x(), a.y(), a.z()) <= this.distanceToSqr(b.x(), b.y(), b.z()) ? 0 : 1;
            placeAtStation(route, nearer);
        }
        if (serverDeck.get() != this) serverDeck = new WeakReference<>(this);
        this.fromS = Mth.clamp(this.fromS, 0, route.length());
        this.toS = Mth.clamp(this.toS, 0, route.length());
        this.prevS = Double.isNaN(this.s) ? tripS(route) : this.s;
        pollButtons(level, route);
        switch (this.state)
        {
            case WARNING ->
            {
                this.elapsed++;
                if (this.elapsed >= WARNING_TICKS) depart(level, route);
            }
            case MOVING ->
            {
                this.elapsed++;
                boardLate(level, route);
            }
            default ->
            {
            }
        }
        this.s = tripS(route);
        applyPose(route);
        if (this.state == MOVING)
        {
            carryRefusers(level);
            if (this.elapsed >= CarTrainRouteR66.Motion.durationTicks(Math.abs(this.toS - this.fromS), route.speed(), RAMP_SECONDS)) arrive(level, route);
        }
        syncTrip();
        CarTrainR66.report(level, this);
    }

    private double tripS(CarTrainRouteR66 route)
    {
        if (this.state != MOVING) return this.state == WARNING ? this.fromS : this.toS;
        double distance = Math.abs(this.toS - this.fromS);
        return this.fromS + Math.signum(this.toS - this.fromS) * CarTrainRouteR66.Motion.distanceAt(this.elapsed / 20.0, distance, route.speed(), RAMP_SECONDS);
    }

    private void syncTrip()
    {
        this.entityData.set(DATA_STATE, this.state);
        this.entityData.set(DATA_FROM, (float) this.fromS);
        this.entityData.set(DATA_TO, (float) this.toS);
        this.entityData.set(DATA_ELAPSED, this.elapsed);
    }

    private void pollButtons(ServerLevel level, CarTrainRouteR66 route)
    {
        for (int i = 0; i < 2; i++)
        {
            var st = route.station(i);
            BlockPos at = new BlockPos(st.buttonX(), st.buttonY(), st.buttonZ());
            // Never load a chunk to read a button; once its chunk is back the first reading only primes the edge.
            if (!level.isLoaded(at))
            {
                this.buttons[i].forget();
                continue;
            }
            BlockState block = level.getBlockState(at);
            boolean powered = block.getBlock() instanceof ButtonBlock && block.getValue(ButtonBlock.POWERED);
            if (this.buttons[i].update(powered)) press(level, route, i, "button");
        }
    }

    /** A station button or `/seele cartrain go`: returns what happened, for the command's reply. */
    public CarTrainRouteR66.Order press(ServerLevel level, CarTrainRouteR66 route, int station, String source)
    {
        int at = this.state == IDLE ? route.stationAt(this.s, 0.05) : -1;
        var order = CarTrainRouteR66.onPress(this.state == IDLE, at, station);
        int target = CarTrainRouteR66.target(order, at, station);
        ProjectSeele.LOGGER.info("R66 CAR TRAIN {} at {} station: {} (deck at s={} station {}, state {})", source,
                route.station(station).name(), order, String.format("%.2f", this.s), at, this.state);
        if (order == CarTrainRouteR66.Order.IGNORE) return order;
        // Called from the far station it still warns the people at its own: anyone on the deck rides along.
        this.toS = route.station(target).s();
        this.fromS = this.s;
        this.state = WARNING;
        this.elapsed = 0;
        sound(level, "pa_door_close");
        String key = order == CarTrainRouteR66.Order.DEPART ? "message.projectseele.cartrain.departing" : "message.projectseele.cartrain.called";
        tell(level, Component.translatable(key, Component.translatable("message.projectseele.cartrain.station." + route.station(target).name())), station, route);
        syncTrip();
        return order;
    }

    // ---------------------------------------------------------------- riding

    private boolean candidate(Entity e, CarTrainRouteR66.Pose p)
    {
        if (e == this || !e.isAlive() || e.isPassenger() || e.isSpectator() || this.carried.contains(e.getUUID())) return false;
        if (e instanceof Projectile || e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof HangingEntity || e instanceof AreaEffectCloud
                || e instanceof Marker || e instanceof LightningBolt || e instanceof CarTrainPlatformEntityR66 || e instanceof net.minecraftforge.entity.PartEntity<?>)
            return false;
        if (e.getBbWidth() > Math.max(this.deckWidth, this.deckLength)) return false;
        double lateral = p.lateralOf(e.getX(), e.getZ()), along = p.alongOf(e.getX(), e.getZ());
        if (Math.abs(lateral) > this.deckWidth / 2 + 0.25 || Math.abs(along) > this.deckLength / 2 + 0.25) return false;
        double feet = e.getBoundingBox().minY - p.y();
        return feet >= -0.75 && feet <= 1.5;
    }

    private Seat capture(Entity e, CarTrainRouteR66.Pose p)
    {
        double halfW = Math.max(0, this.deckWidth / 2 - e.getBbWidth() / 2), halfL = Math.max(0, this.deckLength / 2 - e.getBbWidth() / 2);
        double lateral = Mth.clamp(p.lateralOf(e.getX(), e.getZ()), -halfW, halfW);
        double along = Mth.clamp(p.alongOf(e.getX(), e.getZ()), -halfL, halfL);
        double up = Mth.clamp(e.getY() - p.y(), 0, 0.25);
        return new Seat(lateral, up, along, Mth.wrapDegrees(e.getYRot() - p.yaw()));
    }

    private void board(Entity e, CarTrainRouteR66.Pose p, boolean late)
    {
        Seat seat = capture(e, p);
        this.seats.put(e.getUUID(), seat);
        boolean riding;
        try
        {
            riding = e.startRiding(this, true);
        }
        catch (RuntimeException refused)
        {
            ProjectSeele.LOGGER.warn("R66 CAR TRAIN startRiding threw for {}", e, refused);
            riding = false;
        }
        String what = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + " " + e.getUUID();
        if (riding)
            ProjectSeele.LOGGER.info("R66 CAR TRAIN {}carrying {} as a passenger at lateral {} along {}", late ? "late " : "", what,
                    String.format("%.2f", seat.lateral()), String.format("%.2f", seat.along()));
        else
        {
            this.carried.add(e.getUUID());
            ProjectSeele.LOGGER.info("R66 CAR TRAIN {}carrying {} by position each tick (startRiding refused)", late ? "late " : "", what);
        }
    }

    private void depart(ServerLevel level, CarTrainRouteR66 route)
    {
        var p = route.pose(this.s);
        List<Entity> aboard = level.getEntities(this, deckSpace(p), e -> candidate(e, p));
        for (Entity e : aboard) board(e, p, false);
        this.state = MOVING;
        this.elapsed = 0;
        syncSeats();
        sound(level, "facility_rail_motion");
        for (Entity rider : this.getIndirectPassengers())
            if (rider instanceof ServerPlayer player) player.displayClientMessage(Component.translatable("message.projectseele.cartrain.riding"), true);
        ProjectSeele.LOGGER.info("R66 CAR TRAIN departs s {} -> {} with {} passengers and {} carried by position", String.format("%.2f", this.fromS),
                String.format("%.2f", this.toS), this.getPassengers().size(), this.carried.size());
    }

    /** Whoever lands on the deck while it runs (a driver stepping out of a vehicle, someone jumping on) rides too. */
    private void boardLate(ServerLevel level, CarTrainRouteR66 route)
    {
        if (this.pose == null) return;
        var p = this.pose;
        List<Entity> found = level.getEntities(this, deckSpace(p), e -> candidate(e, p));
        if (found.isEmpty()) return;
        for (Entity e : found) board(e, p, true);
        syncSeats();
    }

    private AABB deckSpace(CarTrainRouteR66.Pose p)
    {
        double r = Math.hypot(this.deckWidth, this.deckLength) / 2 + 0.5;
        return new AABB(p.x() - r, p.y() - 1.0, p.z() - r, p.x() + r, p.y() + 2.0, p.z() + r);
    }

    private void carryRefusers(ServerLevel level)
    {
        if (this.carried.isEmpty() || this.pose == null) return;
        var it = this.carried.iterator();
        while (it.hasNext())
        {
            UUID id = it.next();
            Entity e = level.getEntity(id);
            Seat seat = this.seats.get(id);
            if (e == null || e.isRemoved() || seat == null || e.isPassenger())
            {
                it.remove();
                continue;
            }
            Vec3 at = seatPosition(seat, this.pose);
            if (e instanceof ServerPlayer player)
                player.connection.teleport(at.x, at.y, at.z, 0, 0, EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
            else
            {
                e.setPos(at.x, at.y, at.z);
                turn(e, this.pose.yaw() + seat.yaw());
            }
            e.setDeltaMovement(this.velocity);
            e.hasImpulse = true;
            e.resetFallDistance();
            e.setOnGround(true);
            // A driven vehicle moves on its driver's client; tell that client where it now is.
            if (e.getControllingPassenger() instanceof ServerPlayer driver) driver.connection.send(new ClientboundMoveVehiclePacket(e));
        }
    }

    private void arrive(ServerLevel level, CarTrainRouteR66 route)
    {
        this.fromS = this.toS;
        this.s = this.toS;
        this.state = IDLE;
        this.elapsed = 0;
        applyPose(route);
        this.velocity = Vec3.ZERO;
        int riders = this.getPassengers().size(), positioned = this.carried.size();
        for (UUID id : this.carried)
        {
            Entity e = level.getEntity(id);
            Seat seat = this.seats.get(id);
            if (e == null || seat == null) continue;
            Vec3 at = seatPosition(seat, this.pose);
            if (e instanceof ServerPlayer player) player.connection.teleport(at.x, at.y, at.z, 0, 0, EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
            else e.setPos(at.x, at.y, at.z);
            e.setDeltaMovement(Vec3.ZERO);
            if (e.getControllingPassenger() instanceof ServerPlayer driver) driver.connection.send(new ClientboundMoveVehiclePacket(e));
        }
        this.carried.clear();
        releaseAll();
        this.seats.clear();
        syncSeats();
        sound(level, "facility_lock");
        int station = route.stationAt(this.s, 0.05);
        if (station >= 0)
            tell(level, Component.translatable("message.projectseele.cartrain.arrived",
                    Component.translatable("message.projectseele.cartrain.station." + route.station(station).name())), station, route);
        ProjectSeele.LOGGER.info("R66 CAR TRAIN arrived at s {} (station {}); let off {} passengers and {} carried by position", String.format("%.2f", this.s),
                station, riders, positioned);
    }

    /** Lets every passenger off where it stands on the deck. */
    public void releaseAll()
    {
        for (Entity e : new ArrayList<>(this.getPassengers())) release(e);
        this.carried.clear();
    }

    /**
     * Lets one rider off past the moving-deck lock: a passenger of the deck at its place on the deck, a rider of a
     * vehicle on the deck out of that vehicle (wherever the vehicle puts it).
     */
    public void release(Entity e)
    {
        if (e.getVehicle() != this)
        {
            this.releasing = true;
            try
            {
                e.stopRiding();
            }
            finally
            {
                this.releasing = false;
            }
            return;
        }
        Seat seat = this.seats.get(e.getUUID());
        Vec3 at = seat == null || this.pose == null ? null : seatPosition(seat, this.pose);
        this.releasing = true;
        try
        {
            e.stopRiding();
        }
        finally
        {
            this.releasing = false;
        }
        // Living riders are put down by getDismountLocationForPassenger; a vehicle stays where it was last placed.
        if (at != null && !(e instanceof LivingEntity) && !e.isPassenger()) e.setPos(at.x, at.y, at.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.resetFallDistance();
        this.seats.remove(e.getUUID());
    }

    /**
     * A player logging out: vanilla would otherwise save the whole deck into their file as their vehicle. They are
     * let off (or out of their vehicle) and saved at their place on the deck at the station it is heading for.
     */
    public void releaseForLogout(ServerPlayer player)
    {
        var route = route();
        if (route == null || this.pose == null)
        {
            if (player.getVehicle() == this) release(player);
            return;
        }
        var destination = route.pose(this.state == IDLE ? this.s : this.toS);
        Entity aboard = player;
        while (aboard.getVehicle() != null && aboard.getVehicle() != this) aboard = aboard.getVehicle();
        Seat seat = this.seats.get(aboard.getUUID());
        if (seat == null) seat = new Seat(0, 0, 0, 0);
        if (aboard == player)
        {
            release(player);
            Vec3 at = seatPosition(seat, destination);
            player.setPos(at.x, at.y + 0.01, at.z);
            ProjectSeele.LOGGER.info("R66 CAR TRAIN {} logged out aboard; saved on the deck at the destination {}", player.getGameProfile().getName(), at);
            return;
        }
        release(player);
        if (player.getRootVehicle() == this)
        {
            // The vehicle kept its driver: the vehicle leaves the deck instead and is saved with them at the destination.
            release(aboard);
            Vec3 at = seatPosition(seat, destination);
            aboard.setPos(at.x, at.y, at.z);
            ProjectSeele.LOGGER.info("R66 CAR TRAIN {} logged out in {}; the vehicle left the deck at the destination {}", player.getGameProfile().getName(), aboard, at);
            return;
        }
        // Out of a vehicle: beside it at the deck edge on the same side, not inside it.
        double lateral = Math.copySign(Math.max(0, this.deckWidth / 2 - 0.5), seat.lateral() == 0 ? 1 : seat.lateral());
        Vec3 at = seatPosition(new Seat(lateral, 0, seat.along(), 0), destination);
        player.setPos(at.x, at.y + 0.01, at.z);
        ProjectSeele.LOGGER.info("R66 CAR TRAIN {} logged out in a vehicle aboard; saved beside it at the destination {}", player.getGameProfile().getName(), at);
    }

    /**
     * True when this rider (of the deck, or of a vehicle on it) may not leave now: the deck is running and the rider
     * is neither gone nor a spectator. Leaving a vehicle mid-run is locked too, since the vehicle sets the rider down
     * wherever it likes, which can be off the deck edge.
     */
    public boolean dismountLocked(Entity passenger)
    {
        return !this.releasing && !this.isRemoved() && this.state == MOVING && passenger.isAlive() && !passenger.isRemoved() && !passenger.isSpectator();
    }

    private Vec3 seatPosition(Seat seat, CarTrainRouteR66.Pose p)
    {
        return new Vec3(p.worldX(seat.lateral(), seat.along()), p.y() + seat.up(), p.worldZ(seat.lateral(), seat.along()));
    }

    private Seat seatOf(Entity passenger)
    {
        Seat seat = this.seats.get(passenger.getUUID());
        if (seat == null && this.pose != null)
        {
            // A rider the trip did not board (a remount after loading, /ride, or a client before the seat list arrives).
            seat = capture(passenger, this.pose);
            this.seats.put(passenger.getUUID(), seat);
        }
        return seat;
    }

    private void syncSeats()
    {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (var entry : this.seats.entrySet()) list.add(writeSeat(entry.getKey(), entry.getValue(), this.carried.contains(entry.getKey())));
        tag.put("Seats", list);
        this.entityData.set(DATA_SEATS, tag);
    }

    private static CompoundTag writeSeat(UUID id, Seat seat, boolean byPosition)
    {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putDouble("Lateral", seat.lateral());
        t.putDouble("Up", seat.up());
        t.putDouble("Along", seat.along());
        t.putFloat("Yaw", seat.yaw());
        t.putBoolean("ByPosition", byPosition);
        return t;
    }

    private void readSeats(CompoundTag tag, boolean withCarried)
    {
        this.seats.clear();
        if (withCarried) this.carried.clear();
        for (Tag raw : tag.getList("Seats", Tag.TAG_COMPOUND))
        {
            CompoundTag t = (CompoundTag) raw;
            if (!t.hasUUID("Id")) continue;
            UUID id = t.getUUID("Id");
            this.seats.put(id, new Seat(t.getDouble("Lateral"), t.getDouble("Up"), t.getDouble("Along"), t.getFloat("Yaw")));
            if (withCarried && t.getBoolean("ByPosition")) this.carried.add(id);
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key)
    {
        super.onSyncedDataUpdated(key);
        if (this.level().isClientSide && DATA_SEATS.equals(key)) readSeats(this.entityData.get(DATA_SEATS), false);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move)
    {
        if (!this.hasPassenger(passenger) || this.pose == null) return;
        Seat seat = seatOf(passenger);
        if (seat == null) return;
        Vec3 at = seatPosition(seat, this.pose);
        move.accept(passenger, at.x, at.y, at.z);
        if (!(passenger instanceof Player))
        {
            float yaw = turn(passenger, this.pose.yaw() + seat.yaw());
            if (passenger instanceof LivingEntity living)
            {
                living.setYBodyRot(yaw);
                living.setYHeadRot(yaw);
            }
        }
        passenger.resetFallDistance();
    }

    /**
     * Owner 12-09: a Superb Warfare pickup spun wildly on the deck. Its yaw was set unwrapped here (say -237) while
     * the server's rotation packets bring it wrapped (123), and its renderer turned it the long way between the two
     * every frame. The yaw is wrapped, and the previous yaw moved to the same turn, so the picture takes the short way.
     */
    private static float turn(Entity e, float yaw)
    {
        float wrapped = Mth.wrapDegrees(yaw);
        e.setYRot(wrapped);
        e.yRotO = wrapped - Mth.wrapDegrees(wrapped - e.yRotO);
        return wrapped;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger)
    {
        Seat seat = this.seats.get(passenger.getUUID());
        if (seat == null || this.pose == null) return passenger.position();
        Vec3 at = seatPosition(seat, this.pose);
        return new Vec3(at.x, at.y + 0.01, at.z);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger)
    {
        // Boarding always forces; nothing mounts the deck by right click.
        return false;
    }

    @Override
    public boolean shouldRiderSit()
    {
        return false;
    }

    @Override
    public LivingEntity getControllingPassenger()
    {
        return null;
    }

    // ---------------------------------------------------------------- client position

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport)
    {
        // With the route the client places the deck itself; server position packets would only fight it.
        if (this.level().isClientSide && route() != null && !Double.isNaN(this.s)) return;
        super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
    }

    @Override
    public void lerpMotion(double x, double y, double z)
    {
    }

    // ---------------------------------------------------------------- inert machinery

    @Override
    protected boolean updateInWaterStateAndDoFluidPushing()
    {
        this.wasTouchingWater = false;
        return false;
    }

    @Override
    public boolean canBeCollidedWith()
    {
        // People and cars stand and drive on the deck at the stations.
        return true;
    }

    @Override
    public boolean isPickable()
    {
        return false;
    }

    @Override
    public boolean isPushable()
    {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount)
    {
        return false;
    }

    @Override
    public boolean isAttackable()
    {
        return false;
    }

    @Override
    public boolean ignoreExplosion()
    {
        return true;
    }

    @Override
    public boolean canChangeDimensions()
    {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction()
    {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean displayFireAnimation()
    {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance)
    {
        double range = 512 * getViewScale();
        return distance < range * range;
    }

    // ---------------------------------------------------------------- sound and text

    private void sound(ServerLevel level, String name)
    {
        var event = ModSounds.FACILITY.get(name);
        if (event == null) return;
        SoundEvent sound = event.get();
        level.playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    /** Action-bar text to the people on or near the deck and at the station whose button was pressed. */
    private void tell(ServerLevel level, Component text, int station, CarTrainRouteR66 route)
    {
        var st = route.station(station);
        Vec3 button = new Vec3(st.buttonX() + 0.5, st.buttonY() + 0.5, st.buttonZ() + 0.5);
        for (ServerPlayer player : level.players())
            if (player.distanceToSqr(this) < 32 * 32 || player.distanceToSqr(button) < 24 * 24 || player.getRootVehicle() == this)
                player.displayClientMessage(text, true);
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void readAdditionalSaveData(CompoundTag tag)
    {
        this.state = Mth.clamp(tag.getInt("TripState"), IDLE, MOVING);
        this.fromS = tag.contains("FromS") ? tag.getDouble("FromS") : Double.NaN;
        this.toS = tag.contains("ToS") ? tag.getDouble("ToS") : Double.NaN;
        this.elapsed = Math.max(0, tag.getInt("Elapsed"));
        this.s = tag.contains("S") ? tag.getDouble("S") : Double.NaN;
        this.prevS = this.s;
        readSeats(tag, true);
        syncTrip();
        syncSeats();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag)
    {
        tag.putInt("TripState", this.state);
        if (!Double.isNaN(this.fromS)) tag.putDouble("FromS", this.fromS);
        if (!Double.isNaN(this.toS)) tag.putDouble("ToS", this.toS);
        tag.putInt("Elapsed", this.elapsed);
        if (!Double.isNaN(this.s)) tag.putDouble("S", this.s);
        ListTag list = new ListTag();
        for (var entry : this.seats.entrySet()) list.add(writeSeat(entry.getKey(), entry.getValue(), this.carried.contains(entry.getKey())));
        tag.put("Seats", list);
    }
}
