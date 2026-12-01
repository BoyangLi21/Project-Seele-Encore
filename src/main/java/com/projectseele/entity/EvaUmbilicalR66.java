package com.projectseele.entity;

import static com.projectseele.entity.UmbilicalRulesR66.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.network.ClientboundUmbilicalTrailR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.world.UmbilicalPylonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * R66 umbilical cable of one Unit (audit UMBILICAL_AUDIT_R66, phase A). One cable a socket. The pilot plugs into
 * the nearest free socket in reach and sight with a tap of the plug key and jettisons it by holding the key; the
 * launch exit and mission stations plug an arriving Unit in by themselves; an NPC pilot plugs in as a player would.
 * The cable lies along the path the Unit walked ({@link UmbilicalTrailR66}) and pulls out past its length. It is cut
 * by one heavy hit, a hit near the plug from behind, an Angel attack across its path or the loss of its socket, and
 * after a cut or a jettison any free socket takes it again: by the key, or by itself once the Unit has walked up to one
 * for 1 s ({@link AutoPlug}). No chunk is kept loaded for it: a socket in an unloaded chunk counts as there, as the
 * cable physically is.
 */
public final class EvaUmbilicalR66
{
    private static final int HINT_RANGE = 512, HINT_PERIOD = 40;
    /**
     * The server's plugged cables (phase F), so an Angel's attack tests a handful of cables rather than the level's
     * entities. Weak: a Unit unloaded with its chunk drops out on its own, and {@link #plugged} skips removed ones.
     */
    private static final Set<EvaUmbilicalR66> PLUGGED = Collections.newSetFromMap(new WeakHashMap<>());

    private final EvaUnit01Entity eva;
    private final UmbilicalTrailR66 trail = new UmbilicalTrailR66();
    private final DrainWindow window = new DrainWindow();
    private final AutoPlug autoPlug = new AutoPlug();
    private byte autoKind = KIND_SOCKET;
    /** What the log last said keeps the automatic plug out, and when; written again only when it changes. */
    private String autoReason = "";
    private long autoReasonAt = Long.MIN_VALUE;
    private final double[] cutAt = new double[3];
    private long cutGroundTick = Long.MIN_VALUE;
    @Nullable
    private Vec3 cutGround;
    private byte kind = KIND_SOCKET;
    private String dimension = "";
    private boolean warnArmed = true, migratedCheck, launchArmed;
    private int launchWindow, hintCooldown, pilotCooldown, sentRevision = -1;
    @Nullable
    private ServerLevel groundLevel;
    @Nullable
    private UmbilicalTrailR66.Ground groundReader;

    EvaUmbilicalR66(EvaUnit01Entity eva)
    {
        this.eva = eva;
    }

    // ----- configuration -----

    static int cableLength() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.UMBILICAL_CABLE_LENGTH.get() : CABLE_LENGTH; }
    static int plugReach() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.UMBILICAL_PLUG_REACH.get() : PLUG_REACH; }
    static int rechargeSeconds() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.EVA_POWER_RECHARGE_SECONDS.get() : RECHARGE_SECONDS; }
    private static double severHit() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.UMBILICAL_SEVER_HIT_FRACTION.get() : SEVER_HIT; }
    private static double severRearHit() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.UMBILICAL_SEVER_REAR_HIT_FRACTION.get() : SEVER_REAR_HIT; }
    static int fullCombatDrain() { return SeeleConfig.COMMON_SPEC.isLoaded() ? SeeleConfig.EVA_POWER_FULL_COMBAT_DRAIN.get() : FULL_COMBAT_DRAIN; }
    static boolean autoPlugEnabled() { return !SeeleConfig.COMMON_SPEC.isLoaded() || SeeleConfig.UMBILICAL_AUTO_PLUG.get(); }
    static double autoReach() { return autoPlugReach(plugReach()); }

    // ----- synchronized readings -----

    public byte state() { return eva.getEntityData().get(EvaUnit01Entity.DATA_UMBILICAL_STATE_R66); }

    /** The socket the cable is in, or null. */
    @Nullable
    public BlockPos socket()
    {
        return state() == CONNECTED ? eva.getEntityData().get(EvaUnit01Entity.DATA_UMBILICAL_SOCKET_R66).orElse(null) : null;
    }

    /** While unplugged and piloted: the nearest free socket the server knows, for the cockpit's arrow. */
    @Nullable
    public BlockPos nearestSocketHint() { return eva.getEntityData().get(EvaUnit01Entity.DATA_UMBILICAL_HINT_R66).orElse(null); }

    /** The cable paid out, as a share of its length (1 = the plug pulls out). */
    public float cableUsed() { return eva.getEntityData().get(EvaUnit01Entity.DATA_CABLE_USED_R66) / 1000F; }

    /** Energy a tick, averaged over the last three seconds. */
    public float drainPerTick() { return eva.getEntityData().get(EvaUnit01Entity.DATA_POWER_DRAIN_R66) / (float) DRAIN_WINDOW; }

    private void set(byte state, @Nullable BlockPos socket)
    {
        eva.getEntityData().set(EvaUnit01Entity.DATA_UMBILICAL_STATE_R66, state);
        eva.getEntityData().set(EvaUnit01Entity.DATA_UMBILICAL_SOCKET_R66, Optional.ofNullable(socket == null ? null : socket.immutable()));
        if (state != CONNECTED) eva.getEntityData().set(EvaUnit01Entity.DATA_CABLE_USED_R66, 0);
        if (!eva.level().isClientSide)
        {
            if (state == CONNECTED) PLUGGED.add(this);
            else PLUGGED.remove(this);
        }
    }

    // ----- plugging in and out -----

    private static Vec3 socketGround(BlockPos socket) { return new Vec3(socket.getX() + .5, socket.getY(), socket.getZ() + .5); }

    /** The ground under the plug on the Unit's back: where the cable reaches the ground. */
    private Vec3 plugGround(ServerLevel level)
    {
        Vec3 rear = eva.getRearDirection().scale(eva.powerSocketRearOffset());
        double x = eva.getX() + rear.x, z = eva.getZ() + rear.z;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        return new Vec3(x, Math.min(eva.getY(), top), z);
    }

    /** Heightmap reads that never load a chunk: a column in an unloaded chunk is unknown, so the cable holds there. */
    private UmbilicalTrailR66.Ground ground(ServerLevel level)
    {
        if (groundLevel != level || groundReader == null)
        {
            groundLevel = level;
            groundReader = (x, z) ->
            {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                return chunk == null ? Double.NaN : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
            };
        }
        return groundReader;
    }

    // ----- what the clients draw (ClientboundUmbilicalTrailR66) -----

    /** Sends the cable's path as it lies now to everyone who sees the Unit, or to one player only. */
    private void sendTrail(@Nullable ServerPlayer only)
    {
        BlockPos socket = socket();
        if (socket == null) return;
        if (only == null) sentRevision = trail.revision();
        send(new ClientboundUmbilicalTrailR66(eva.getId(), ClientboundUmbilicalTrailR66.LIVE, socket, trail.pack(), null), only);
    }

    /** The cable left the Unit: clients keep it lying where it was, falling and fading, sparking where it was cut. */
    private void sendDead(BlockPos socket, @Nullable Vec3 cut)
    {
        int[] at = null;
        if (cut != null)
        {
            Vec3 start = socketGround(socket);
            at = new int[] {(int) Math.round((cut.x - start.x) * 2), (int) Math.round((cut.y - start.y) * 2),
                    (int) Math.round((cut.z - start.z) * 2)};
        }
        send(new ClientboundUmbilicalTrailR66(eva.getId(), cut != null ? ClientboundUmbilicalTrailR66.CUT : ClientboundUmbilicalTrailR66.PURGED,
                socket, trail.pack(), at), null);
        sentRevision = -1;
    }

    private void send(ClientboundUmbilicalTrailR66 packet, @Nullable ServerPlayer only)
    {
        if (only != null) SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> only), packet);
        else SeeleNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> eva), packet);
    }

    /** A player starts seeing the Unit: it is told where the cable lies. */
    void seenBy(ServerPlayer player)
    {
        if (state() == CONNECTED) sendTrail(player);
    }

    private boolean plug(ServerLevel level, BlockPos socket, byte kind, boolean announce)
    {
        if (!UmbilicalPylonBlockEntity.claim(level, socket, eva.getUUID())) return false;
        boolean wasInternal = state() != NONE || eva.getPowerTicks() < eva.getPowerCapacityTicks() * 9 / 10;
        this.kind = kind;
        this.dimension = level.dimension().location().toString();
        Vec3 start = socketGround(socket);
        trail.reset(start.x, start.y, start.z);
        warnArmed = true;
        migratedCheck = false;
        launchWindow = 0;
        set(CONNECTED, socket);
        sendTrail(null);
        eva.getEntityData().set(EvaUnit01Entity.DATA_UMBILICAL_HINT_R66, Optional.empty());
        measure(level);
        eva.playSound(SoundEvents.PISTON_EXTEND, 2.2F, .62F);
        if (announce) tell("msg.projectseele.power_connected");
        onPlugged(wasInternal);
        return true;
    }

    /** @param cut where the cable parted, or null when the plug came off the Unit's back whole */
    private void unplug(ServerLevel level, byte next, @Nullable Vec3 cut)
    {
        BlockPos socket = socket();
        UmbilicalPylonBlockEntity.release(level, socket, eva.getUUID());
        if (socket != null) sendDead(socket, cut);
        set(next, null);
    }

    /** Silently takes the cable out: transport, the cage, berserk or a reset. Nothing is said; the cable drops. */
    void release(byte next)
    {
        if (eva.level() instanceof ServerLevel level && state() == CONNECTED) unplug(level, next, null);
        else if (state() != next) set(next, null);
        migratedCheck = false;
    }

    /** The plug is jettisoned or pulled out: internal power, and any free socket takes it again. */
    private void purge(ServerLevel level, String key)
    {
        unplug(level, PURGED, null);
        eva.playSound(SoundEvents.PISTON_CONTRACT, 2.6F, .55F);
        tell(key);
        onPurged();
    }

    /** The cable is cut: sparks where it parted. */
    void cut(ServerLevel level, Vec3 at, String key)
    {
        if (state() != CONNECTED) return;
        unplug(level, CUT, at);
        tell(key);
        eva.playSound(SoundEvents.LIGHTNING_BOLT_IMPACT, 2.8F, 1.35F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 28, 1.2D, 1.4D, 1.2D, .16D);
        onCut();
    }

    private void tell(String key, Object... arguments)
    {
        if (eva.getControllingPassenger() instanceof ServerPlayer pilot)
            pilot.displayClientMessage(Component.translatable(key, arguments), true);
    }

    // ----- combat radio (CombatVoiceR66) -----

    private void onPlugged(boolean wasInternal) { if (wasInternal) com.projectseele.world.CombatVoiceR66.powerRestored(eva); }
    private void onPurged() { com.projectseele.world.CombatVoiceR66.cablePurged(eva); }
    private void onCut() { com.projectseele.world.CombatVoiceR66.cableCut(eva); }
    private void onLimitWarning() { com.projectseele.world.CombatVoiceR66.cableLimit(eva); }

    // ----- the pilot's key -----

    /** Whether the cable may be plugged or jettisoned now: piloted, released by every mechanism, not berserk. */
    private boolean operable()
    {
        return eva.isEntryPlugInserted() && eva.getPilotEntity() != null && !eva.isExperimentalUnit() && !eva.isBerserk()
                && !EvaAirTransportR31.active(eva) && !eva.isNervLogisticsLocked() && !eva.isLaunchSequenceActive()
                && !eva.isCarrierPowerConnected() && !EvaShutdownR30.wreck(eva) && !EvaBayRepairR33.active(eva);
    }

    /** The plug key from the pilot: 0 a tap (plug in), 1 held (jettison). Plugging in also works out of power. */
    public void request(ServerPlayer pilot, int action)
    {
        if (!(eva.level() instanceof ServerLevel level)) return;
        if (!operable())
        {
            pilot.displayClientMessage(Component.translatable("msg.projectseele.umbilical.unavailable"), true);
            return;
        }
        if (action == 1)
        {
            if (state() == CONNECTED)
            {
                purge(level, "msg.projectseele.umbilical.purged");
                // A jettison on purpose is the pilot's: the automatic plug keeps off for 30 s.
                autoPlug.keyPurge(level.getGameTime());
            }
            return;
        }
        if (state() == CONNECTED)
        {
            pilot.displayClientMessage(Component.translatable("msg.projectseele.umbilical.already",
                    Component.keybind("key.projectseele.umbilical")), true);
            return;
        }
        if (plugNearest(level, true)) return;
        BlockPos near = nearestFreeAnywhere(level, HINT_RANGE);
        if (near == null) pilot.displayClientMessage(Component.translatable("msg.projectseele.umbilical.none_known"), true);
        else pilot.displayClientMessage(Component.translatable("msg.projectseele.umbilical.none_in_reach", plugReach(),
                String.format(java.util.Locale.ROOT, "%03d", bearing(eva.getX(), eva.getZ(), near.getX() + .5, near.getZ() + .5)),
                Mth.floor(Math.sqrt(eva.distanceToSqr(Vec3.atCenterOf(near))))), true);
    }

    /** A station socket of the Unit's own mission first, then the nearest free socket in reach that the Unit can see. */
    private boolean plugNearest(ServerLevel level, boolean announce)
    {
        BlockPos station = stationSocket(level, com.projectseele.world.TvYashimaDirectorR50.stationSocketsR66(eva));
        if (station != null) return plug(level, station, KIND_STATION, announce);
        BlockPos socket = socketInSight(level, plugReach());
        return socket != null && plug(level, socket, KIND_SOCKET, announce);
    }

    /**
     * What the automatic plug would take now, without plugging (its kind left in {@link #autoKind}): what the key
     * would, but as far as the launch exit reaches ({@link UmbilicalRulesR66#autoPlugReach}), and not at a mission
     * station whose own rule keeps this Unit off its sockets for now (Unit-01 at Yashima until it takes the gun).
     * Null for none.
     */
    @Nullable
    private BlockPos autoChoice(ServerLevel level)
    {
        List<BlockPos> stations = com.projectseele.world.TvYashimaDirectorR50.stationSocketsR66(eva);
        if (!stations.isEmpty() && !com.projectseele.world.TvYashimaDirectorR50.stationAutoPlugR66(eva)) return null;
        BlockPos station = stationSocket(level, stations);
        autoKind = station != null ? KIND_STATION : KIND_SOCKET;
        return station != null ? station : socketInSight(level, autoReach());
    }

    /** The nearest free socket within {@code reach} blocks of the Unit's centre, horizontally, that its chest can see. */
    @Nullable
    private BlockPos socketInSight(ServerLevel level, double reach)
    {
        Vec3 chest = eva.position().add(0, eva.getBbHeight() * .55, 0);
        return nearestFree(UmbilicalPylonBlockEntity.loaded(level, eva.position(), reach),
                this::horizontal, this::distanceSqr, p -> UmbilicalPylonBlockEntity.freeFor(level, p, eva.getUUID()),
                p -> seen(level, chest, p), reach);
    }

    /**
     * The automatic plug keeps off a Unit that is carried, launching, on the rack, in custody, in the scripted Dogma
     * climb or lance draw, or that its pilot could not plug in by the key either.
     */
    private boolean autoPlugHeld()
    {
        return !operable() || eva.isPassenger() || EvaMechanicalFrameR52.flightCustody(eva)
                || EvaMechanicalFrameR52.ballisticCustodyR52(eva) || EvaGroundReceiverR50.active(eva)
                || EvaDogmaClimbR66.active(eva) || EvaLanceDrawR66.active(eva);
    }

    @Nullable
    private BlockPos stationSocket(ServerLevel level, List<BlockPos> sockets)
    {
        return com.projectseele.world.TvYashimaDirectorR50.stationChoiceR66(sockets,
                p -> UmbilicalPylonBlockEntity.freeFor(level, p, eva.getUUID()), this::distanceSqr);
    }

    private double horizontal(BlockPos socket)
    {
        double dx = socket.getX() + .5 - eva.getX(), dz = socket.getZ() + .5 - eva.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private double distanceSqr(BlockPos socket) { return eva.distanceToSqr(Vec3.atCenterOf(socket)); }

    /** One ray from the chest to the socket; the socket's own block is where it should stop. */
    private boolean seen(ServerLevel level, Vec3 chest, BlockPos socket)
    {
        var hit = level.clip(new ClipContext(chest, Vec3.atCenterOf(socket), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, eva));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(socket);
    }

    @Nullable
    private BlockPos nearestFreeAnywhere(ServerLevel level, int range)
    {
        return UmbilicalPylonBlockEntity.findNearest(level, eva.position(), range, Integer.MIN_VALUE,
                p -> UmbilicalPylonBlockEntity.freeFor(level, p, eva.getUUID()));
    }

    // ----- each tick -----

    /** The launch machinery holds the Unit: once it lets go, the launch exit may plug it in for a short while. */
    void armLaunch() { launchArmed = true; launchWindow = 0; }

    /** Transport custody: neither the launch exit nor anything else plugs in until the Unit is set down. */
    void disarmLaunch() { launchArmed = false; launchWindow = 0; }

    /**
     * Keeps a plugged cable in: the socket still stands, the trail follows the Unit, the length holds. Called every
     * tick the Unit is free to move; false when the cable is not (or no longer) in.
     */
    boolean maintain(ServerLevel level)
    {
        BlockPos socket = socket();
        if (socket == null) return false;
        String here = level.dimension().location().toString();
        if (dimension.isEmpty()) dimension = here;
        if (!dimension.equals(here))
        {
            // The Unit was carried to another dimension with its old link.
            set(NONE, null);
            return false;
        }
        long t = level.getGameTime() + eva.getId();
        if (migratedCheck || t % 10 == 0)
        {
            if (level.hasChunkAt(socket) && !(level.getBlockEntity(socket) instanceof UmbilicalPylonBlockEntity))
            {
                if (migratedCheck) release(NONE);
                else cut(level, Vec3.atCenterOf(socket), "msg.projectseele.umbilical.socket_lost");
                return false;
            }
            // After a load the socket may hold another Unit's cable: this one's link quietly lapses.
            if (!UmbilicalPylonBlockEntity.claim(level, socket, eva.getUUID()))
            {
                set(NONE, null);
                migratedCheck = false;
                return false;
            }
        }
        if (migratedCheck || t % 5 == 0)
        {
            Vec3 at = plugGround(level);
            trail.offer(at.x, at.y, at.z);
            if (t % 10 == 0) trail.pull(at.x, at.y, at.z, ground(level));
            int state = measure(level, at);
            if (migratedCheck)
            {
                // A link restored from an older save that is longer than the cable goes without a word.
                migratedCheck = false;
                if (state == 2)
                {
                    release(NONE);
                    return false;
                }
            }
            if (state == 2)
            {
                purge(level, "msg.projectseele.umbilical.limit_pulled");
                return false;
            }
            if (state == 1 && warnArmed)
            {
                warnArmed = false;
                tell("msg.projectseele.umbilical.limit_warning", Math.round(cableUsed() * 100));
                onLimitWarning();
            }
            else if (state == 0 && cableUsed() < REARM) warnArmed = true;
            // At most twice a second, and only when a point came or went: clients draw the last leg to the Unit themselves.
            if (t % 10 == 0 && trail.revision() != sentRevision) sendTrail(null);
        }
        return true;
    }

    private void measure(ServerLevel level) { measure(level, plugGround(level)); }

    private int measure(ServerLevel level, Vec3 at)
    {
        double length = trail.length(at.x, at.y, at.z);
        int limit = cableLength();
        eva.getEntityData().set(EvaUnit01Entity.DATA_CABLE_USED_R66, permille(length, limit));
        return lengthState(length, limit);
    }

    /**
     * While unplugged: the station, the launch exit or an NPC pilot may plug the Unit in, and the pilot's arrow is
     * kept pointing at the nearest free socket.
     *
     * @param surface the Unit stands in an operating region of the surface (automatic plugging is held to those)
     */
    void unplugged(ServerLevel level, boolean surface)
    {
        if (launchArmed)
        {
            launchArmed = false;
            launchWindow = LAUNCH_WINDOW;
        }
        long t = level.getGameTime() + eva.getId();
        boolean npc = eva.getPilotEntity() instanceof TrainingPilotEntity;
        if (npc && --pilotCooldown <= 0)
        {
            // An NPC pilot does with the key what a player would, once a second.
            pilotCooldown = 20;
            if (plugNearest(level, false)) return;
        }
        if (!npc && state() == NONE && t % 20 == 0 && com.projectseele.world.TvYashimaDirectorR50.stationAutoPlugR66(eva))
        {
            // The station plugs in a Unit that arrives unplugged; a jettison or cut there is the pilot's to undo.
            BlockPos station = stationSocket(level, com.projectseele.world.TvYashimaDirectorR50.stationSocketsR66(eva));
            if (station != null && plug(level, station, KIND_STATION, true)) return;
        }
        if (launchWindow > 0)
        {
            launchWindow--;
            if (surface && state() == NONE && launchWindow % 10 == 0)
            {
                BlockPos exit = nearestFree(UmbilicalPylonBlockEntity.loaded(level, eva.position(), LAUNCH_REACH),
                        this::horizontal, this::distanceSqr,
                        p -> UmbilicalPylonBlockEntity.freeFor(level, p, eva.getUUID())
                                && com.projectseele.world.NervAirTransportRuntimeR52.sameOperatingRegion(level, eva.position(), Vec3.atCenterOf(p)),
                        p -> true, LAUNCH_REACH);
                if (exit != null && plug(level, exit, KIND_SOCKET, true)) return;
            }
        }
        if (autoPlug(level)) return;
        if (eva.getPilotEntity() != null && --hintCooldown <= 0)
        {
            hintCooldown = HINT_PERIOD;
            eva.getEntityData().set(EvaUnit01Entity.DATA_UMBILICAL_HINT_R66, Optional.ofNullable(nearestFreeAnywhere(level, HINT_RANGE)));
        }
        else if (eva.getPilotEntity() == null) eva.getEntityData().set(EvaUnit01Entity.DATA_UMBILICAL_HINT_R66, Optional.empty());
    }

    /**
     * The automatic re-plug (owner 2026-12-01, 12-02): an unplugged Unit, player or NPC piloted, that walks up to a
     * free socket (or stands by one) for 1 s with it in reach and sight plugs itself in. One log line a plug, and one
     * when a socket is in reach but something keeps the plug out ({@link #explainAutoPlug}).
     */
    private boolean autoPlug(ServerLevel level)
    {
        long now = level.getGameTime();
        boolean held = autoPlugHeld();
        byte step = autoPlug.tick(now, autoPlugEnabled(), held, eva.getX(), eva.getY(), eva.getZ(),
                () -> autoChoice(level) != null);
        if (step != AUTO_PLUG)
        {
            if ((now + eva.getId()) % 10 == 0) explainAutoPlug(level, now, held);
            return false;
        }
        int waited = autoPlug.ready();
        byte before = state();
        BlockPos target = autoChoice(level);
        if (target == null || !plug(level, target, autoKind, true))
        {
            autoPlug.failed();
            return false;
        }
        BlockPos socket = socket();
        ProjectSeele.LOGGER.info("R66 cable auto-plugged: unit {} (Unit-0{}, {} pilot) into {} {} after {} ticks ready, was {}",
                eva.getUUID(), eva.getUnitVariant(), eva.getPilotEntity() instanceof TrainingPilotEntity ? "NPC" : "player",
                kind == KIND_STATION ? "station socket" : "socket", socket == null ? "?" : socket.toShortString(), waited,
                before == CUT ? "cut" : before == PURGED ? "purged" : "unplugged");
        autoReason = "";
        return true;
    }

    /**
     * The log's check point for the owner's playtests: while a piloted Unit is unplugged with a free socket within
     * the automatic plug's reach, what keeps the plug out (a hold, the key's 30 s, a run, the station's rule, no
     * sight from the chest), written when it changes and at most every 5 s. Nothing while it only counts its second.
     */
    private void explainAutoPlug(ServerLevel level, long now, boolean held)
    {
        if (eva.getPilotEntity() == null)
        {
            autoReason = "";
            return;
        }
        double reach = autoReach();
        BlockPos near = nearestFree(UmbilicalPylonBlockEntity.loaded(level, eva.position(), reach), this::horizontal, this::distanceSqr,
                p -> UmbilicalPylonBlockEntity.freeFor(level, p, eva.getUUID()), p -> true, reach);
        if (near == null)
        {
            autoReason = "";
            return;
        }
        List<BlockPos> stations = com.projectseele.world.TvYashimaDirectorR50.stationSocketsR66(eva);
        String reason = !autoPlugEnabled() ? "eva_power.autoPlug is false"
                : held ? "held (" + holdReport() + ")"
                : autoPlug.holdLeft(now) > 0 ? "jettisoned with the key, " + (autoPlug.holdLeft(now) + 19) / 20 + " s of the hold left"
                : autoPlug.motion() > AUTO_PLUG_WALK ? "faster than a walk"
                : !stations.isEmpty() && !com.projectseele.world.TvYashimaDirectorR50.stationAutoPlugR66(eva) ? "its mission station keeps it off until it takes the gun"
                : autoChoice(level) == null ? "no free socket in sight from the chest"
                : "";
        if (reason.isEmpty() || reason.equals(autoReason) || autoReasonAt != Long.MIN_VALUE && now - autoReasonAt < 100) return;
        autoReason = reason;
        autoReasonAt = now;
        ProjectSeele.LOGGER.info("R66 cable auto-plug held off: unit {} (Unit-0{}, {} pilot, {}) socket {} at {} blocks (reach {}), speed {} a tick: {}",
                eva.getUUID(), eva.getUnitVariant(), eva.getPilotEntity() instanceof TrainingPilotEntity ? "NPC" : "player",
                state() == CUT ? "cut" : state() == PURGED ? "purged" : "unplugged", near.toShortString(), Math.round(horizontal(near)),
                Math.round(reach), String.format(java.util.Locale.ROOT, "%.2f", autoPlug.motion()), reason);
    }

    /** Which of the automatic plug's holds are on, for the log. */
    private String holdReport()
    {
        List<String> holds = new ArrayList<>();
        if (!eva.isEntryPlugInserted() || eva.getPilotEntity() == null) holds.add("no seated pilot");
        if (eva.isExperimentalUnit()) holds.add("experimental unit");
        if (eva.isBerserk()) holds.add("berserk");
        if (EvaAirTransportR31.active(eva)) holds.add("air transport frame");
        if (eva.isNervLogisticsLocked()) holds.add("logistics lock");
        if (eva.isLaunchSequenceActive()) holds.add("launch");
        if (eva.isCarrierPowerConnected()) holds.add("rack power");
        if (EvaShutdownR30.wreck(eva)) holds.add("wreck");
        if (EvaBayRepairR33.active(eva)) holds.add("bay repair");
        if (eva.isPassenger()) holds.add("carried");
        if (EvaMechanicalFrameR52.flightCustody(eva)) holds.add("flight custody");
        if (EvaMechanicalFrameR52.ballisticCustodyR52(eva)) holds.add("ballistic custody");
        if (EvaGroundReceiverR50.active(eva)) holds.add("ground receiver");
        if (EvaDogmaClimbR66.active(eva)) holds.add("Dogma climb");
        if (EvaLanceDrawR66.active(eva)) holds.add("lance draw");
        return String.join(", ", holds);
    }

    /**
     * Energy this tick's activity costs (and records it for the countdown's three-second average). Frozen while
     * no pilot closes the circuit, berserk, or while the Dogma shaft climb or the lance draw owns the Unit: neither
     * place has a socket yet.
     */
    int drain(boolean piloted)
    {
        boolean frozen = !piloted || eva.isBerserk() || EvaDogmaClimbR66.active(eva) || EvaLanceDrawR66.active(eva);
        // Phase C: what the Unit is doing (table 4.5), at most fullCombatDrain a tick.
        boolean moving = (eva.isPilotSprinting() || EvaSprintR50.held(eva)) && eva.getDeltaMovement().horizontalDistanceSqr() > 1.0E-3
                || EvaFieldActionsR45.active(eva);
        int cost = UmbilicalRulesR66.drain(frozen, moving, eva.isAtFieldOn(),
                eva.meleeActiveR66(), eva.gunActiveR66(), fullCombatDrain());
        eva.getEntityData().set(EvaUnit01Entity.DATA_POWER_DRAIN_R66, window.add(cost));
        return cost;
    }

    // ----- cuts -----

    /** A hit that reached the hull: a heavy one, or one near the plug from behind, cuts the cable. */
    void hullHit(DamageSource source, float damage)
    {
        if (!(eva.level() instanceof ServerLevel level)) return;
        Vec3 at = severPoint(source, damage);
        if (at != null) cut(level, at, "msg.projectseele.power_cable_severed");
    }

    /** Whether this hull hit would cut the cable (the combat radio asks before the hit lands). */
    public boolean wouldCut(DamageSource source, float damage)
    {
        return severPoint(source, damage) != null;
    }

    /** Where the cable parts for this hit, or null when the hit does not cut it. */
    @Nullable
    private Vec3 severPoint(DamageSource source, float damage)
    {
        if (state() != CONNECTED || eva.isNervLogisticsLocked()) return null;
        boolean attacker = source.getEntity() != null || source.getDirectEntity() != null;
        float max = eva.getMaxHealth();
        double toPlug = Double.MAX_VALUE, angle = 180;
        Vec3 plug = null;
        if (attacker && damage >= max * severRearHit() && damage < max * severHit())
        {
            Vec3 from = source.getSourcePosition();
            if (from == null && source.getDirectEntity() != null) from = source.getDirectEntity().position();
            if (from != null)
            {
                plug = eva.getUmbilicalSocketPosition();
                AABB hull = eva.getBoundingBox();
                Vec3 impact = new Vec3(Mth.clamp(from.x, hull.minX, hull.maxX), Mth.clamp(from.y, hull.minY, hull.maxY),
                        Mth.clamp(from.z, hull.minZ, hull.maxZ));
                toPlug = impact.distanceTo(plug);
                Vec3 toward = new Vec3(from.x - eva.getX(), 0, from.z - eva.getZ());
                angle = toward.lengthSqr() < 1e-6 ? 0
                        : Math.toDegrees(Math.acos(Mth.clamp(toward.normalize().dot(eva.getRearDirection()), -1, 1)));
            }
        }
        if (!severs(max, damage, attacker, toPlug, angle, severHit(), severRearHit())) return null;
        return plug != null ? plug : eva.getUmbilicalSocketPosition();
    }

    /**
     * Whether an attack box crosses this Unit's cable, from the socket along its path up to the plug, outside the
     * Unit's own hull; where it crosses is left in {@link #cutAt}. A Unit the logistics system holds is not cut, as
     * by a hull hit.
     */
    boolean crosses(ServerLevel level, AABB box)
    {
        if (state() != CONNECTED || eva.isNervLogisticsLocked()) return false;
        AABB hull = eva.getBoundingBox();
        if (!near(trail, box, hull)) return false;
        // One ground read a tick, however many boxes an attack tests this tick.
        if (cutGroundTick != level.getGameTime() || cutGround == null)
        {
            cutGroundTick = level.getGameTime();
            cutGround = plugGround(level);
        }
        return crosses(trail, box, cutGround, hull, cutAt);
    }

    /**
     * The cheap first test, before any ground read: the box meets the box round the trail's points, or the Unit's
     * own footprint from its top down (the stretch to the plug and the plug's drop lie there or below it).
     */
    static boolean near(UmbilicalTrailR66 trail, AABB box, AABB hull)
    {
        if (trail.near(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) return true;
        double[] b = trail.bounds();
        // The last stretch runs from the newest point to under the plug: inside the box round both.
        return box.maxX >= Math.min(b[0], hull.minX) && box.minX <= Math.max(b[3], hull.maxX)
                && box.maxZ >= Math.min(b[2], hull.minZ) && box.minZ <= Math.max(b[5], hull.maxZ)
                && box.minY <= Math.max(b[4], hull.maxY);
    }

    /**
     * The cut decision: the box crosses the cable (its points, the stretch to the ground under the plug, the drop up
     * to the plug at most to the hull's top) somewhere outside the hull. A blow that meets only the body, or the part
     * of the cable against it, leaves the cable to the hull rules ({@link #hullHit}).
     */
    static boolean crosses(UmbilicalTrailR66 trail, AABB box, Vec3 plugGround, AABB hull, double[] at)
    {
        double plugHeight = Math.max(plugGround.y, Math.min(plugGround.y + EvaScale.UMBILICAL_SOCKET_HEIGHT, hull.maxY));
        return trail.crossing(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                plugGround.x, plugGround.y, plugGround.z, plugGround.x, plugHeight, plugGround.z,
                new double[] {hull.minX, hull.minY, hull.minZ, hull.maxX, hull.maxY, hull.maxZ}, at);
    }

    /** The plugged cables in this level, as a copy: a cut takes a cable off the set. */
    static List<EvaUmbilicalR66> plugged(ServerLevel level)
    {
        if (PLUGGED.isEmpty()) return List.of();
        List<EvaUmbilicalR66> links = new ArrayList<>(PLUGGED.size());
        for (EvaUmbilicalR66 link : PLUGGED)
            if (link.eva.level() == level && !link.eva.isRemoved() && link.state() == CONNECTED) links.add(link);
        return links;
    }

    /** Whether any plugged cable in this level can touch the box: an Angel samples an attack for cables only then. */
    static boolean anyNear(ServerLevel level, AABB box)
    {
        for (EvaUmbilicalR66 link : PLUGGED)
            if (link.eva.level() == level && !link.eva.isRemoved() && near(link.trail, box, link.eva.getBoundingBox())) return true;
        return false;
    }

    /**
     * Cuts this cable where an Angel's attack box crosses it, once per attack: {@code done} holds the Units this
     * attack has cut already. One log line a cut.
     */
    boolean cutBy(ServerLevel level, AABB box, String angel, String attack, @Nullable Set<UUID> done)
    {
        if (done != null && done.contains(eva.getUUID())) return false;
        if (!crosses(level, box)) return false;
        Vec3 at = new Vec3(cutAt[0], cutAt[1], cutAt[2]);
        cut(level, at, "msg.projectseele.power_cable_severed");
        if (done != null) done.add(eva.getUUID());
        ProjectSeele.LOGGER.info("R66 cable cut by {} {}: unit {} (Unit-0{}) at {} {} {}", angel, attack, eva.getUUID(),
                eva.getUnitVariant(), Math.round(at.x), Math.round(at.y), Math.round(at.z));
        return true;
    }

    /**
     * Cuts the cable of every plugged Unit an attack box lies across, at the point where the box crosses it. The
     * Angels go through {@link AngelCableCutsR66}, which names the attack and cuts once per attack. Returns how many
     * cables were cut.
     */
    public static int cutIfIntersects(ServerLevel level, AABB box)
    {
        int count = 0;
        for (EvaUmbilicalR66 link : plugged(level)) if (link.cutBy(level, box, "an Angel", "attack", null)) count++;
        return count;
    }

    /** The Unit leaves the world (killed, discarded or another dimension): its socket is free. */
    void removed()
    {
        PLUGGED.remove(this);
        if (eva.level() instanceof ServerLevel level) UmbilicalPylonBlockEntity.release(level, socket(), eva.getUUID());
    }

    // ----- saved state -----

    void save(CompoundTag tag)
    {
        BlockPos socket = socket();
        write(tag, new Saved(state(), socket != null, socket == null ? 0 : socket.asLong(), kind, dimension,
                socket == null ? new int[0] : trail.pack(), false));
    }

    void load(CompoundTag tag)
    {
        Saved saved = read(tag);
        warnArmed = true;
        if (saved.state() == CONNECTED && saved.hasSocket())
        {
            BlockPos socket = BlockPos.of(saved.socket());
            kind = saved.kind();
            dimension = saved.dimension();
            Vec3 start = socketGround(socket);
            trail.unpack(start.x, start.y, start.z, saved.trail());
            // An older save knew only the socket: the cable runs from it to where the Unit stands.
            if (saved.migrated()) trail.offer(eva.getX(), eva.getY(), eva.getZ());
            migratedCheck = saved.migrated();
            set(CONNECTED, socket);
        }
        else
        {
            migratedCheck = false;
            set(saved.state(), null);
        }
    }
}
