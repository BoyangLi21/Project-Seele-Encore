package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.registry.ModBlocks;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Opt-in whole-district transport candidate. Durable per-object inverse plus
 * compact ownership ledger; all motion is stock Create entity translation.
 * Installed topology, full96 membership and original actor identities are
 * prerequisites, never substituted with a shadow-probe success.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class CityCreateDistrictR45
{
    static void validateLedgerStateR48(CompoundTag tag,int objects)
    { State.load(tag).validate(objects); }
    private static final String JOB = System.getProperty("projectseele.r45CityCreateDistrict", "");
    private static final int WORK_LIMIT = 4096;
    private static final int ENDPOINT_OWNER_LIMIT = 4;
    /**
     * Ticks between the last tower block written back and the first moving tower removed. A client
     * redraws a section a few frames after its last block arrives; a tower removed at once was drawn
     * for a frame as only the few sections already redrawn (floating walls and slabs).
     */
    private static final int MESH_SETTLE_TICKS = 10;
    /** A contraption stands in its tower this long before the blocks go: clients mesh a whole city in that time. */
    private static final int AHEAD_TICKS = 40;
    private static final int PREPARE_READ_LIMIT = 16384;
    private static final long WORK_NANOS = 8_000_000L;
    private static final double SPEED = .25;
    private static final int RAMP_TICKS = 16;
    private static final TicketType<ChunkPos> TICKET = TicketType.create(
            "projectseele_city_rigid_r45", Comparator.comparingLong(ChunkPos::toLong), 0);
    private static Context active;
    private static boolean loaded;
    private CityCreateDistrictR45() {}

    public static boolean nativeReady(ServerLevel level, BlockPos origin)
    {
        return active != null && active.level == level && active.origin.equals(origin) && !active.loadingPlans;
    }



    /** Legacy register/generator/maintenance hooks must gate on topology owns, not this JVM flag. */
    public static boolean owns(ServerLevel level, BlockPos origin)
    {
        return CityRigidTopologyR45.owns(level, origin);
    }


    public static Tokyo3RetractionDirector.RequestResult request(ServerLevel level, BlockPos origin, boolean retract)
    {
        if (!owns(level, origin)) return null;
        if (JOB.isEmpty() && !CityRigidTopologyR45.runtimeEnabled(level, origin))
            return new Tokyo3RetractionDirector.RequestResult(false, "R45 rigid-city candidate is disabled; installed topology inhibits legacy movement.");
        String activationFailure = CityExactShapeUnionR45.requiredActivationFailure();
        if (activationFailure != null)
        {
            ProjectSeele.LOGGER.error("R45 required release city union not ready; no context/WAL/new journey: {}", activationFailure);
            return new Tokyo3RetractionDirector.RequestResult(false, "整城升降校验尚未就绪，请完成当前安装版本的碰撞验证。");
        }
        try
        {
            Context context = context(level, origin);
            if (context.loadingPlans)
                return new Tokyo3RetractionDirector.RequestResult(false, "Complete original city journals are still being verified; retry after loading.");
            int target = retract ? 312 : 0;
            if (!context.state.phase.equals("IDLE"))
            {
                if (context.state.phase.equals("FAULT")) return new Tokyo3RetractionDirector.RequestResult(false, context.state.fault);
                int endpoint = context.state.rollback ? context.state.journeySourceDepth : context.state.journeyTargetDepth;
                int queued = queueDuringTrip(endpoint, context.state.queued, target);
                if (queued == UNCHANGED)
                    return new Tokyo3RetractionDirector.RequestResult(false, "Rigid city is already travelling to this endpoint.");
                context.state.queued = queued;
                context.persist();
                return new Tokyo3RetractionDirector.RequestResult(true, queued < 0
                        ? "Queued reversal cancelled; the rigid city keeps travelling to its endpoint."
                        : "Rigid city reversal queued at the complete endpoint transaction boundary.");
            }
            if (context.state.depth == target)
            {
                if (context.state.queued >= 0 && context.state.queued != target)
                {
                    context.state.queued = -1; context.state.queueFault = ""; context.persist(); context.claim(false);
                    return new Tokyo3RetractionDirector.RequestResult(true, "Pending city trip cancelled; the successful complete endpoint remains unchanged.");
                }
                return new Tokyo3RetractionDirector.RequestResult(false, "Rigid city is already at this endpoint.");
            }
            if (!retract && CityBattlefieldR29.combatActive(level)) return new Tokyo3RetractionDirector.RequestResult(false, "City combat must finish before restoration.");
            context.state.queued = target; context.state.queueFault = ""; context.persist(); context.claim(true);
            return new Tokyo3RetractionDirector.RequestResult(true, "Whole city trip queued: wait for all original buildings/shafts to be resident and unoccupied before preparation.");
        }
        catch (Exception failure)
        {
            fault(failure);
            return new Tokyo3RetractionDirector.RequestResult(false, failure.toString());
        }
    }

    static final int UNCHANGED = -2;
    /**
     * The queued endpoint after an order for target arrives during a trip to endpoint: UNCHANGED, the reversal, or -1
     * when it cancels a queued reversal. An order for the trip's own endpoint once came back as an accepted reversal,
     * so staff re-ordering a lowering city every ten seconds read as a city turned around each time (2026-12-04).
     */
    static int queueDuringTrip(int endpoint, int queued, int target)
    {
        if (target != endpoint) return target;
        return queued < 0 || queued == endpoint ? UNCHANGED : -1;
    }

    public static Tokyo3RetractionDirector.RequestResult requestCore(ServerLevel level, BlockPos core)
    {
        if (active == null)
        {
            BlockPos origin = IntegratedNervMapBuilder.tokyo3Origin(level);
            if (!owns(level, origin)) return null;
            try
            {
                for (var tower : CityRigidTopologyR45.towers(level, origin)) if (core.equals(tower.core()))
                    return request(level, origin, Tokyo3RetractionSavedData.get(level).get(origin).orElseThrow().depth() == 0);
                return null;
            }
            catch (Exception failure) { return new Tokyo3RetractionDirector.RequestResult(false, failure.toString()); }
        }
        if (active.level != level) return null;
        for (var tower : active.towers) if (core.equals(tower.core()))
            return request(level, active.origin, (active.state.queued >= 0 ? active.state.queued : active.state.target) == 0);
        return null;
    }

    /** Night presentation reads only the existing endpoint or resident carriage owners. */
    static byte[] lightRetractions(ServerLevel level, BlockPos origin)
    {
        if (!origin.equals(new BlockPos(30,80,220)) || !owns(level, origin)) return new byte[0];
        if (active == null || active.level != level || !active.origin.equals(origin))
            return Tokyo3RetractionSavedData.get(level).get(origin)
                    .map(district -> new byte[]{(byte)(district.depth() == 0 ? 0 : 254)}).orElseGet(() -> new byte[0]);
        if (!active.state.worldTouched || active.state.phase.equals("IDLE"))
            return new byte[]{(byte)(active.state.depth == 0 ? 0 : 254)};
        if (active.loadingPlans || active.plans.size() != 100 || active.towers.size() != 100)
            return new byte[]{(byte)(active.state.depth == 0 ? 0 : 254)};
        byte[] offsets = new byte[active.towers.size()];
        java.util.Arrays.fill(offsets, (byte)255);
        for (Plan plan : active.plans)
        {
            Entity owner = level.getEntity(plan.owner);
            double poseY;
            if (owner != null && owner.isAlive() && owner.getPersistentData().hasUUID("R45CityJourney")
                    && owner.getPersistentData().getUUID("R45CityJourney").equals(active.state.journey)) poseY = owner.getY();
            else {
                // The mechanical clock survives removal of a cargo entity and server restarts.
                String phase = active.state.phase.equals("FAULT") ? active.state.faultPhase : active.state.phase;
                poseY = switch (phase) {
                    case "PLACE", "COVER", "FLUSH", "COMMIT", "RECONCILE" -> active.state.rollback ? plan.sourceY : plan.targetY;
                    case "MOVE", "SPAWN", "READY" -> plan.sourceY + (plan.targetY-plan.sourceY)
                            * motionFraction(plan, active.state.motionTick, active.state.motionProfile, active.origin);
                    default -> plan.sourceY;
                };
            }
            double f = (plan.spec.centre().getY() - poseY) / (plan.spec.centre().getY() - plan.spec.retractedY());
            if (Double.isFinite(f)) offsets[plan.spec.index()] = (byte)Math.round(254 * Math.max(0, Math.min(1, f)));
        }
        return offsets;
    }

    /**
     * The raised city has begun to lower. Preparing takes over half a minute with every tower still standing, which
     * is the time Distant Horizons needs to take the standing towers out of its picture.
     */
    static boolean leaving(ServerLevel level, BlockPos origin)
    {
        return active != null && active.level == level && active.origin.equals(origin) && !active.loadingPlans
                && active.state.depth == 0 && active.state.target != 0
                && !active.state.phase.equals("IDLE") && !active.state.phase.equals("FAULT");
    }

    public static Tokyo3RetractionDirector.Status status(ServerLevel level, BlockPos origin)
    {
        if (!owns(level, origin)) return null;
        if (active == null || active.level != level || !active.origin.equals(origin)) return new Tokyo3RetractionDirector.Status("RIGID_DISABLED", Tokyo3RetractionSavedData.get(level).get(origin).orElseThrow().depth(),
                Tokyo3RetractionSavedData.get(level).get(origin).orElseThrow().depth(), 312);
        if (active.loadingPlans) return new Tokyo3RetractionDirector.Status("RIGID_LOADING", active.state.depth, active.state.target, 312);
        if (active.state.phase.equals("IDLE") && active.state.queued >= 0 && active.state.queued != active.state.depth)
            return new Tokyo3RetractionDirector.Status("RIGID_QUEUED" + (!active.state.queueFault.isBlank() ? "_BLOCKED" : active.occupied ? "_OCCUPIED" : ""), active.state.depth, active.state.queued, 312);
        int finishingTarget = active.state.rollback ? active.state.journeySourceDepth : active.state.target;
        return new Tokyo3RetractionDirector.Status("RIGID_" + active.state.phase + (active.occupied ? "_OCCUPIED" : "")
                + (active.qualityHold ? "_HOLD" : ""), active.state.depth, finishingTarget, 312, active.observedMotion());
    }

    /** Explicit retry/rollback only; foreign source/destination NBT never gets overwritten. */
    public static Tokyo3RetractionDirector.RequestResult recover(ServerLevel level, BlockPos origin, boolean rollback)
    {
        if (!owns(level, origin) || JOB.isEmpty() && !CityRigidTopologyR45.runtimeEnabled(level, origin))
            return new Tokyo3RetractionDirector.RequestResult(false, "No enabled rigid-city owner.");
        try
        {
            Context context = context(level, origin);
            if (context.loadingPlans || context.state.worldTouched && context.plans.size() != context.towers.size())
                return new Tokyo3RetractionDirector.RequestResult(false, "Full96 durable inverse verification is incomplete; preserve journals and reload after explicit repair.");
            if (!context.state.phase.equals("FAULT")) return new Tokyo3RetractionDirector.RequestResult(false, "No held transaction fault.");
            if (!context.state.worldTouched)
            {
                context.state.phase = "IDLE"; context.state.target = context.state.depth;
                context.state.fault = ""; context.state.queued = -1; context.plans.clear(); context.preparing = null;
                context.persist(); context.claim(false);
                return new Tokyo3RetractionDirector.RequestResult(true, "Unplaced preparation cancelled; original city was untouched.");
            }
            context.state.rollback = rollback;
            context.endpointSave = null;
            context.replayStreetInventory = true;
            context.waitingForStreets = false;
            context.clearReconcileFold();
            context.endpointFinalizer = null;
            context.meshSettleFrom = -1;
            context.ahead.clear();
            context.state.allowMissingRecovery = true;
            context.state.phase = !rollback && java.util.Set.of("OPEN", "DETACH", "SPAWN", "READY", "MOVE").contains(context.state.faultPhase)
                    ? "REPLAY_OPEN" : "RECONCILE";
            context.state.index = context.state.cursor = 0;
            context.state.fault = ""; context.persist(); context.claim(true);
            return new Tokyo3RetractionDirector.RequestResult(true, "Exact persisted inverse/final images retry armed; unexpected state/NBT remains fail-closed.");
        }
        catch (Exception failure) { fault(failure); return new Tokyo3RetractionDirector.RequestResult(false, failure.toString()); }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        try
        {
            if (!SeeleConfig.dynamicTokyo3RetractionEnabled())
            {
                if (active != null) active.stopEntities();
                return;
            }
            if (JOB.isEmpty())
            {
                ServerLevel level = event.getServer().getLevel(FacilitySchemaV2.DIMENSION);
                if (level == null) return;
                BlockPos origin = IntegratedNervMapBuilder.tokyo3Origin(level);
                if (!CityRigidTopologyR45.runtimeEnabled(level, origin))
                {
                    if (active != null && active.level == level) active.stopEntities();
                    return;
                }
                Context service = context(level, origin); service.step(); return;
            }
            if (!loaded)
            {
                JsonObject input = JsonParser.parseString(Files.readString(Path.of(JOB))).getAsJsonObject();
                if (!input.get("enable_native_district").getAsBoolean()) throw new IllegalStateException("Explicit district test enable required");
                ServerLevel level = event.getServer().getLevel(FacilitySchemaV2.DIMENSION);
                Path world = event.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
                if (input.has("candidate_binding")) world = world.toRealPath();
                if (level == null
                        || !world.equals(Path.of(input.get("world").getAsString()).toAbsolutePath().normalize())
                        || level.getSeed() != input.get("world_seed").getAsLong()
                        || !Tokyo3BuildingWorldIdentityR44.get(level).equals(input.get("world_id").getAsString()))
                    throw new IllegalStateException("Wrong complete city test world identity");
                active = context(level, IntegratedNervMapBuilder.tokyo3Origin(level));
                if (input.has("terrain_block_witness_output"))
                {
                    Path witness = Path.of(input.get("terrain_block_witness_output").getAsString()).toAbsolutePath().normalize();
                    if (witness.startsWith(world) || !witness.startsWith(Path.of("D:/eva/artifacts/rebuild_r45").toAbsolutePath().normalize()) || Files.exists(witness))
                        throw new IllegalStateException("First stock blocker requires a fresh non-world artifact path");
                    active.firstTerrainBlockedOutput = witness;
                }
                if (input.has("inflight_ready_resume"))
                {
                    JsonObject binding = JsonParser.parseString(Files.readString(Path.of(input.get("candidate_binding").getAsString()))).getAsJsonObject();
                    if (input.has("unplaced_fault_recovery") || input.get("request_on_start").getAsBoolean()
                            || !binding.has("qa_inflight_checkpoint") || !binding.getAsJsonObject("qa_inflight_checkpoint").equals(input.getAsJsonObject("inflight_ready_resume"))
                            || !active.state.journey.toString().equals(input.get("expected_original_journey").getAsString())
                            || !active.state.worldTouched || active.state.savedPlans != 96 || active.state.created != 96)
                        throw new IllegalStateException("In-flight READY resume must retain the original complete journey; no new request or unplaced recovery");
                }
                if (input.has("ground_compensated_move1_resume"))
                {
                    JsonObject binding = JsonParser.parseString(Files.readString(Path.of(input.get("candidate_binding").getAsString()))).getAsJsonObject();
                    if (input.has("unplaced_fault_recovery") || input.has("inflight_ready_resume") || input.has("inflight_move1_resume") || input.has("settled_endpoint_trip") || input.get("request_on_start").getAsBoolean()
                            || !binding.has("qa_ground_compensated_checkpoint") || !binding.getAsJsonObject("qa_ground_compensated_checkpoint").equals(input.getAsJsonObject("ground_compensated_move1_resume"))
                            || !active.state.journey.toString().equals(input.get("expected_original_journey").getAsString()) || active.state.motionTick != 1
                            || active.state.journeySourceDepth != 0 || active.state.journeyTargetDepth != 312 || !active.state.worldTouched || active.state.savedPlans != 96 || active.state.created != 96)
                        throw new IllegalStateException("Ground-compensated MOVE1 requires its own complete adjunct-WAL proof; no new request/recovery");
                }
                if (input.has("inflight_move1_resume"))
                {
                    JsonObject binding = JsonParser.parseString(Files.readString(Path.of(input.get("candidate_binding").getAsString()))).getAsJsonObject();
                    JsonObject moveProof=JsonParser.parseString(Files.readString(Path.of(input.getAsJsonObject("inflight_move1_resume").get("path").getAsString()))).getAsJsonObject();
                    int from=moveProof.get("source_depth").getAsInt(),to=moveProof.get("target_depth").getAsInt(),motion=moveProof.get("MotionTick").getAsInt();
                    if ((from!=0 && from!=312) || to!=312-from || motion<1 || motion>=724
                            || input.has("unplaced_fault_recovery") || input.has("inflight_ready_resume") || input.has("settled_endpoint_trip") || input.get("request_on_start").getAsBoolean()
                            || !binding.has("qa_inflight_move1_checkpoint") || !binding.getAsJsonObject("qa_inflight_move1_checkpoint").equals(input.getAsJsonObject("inflight_move1_resume"))
                            || !active.state.journey.toString().equals(input.get("expected_original_journey").getAsString())
                            || active.state.motionTick != motion || active.state.journeySourceDepth != from || active.state.journeyTargetDepth != to
                            || !active.state.worldTouched || active.state.savedPlans != 96 || active.state.created != 96)
                        throw new IllegalStateException("Exact original downward MOVE1 resume requires its own proof; no READY/new request/recovery substitution");
                }
                if (input.has("settled_endpoint_trip"))
                {
                    JsonObject binding = JsonParser.parseString(Files.readString(Path.of(input.get("candidate_binding").getAsString()))).getAsJsonObject();
                    JsonObject settledProof = JsonParser.parseString(Files.readString(Path.of(input.getAsJsonObject("settled_endpoint_trip").get("path").getAsString()))).getAsJsonObject();
                    int endpoint = settledProof.get("depth").getAsInt();
                    boolean relogin = input.has("settled_relogin") && input.get("settled_relogin").getAsBoolean();
                    boolean deferred = input.has("await_collider_oracle") && input.get("await_collider_oracle").getAsBoolean();
                    if ((endpoint != 0 && endpoint != 312) || input.has("unplaced_fault_recovery") || input.has("inflight_ready_resume")
                            || input.has("inflight_move1_resume") || input.has("ground_compensated_move1_resume")
                            || !binding.has("qa_settled_checkpoint") || !binding.getAsJsonObject("qa_settled_checkpoint").equals(input.getAsJsonObject("settled_endpoint_trip"))
                            || relogin && deferred || input.get("request_on_start").getAsBoolean() == (relogin || deferred)
                            || deferred && endpoint != 312
                            || !relogin && input.get("retract").getAsBoolean() != (endpoint == 0)
                            || !active.state.phase.equals("IDLE") || active.state.depth != endpoint || active.state.target != endpoint
                            || !active.state.journey.toString().equals(input.get("expected_previous_journey").getAsString()))
                        throw new IllegalStateException("Settled job requires its exact finite endpoint proof and either a fresh directional request or read-only relogin");
                }
                if (input.has("expected_source_endpoint") && !input.get("expected_source_endpoint").isJsonNull()
                        && active.state.depth != input.get("expected_source_endpoint").getAsInt())
                    throw new IllegalStateException("Actual complete city source endpoint differs from the explicit native job");
                if (input.has("unplaced_fault_recovery"))
                {
                    var recovery = recover(level, active.origin, false);
                    if (!recovery.accepted()) throw new IllegalStateException("Explicit unplaced city recovery rejected: " + recovery.message());
                    ProjectSeele.LOGGER.info("R45 explicit unplaced city preparation recovery: {}", recovery.message());
                }
                loaded = true;
                if (input.get("request_on_start").getAsBoolean() && active.state.phase.equals("IDLE"))
                    request(level, active.origin, input.get("retract").getAsBoolean());
            }
            if (active != null) active.step();
        }
        catch (Exception failure) { loaded = true; fault(failure); }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void levelEnd(TickEvent.LevelTickEvent event)
    {
        if (active == null || event.level != active.level || event.phase != TickEvent.Phase.END || !active.state.phase.equals("MOVE")) return;
        if (active.qualityHold) return;
        if (!SeeleConfig.dynamicTokyo3RetractionEnabled()) return;
        if (JOB.isEmpty() && !CityRigidTopologyR45.runtimeEnabled(active.level, active.origin)) return;
        try
        {
            long began = System.nanoTime(); active.move();
            active.peakMotionNanos = Math.max(active.peakMotionNanos, System.nanoTime() - began);
        }
        catch (Exception failure) { fault(failure); }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event)
    {
        if (active == null) return;
        try { active.stopEntities(); active.persist(); }
        catch (Exception failure) { ProjectSeele.LOGGER.error("Rigid city stop checkpoint failed; retain durable inverse", failure); }
        finally { active.clearReconcileFold(); active.journalReader.close(); }
        active.claim(false);
        active = null; loaded = false; CityRigidTopologyR45.clearRuntimeCache();
    }

    private static Context context(ServerLevel level, BlockPos origin) throws Exception
    {
        if (active == null) active = new Context(level, origin);
        if (active.level != level || !active.origin.equals(origin)) throw new IllegalStateException("A second city world cannot acquire this test controller");
        return active;
    }

    private static void fault(Exception failure)
    {
        ProjectSeele.LOGGER.error("R45 whole-city cargo fault; original UUIDs/inverse retained", failure);
        if (active == null) return;
        active.clearReconcileFold();
        active.state.faultPhase = active.state.phase; active.state.phase = "FAULT"; active.state.fault = failure.toString();
        try { active.stopEntities(); active.persist(); }
        catch (Exception secondary) { failure.addSuppressed(secondary); }
        active.claim(false);
    }

    private static final class Context
    {
        final ServerLevel level;
        final BlockPos origin;
        final String world;
        final Path file, directory;
        final List<CityRigidTopologyR45.Tower> towers;
        final List<Plan> plans = new ArrayList<>();
        final Map<Integer, Entity> entities = new HashMap<>();
        /** Game time each tower's owner was placed during DETACH, in tower order; in memory only. */
        final List<Long> ahead = new ArrayList<>();
        CityEndpointFinalizerR51<EndpointOwner> endpointFinalizer;
        CityEndpointSaveR64 endpointSave;
        CompletableFuture<ForcedCheckpoint> preparedMove;
        boolean replayStreetInventory, waitingForStreets;
        /** Game time the last endpoint write finished, or -1; kept only in memory, a restart waits again. */
        long meshSettleFrom = -1;
        final java.util.Set<UUID> ownerIds = new java.util.HashSet<>();
        final List<ChunkPos> chunks = new ArrayList<>();
        State state;
        Plan preparing;
        CompletableFuture<String> pending;
        CompletableFuture<Plan> pendingRead;
        final CityJournalReadExecutorR45 journalReader = new CityJournalReadExecutorR45();
        CompletableFuture<List<Fold>> pendingFold;
        List<Fold> currentReconcileFold;
        int reconcileFoldIndex = -1;
        Path firstTerrainBlockedOutput;
        boolean firstTerrainBlockedRecorded;
        int prepCursor, prepStage;
        int loadCursor, assemblyLimit, spawnLimit;
        int claimed;
        boolean occupied, qualityHold, loadingPlans, recoveredOwnersStopped;
        long lastPersistTick = Long.MIN_VALUE;
        String lastPersistPhase = "";
        long actualWrites, peakWorkNanos, peakMotionNanos, endpointFlushNanos;
        long walPreflightNanos, walSerializationNanos, walIoNanos, journalLoadNanos, ledgerIoNanos;
        final Map<String, Long> phaseTotalsNanos = new LinkedHashMap<>();
        String observedPhase = "";
        long phaseStartedNanos = System.nanoTime();

        Context(ServerLevel level, BlockPos origin) throws Exception
        {
            this.level = level; this.origin = origin; world = Tokyo3BuildingWorldIdentityR44.get(level);
            towers = CityRigidTopologyR45.towers(level, origin);
            java.util.Set<Long> unique = new java.util.LinkedHashSet<>();
            for (var spec : towers)
            {
                ownerIds.add(spec.owner(world, origin));
                AABB bounds = route(spec);
                for (int x = Math.floorDiv((int) bounds.minX, 16); x <= Math.floorDiv((int) bounds.maxX, 16); x++)
                    for (int z = Math.floorDiv((int) bounds.minZ, 16); z <= Math.floorDiv((int) bounds.maxZ, 16); z++) unique.add(ChunkPos.asLong(x, z));
            }
            for (long key : unique) chunks.add(new ChunkPos(key));
            directory = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("data");
            file = directory.resolve("projectseele_city_rigid_control_r45_" + Long.toUnsignedString(origin.asLong()) + ".dat");
            if (Files.exists(file))
            {
                CompoundTag tag = NbtIo.readCompressed(file.toFile()).getCompound("data");
                if (tag.getInt("Version") != 1 || !world.equals(tag.getString("WorldUUID")) || tag.getLong("Origin") != origin.asLong())
                    throw new IllegalStateException("Foreign/unknown city WAL authority");
                CityLowriseAddonR48.validateRetainedLedger(CityRigidTopologyR45.declared(level,origin),tag);
                state = State.load(tag);
                state.validate(towers.size());
                if (!state.phase.equals("IDLE"))
                {
                    replayStreetInventory = true;
                    // Incomplete preparation had no world placements. Restart
                    // its exact observation instead of trusting a lost scratch.
                    if (state.phase.equals("PREPARE") || state.phase.equals("WAL_WAIT"))
                    { plans.clear(); state.savedPlans = 0; state.journalEntries.clear(); state.index = 0; state.phase = "PREPARE"; }
                    else if (state.phase.equals("FAULT") && !state.worldTouched)
                    {
                        // An explicit reviewed recovery may cancel an unplaced
                        // journey. Ordinary loading must retain its original
                        // durable journal ledger until that authorization.
                    }
                    else
                    {
                        loadingPlans = state.savedPlans > 0;
                        if (state.worldTouched && !state.phase.equals("COMMIT") && !state.phase.equals("FAULT"))
                        {
                            state.phase = java.util.Set.of("OPEN", "DETACH", "REPLAY_OPEN", "REPLAY_DETACH", "SPAWN", "READY", "MOVE").contains(state.phase) ? "REPLAY_OPEN" : "RECONCILE";
                            state.index = state.cursor = 0;
                        }
                    }
                }
            }
            else
            {
                if(towers.size()==CityLowriseAddonR48.EXTENDED_COUNT)
                    throw new IllegalStateException("Restored low-rise city lacks its original complete ledger");
                var legacy = Tokyo3RetractionSavedData.get(level).get(origin).orElseThrow();
                if (legacy.depth() != legacy.targetDepth() || legacy.cursor() != 0 || legacy.voxelCursor() != 0
                        || legacy.depth() != 0 && legacy.depth() != 312) throw new IllegalStateException("Finish legacy transaction before rigid topology handoff");
                state = new State(); state.depth = state.target = legacy.depth();
                state.journeySourceDepth = state.journeyTargetDepth = legacy.depth(); persist();
            }
            if (!state.phase.equals("IDLE") && !state.phase.equals("FAULT")) claim(true);
        }

        Path planPath(int index)
        {
            return directory.resolve("city_rigid_journal_r45").resolve(state.journey.toString()).resolve(index + ".dat");
        }

        void begin(int target) throws Exception
        {
            String activationFailure = CityExactShapeUnionR45.requiredActivationFailure();
            if (activationFailure != null) throw new IllegalStateException("Required release union not ready before next journey: " + activationFailure);
            clearReconcileFold();
            endpointFinalizer = null;
            meshSettleFrom = -1;
            if (pending != null && !pending.isDone()) throw new IllegalStateException("The cancelled unplaced journal is still draining; original city remains untouched");
            pending = null;
            assemblyLimit = CityCreateBridgeR45.backendBlockLimit();
            spawnLimit = CityCreateBridgeR45.backendSpawnLimit();
            if (occupied()) throw new IllegalStateException("Clear full buildings/roofs/shaft envelopes before detachment");
            if(towers.size()==CityLowriseAddonR48.EXTENDED_COUNT)
                state.previousCommittedLedgerR48=CityLowriseAddonR48.captureCommittedLedger(
                        CityRigidTopologyR45.declared(level,origin),NbtIo.readCompressed(file.toFile()).getCompound("data"));
            UUID nextJourney;
            do { nextJourney = UUID.randomUUID(); }
            while (Files.exists(directory.resolve("city_rigid_journal_r45").resolve(nextJourney.toString())));
            state.journey = nextJourney; state.target = target; state.queued = -1;
            state.queueFault = "";
            state.journeySourceDepth = state.depth; state.journeyTargetDepth = target;
            state.phase = "PREPARE"; state.index = state.cursor = state.savedPlans = 0;
            state.journalEntries.clear();
            state.progress = 0; state.rollback = false; plans.clear(); preparing = null;
            state.motionTick = 0; state.motionProfile = CityRegionalMotionR54.PROFILE;
            state.worldTouched = false; state.created = 0; state.allowMissingRecovery = false; ahead.clear();
            prepCursor = prepStage = 0; actualWrites = 0; persist(); claim(true);
        }

        void step() throws Exception
        {
            observePhaseTiming();
            if (loadingPlans)
            {
                level.resetEmptyTime(); claim(true);
                if (resident())
                {
                    if (!recoveredOwnersStopped)
                    {
                        for (var spec : towers) for (Entity actor : level.getEntities((Entity) null, route(spec), e -> e.getTags().contains(ownerTag())))
                        {
                            if (!ownsActor(actor))
                                throw new IllegalStateException("Foreign actor owns a recovered city tag");
                            CityCreateBridgeR45.stop(actor);
                        }
                        recoveredOwnersStopped = true;
                    }
                    loadPlan();
                }
                return;
            }
            if (state.phase.equals("IDLE"))
            {
                if (state.queued < 0 || state.queued == state.depth || !state.queueFault.isBlank()) return;
                level.resetEmptyTime(); claim(true); if (!resident()) return;
                occupied = occupied(); if (occupied) return;
                // A spare-weapon tower that is out has its door or its lot's hatch open: the trip begins once all are in.
                if (!ArmamentTowersR64.stowedForCityTrip(level)) return;
                try { begin(state.queued); }
                catch (Exception failure)
                {
                    // A preflight failure before begin changes the journey is
                    // a blocked next trip, not failure of the committed city.
                    // Once PREPARE begins, preserve the ordinary FAULT/WAL path.
                    if (!state.phase.equals("IDLE")) throw failure;
                    state.queueFault = failure.toString(); persist(); claim(false);
                    ProjectSeele.LOGGER.error("R45 next city trip blocked before preparation; committed endpoint and pending target preserved", failure);
                }
                return;
            }
            if (state.phase.equals("FAULT")) return;
            if (qualityHold) return;
            level.resetEmptyTime();
            claim(true);
            if (!resident()) return;
            if (replayStreetInventory)
            {
                // The city's WAL can survive a crash before the street chunks or their SavedData.
                // Recheck the entire existing inventory before resuming a trip to the surface.
                int endpoint = state.rollback ? state.journeySourceDepth : state.journeyTargetDepth;
                if (endpoint == 0 && BattlefieldR21.installed(level))
                {
                    var streets = BattlefieldR21.state(level);
                    streets.job = "restore";
                    streets.cursor = streets.conflicts = 0;
                    streets.setDirty();
                    waitingForStreets = true;
                }
                replayStreetInventory = false;
            }
            if (waitingForStreets)
            {
                if (BattlefieldR21.concealed(level)) return;
                waitingForStreets = false;
            }
            // MOVE owns its occupancy check immediately before translation.
            occupied = !state.phase.equals("MOVE") && !state.phase.equals("FLUSH") && !state.phase.equals("COMMIT") && occupied();
            if (occupied) { stopEntities(); return; }
            long start = System.nanoTime();
            switch (state.phase)
            {
                case "PREPARE" -> prepare(start);
                case "WAL_WAIT" ->
                {
                    if (!pending.isDone()) return;
                    String entry = pending.join(); pending = null; state.journalEntries.add(entry);
                    state.savedPlans = plans.size(); state.index++;
                    state.phase = state.index == towers.size() ? "OPEN" : "PREPARE";
                    // Loading starts an unfinished preparation again from nothing,
                    // so the ledger is written once, when every tower is prepared.
                    if (state.phase.equals("OPEN")) { state.index = state.cursor = 0; persist(); }
                }
                case "OPEN" -> applyStage(0, "DETACH", start);
                case "DETACH" ->
                {
                    spawnAhead();
                    applyStage(1, "SPAWN", start);
                }
                case "REPLAY_OPEN" -> applyStage(0, "REPLAY_DETACH", start);
                case "REPLAY_DETACH" -> applyStage(1, "SPAWN", start);
                case "SPAWN" -> spawn();
                case "READY" ->
                {
                    for (Entity entity : entities.values()) if (!CityCreateBridgeR45.collisionReady(entity)) return;
                    enterMoveWhenDurable();
                }
                // The ledger keeps the motion tick MOVE began with. A clean stop
                // writes the current one; after a crash an explicit recovery
                // puts the buildings back where MOVE began and moves them again.
                case "MOVE" -> { }
                case "PLACE" -> applyStage(2, "COVER", start);
                case "COVER" -> applyStage(3, "FLUSH", start);
                case "RECONCILE" -> reconcile(start);
                case "FLUSH" ->
                {
                    // Serialize city chunks under the placement budget. Keep the final native
                    // barrier for other dirty chunks, entities and dimension data before COMMIT.
                    if (endpointSave == null)
                    {
                        syncEndpointMetadata();
                        endpointSave = new CityEndpointSaveR64(level, chunks);
                    }
                    long before = System.nanoTime();
                    boolean durable = endpointSave.drain(start + WORK_NANOS);
                    endpointFlushNanos += System.nanoTime() - before;
                    if (durable)
                    {
                        state.phase = "COMMIT"; persist();
                        endpointSave = null;
                    }
                }
                case "COMMIT" -> commit();
                default -> throw new IllegalStateException("Unknown persistent city phase " + state.phase);
            }
            peakWorkNanos = Math.max(peakWorkNanos, System.nanoTime() - start);
        }

        void loadPlan() throws Exception
        {
            if (pendingRead == null)
            {
                int index = loadCursor; Path source = planPath(index);
                UUID journey = state.journey; int from = state.journeySourceDepth, to = state.journeyTargetDepth;
                CityRigidTopologyR45.Tower spec = towers.get(index);
                pendingRead = journalReader.submit(() ->
                {
                    long began = System.nanoTime();
                    try
                    {
                        CompoundTag tag = NbtIo.readCompressed(source.toFile());
                        if (!world.equals(tag.getString("WorldUUID")) || tag.getLong("Origin") != origin.asLong()
                                || !journey.equals(tag.getUUID("Journey")) || tag.getInt("Index") != index)
                            throw new IllegalStateException("Foreign per-object inverse journal");
                        Plan plan = Plan.load(tag);
                        plan.validate(spec, from, to, spec.owner(world, origin));
                        plan.cargo(); plan.validateOperationSequence(); // Pure immutable checks, no whole-city Fold retention.
                        return plan;
                    }
                    catch (Exception failure) { throw new java.util.concurrent.CompletionException(failure); }
                    finally { journalLoadNanos += System.nanoTime() - began; }
                });
                return;
            }
            if (!pendingRead.isDone()) return;
            plans.add(pendingRead.join()); pendingRead = null;
            if (++loadCursor == state.savedPlans)
            {
                // Publish the replay phase only after every complete inverse
                // has been decoded and checked. Native observers must wait too.
                persist(); loadingPlans = false;
            }
        }

        void prepare(long began) throws Exception
        {
            if (assemblyLimit <= 0)
            {
                assemblyLimit = CityCreateBridgeR45.backendBlockLimit(); spawnLimit = CityCreateBridgeR45.backendSpawnLimit();
            }
            if (preparing == null)
            {
                var spec = towers.get(state.index);
                for (long anchor : spec.fixedAnchors())
                {
                    BlockPos pos = BlockPos.of(anchor);
                    if (!level.getBlockState(pos).equals(Blocks.IRON_BLOCK.defaultBlockState()) || level.getBlockEntity(pos) != null)
                        throw new IllegalStateException("Complete relocated anchor state/NBT changed at " + pos);
                }
                if (spec.core() != null && !level.getBlockState(spec.core()).is(ModBlocks.RETRACTABLE_BUILDING_CORE.get()))
                    throw new IllegalStateException("Fixed controller ownership changed");
                preparing = new Plan(spec, state.depth, state.target,
                        spec.owner(world, origin));
                prepCursor = prepStage = 0;
            }
            var spec = preparing.spec;
            int width = spec.maxX() - spec.minX() + 1, depth = spec.maxZ() - spec.minZ() + 1;
            int body = width * depth * (spec.height() + 4), ground = width * depth;
            int scanned = 0;
            // Observation still yields at 8ms. Its cheap air/state reads must
            // not inherit the lower per-tick world-mutation operation cap.
            while (scanned++ < PREPARE_READ_LIMIT && System.nanoTime() - began < WORK_NANOS)
            {
                if (prepStage < 2)
                {
                    if (prepCursor >= body) { prepStage++; prepCursor = 0; continue; }
                    int y = prepCursor / (width * depth), plane = prepCursor++ % (width * depth);
                    BlockPos local = new BlockPos(spec.minX() + plane / depth, y, spec.minZ() + plane % depth);
                    BlockPos source = local.offset(spec.centre().getX(), preparing.sourceY, spec.centre().getZ());
                    BlockPos target = local.offset(spec.centre().getX(), preparing.targetY, spec.centre().getZ());
                    if (prepStage == 0)
                    {
                        Image image = Image.read(level, source);
                        if (!image.state.isAir() || image.nbt != null)
                        {
                            preparing.cells.put(local.asLong(), image);
                            preparing.detach.add(new Write(source, image, Image.AIR));
                        }
                    }
                    else
                    {
                        Image actual = Image.read(level, target);
                        boolean ownCover = target.getY() == 80 && state.target == 0
                                && actual.equals(new Image(hatch(spec, local.getX(), local.getZ()), null));
                        if (NervTraversalPolicyR53.strict(level) && ((!actual.state.isAir() && !ownCover) || actual.nbt != null))
                            throw new IllegalStateException("Unowned destination/shaft obstruction at " + target + " " + actual.state);
                        Image cargo = preparing.cells.get(local.asLong());
                        if (cargo != null) preparing.place.add(new Write(target, ownCover ? Image.AIR : actual, cargo.at(target)));
                    }
                }
                else
                {
                    if (prepCursor >= ground)
                    {
                        if (preparing.cells.isEmpty()) throw new IllegalStateException("Empty damaged building requires explicit retirement, never synthetic cargo");
                        plans.add(preparing);
                        Plan immutablePlan = preparing;
                        UUID journey = state.journey;
                        Path destination = planPath(state.index);
                        int capturedAssemblyLimit = assemblyLimit, capturedSpawnLimit = spawnLimit;
                        pending = CompletableFuture.supplyAsync(() ->
                        {
                            try
                            {
                                // The observed plan and its copied BE tags are
                                // immutable until this future completes. Build
                                // and compress its WAL off the server thread;
                                // no placement starts before all96 futures pass.
                                long before = System.nanoTime();
                                immutablePlan.validate(spec, immutablePlan.sourceY == spec.centre().getY() ? 0 : 312,
                                        immutablePlan.targetY == spec.centre().getY() ? 0 : 312, immutablePlan.owner);
                                CityCreateBridgeR45.preflight(immutablePlan.cargo(),
                                        new BlockPos(spec.centre().getX(), immutablePlan.sourceY, spec.centre().getZ()),
                                        capturedAssemblyLimit, capturedSpawnLimit);
                                walPreflightNanos += System.nanoTime() - before;
                                immutablePlan.initialWorldImageCount = immutablePlan.fold().size();
                                immutablePlan.folded = null;
                                immutablePlan.validateOperationSequence();
                                before = System.nanoTime(); CompoundTag immutable = immutablePlan.save();
                                immutable.putString("WorldUUID", world); immutable.putLong("Origin", origin.asLong());
                                immutable.putUUID("Journey", journey); walSerializationNanos += System.nanoTime() - before;
                                before = System.nanoTime(); atomic(destination, immutable); walIoNanos += System.nanoTime() - before;
                                return destination.getFileName().toString();
                            }
                            catch (IOException failure) { throw new java.util.concurrent.CompletionException(failure); }
                        });
                        preparing = null; state.phase = "WAL_WAIT"; return;
                    }
                    int plane = prepCursor++;
                    BlockPos pos = new BlockPos(spec.centre().getX() + spec.minX() + plane / depth, 80,
                            spec.centre().getZ() + spec.minZ() + plane % depth);
                    Image actual = Image.read(level, pos);
                    Image cover = new Image(hatch(spec, pos.getX() - spec.centre().getX(), pos.getZ() - spec.centre().getZ()), null);
                    if (state.target == 0 || preparing.sourceY > 80 && preparing.targetY < 80)
                    {
                        if (!actual.equals(cover)) throw new IllegalStateException("Street hatch state/NBT changed without ownership migration at " + pos);
                        preparing.open.add(new Write(pos, actual, Image.AIR));
                        // Imported bodies park with their real floor at81.
                        // Restore the80 support/hatch after ascent as well;
                        // generated bodies park their complete floor at80.
                        if (state.target == 312 || CityLowriseAddonR48.retainsRaisedStreetCover(spec)) preparing.cover.add(new Write(pos, Image.AIR, cover));
                    }
                    else preparing.cover.add(new Write(pos, Image.AIR, cover));
                }
            }
        }

        void applyStage(int stage, String next, long began) throws Exception
        {
            if (!state.worldTouched) { state.worldTouched = true; persist(); }
            int writes = 0, scanned = 0;
            while (state.index < plans.size() && writes < WORK_LIMIT && scanned < WORK_LIMIT && System.nanoTime() - began < WORK_NANOS)
            {
                Plan plan = plans.get(state.index); List<Write> operations = plan.operations(stage);
                if (stage == 1 && state.phase.equals("DETACH") && !ownerShown(state.index)) break;
                if (state.cursor >= operations.size()) { state.index++; state.cursor = 0; continue; }
                Write operation = operations.get(state.cursor++); scanned++;
                Image actual = Image.read(level, operation.pos);
                if (actual.equals(operation.after)) continue;
                if (!actual.equals(operation.before)) throw new IllegalStateException("Exact state/fullNBT precondition changed at " + operation.pos);
                operation.after.write(level, operation.pos); writes++; actualWrites++;
            }
            if (state.index == plans.size())
            {
                if (next.equals("FLUSH"))
                {
                    if (System.nanoTime() - began >= WORK_NANOS) { checkpoint(); return; }
                    if (endpointFinalizer == null)
                    {
                        if (meshSettleFrom < 0) meshSettleFrom = level.getGameTime();
                        if (level.getGameTime() - meshSettleFrom < MESH_SETTLE_TICKS) { checkpoint(); return; }
                    }
                    if (!finishEndpointOwners(false, began)) { checkpoint(); return; }
                    entities.clear();
                }
                state.phase = next; state.index = state.cursor = 0;
            }
            checkpoint();
        }

        /**
         * Owner 12-08: towers went out at once when the city began to sink. Every tower's blocks were taken away
         * first and the contraptions then came one a tick, so a tower could be missing for ten seconds and more. Now
         * each contraption stands in its tower for {@link #AHEAD_TICKS} before that tower's blocks go. Nothing
         * of this is written down: state.created still counts in SPAWN only, so a crash here replays as before and
         * finds the owners that reached the disk by their UUID.
         */
        void spawnAhead() throws Exception
        {
            int index = ahead.size();
            // Each one is a whole tower for every client to read and mesh: one every second tick.
            if (index >= plans.size() || level.getGameTime() % 2 != 0) return;
            entities.put(index, owner(index));
            ahead.add(level.getGameTime());
        }

        boolean ownerShown(int index)
        {
            return index < ahead.size() && level.getGameTime() - ahead.get(index) >= AHEAD_TICKS;
        }

        void spawn() throws Exception
        {
            while (state.index < ahead.size() && entities.get(state.index) != null && entities.get(state.index).isAlive())
            {
                state.index++; state.created = Math.max(state.created, state.index);
            }
            if (state.index >= plans.size()) { ahead.clear(); state.phase = "READY"; state.index = 0; persist(); return; }
            Entity entity = owner(state.index);
            // Written with READY, not per district. A crash during SPAWN leaves
            // the count at its value when SPAWN began, so loading finds the
            // districts that reached the disk and makes the rest again from the
            // durable cargo, instead of holding for the ones that never did.
            entities.put(state.index, entity); state.index++; state.created = Math.max(state.created, state.index);
        }

        /** The tower's one moving owner: the resident one after its checks, or a new one from the durable cargo. */
        Entity owner(int index) throws Exception
        {
            Plan plan = plans.get(index);
            Entity entity = level.getEntity(plan.owner);
            if (entity != null)
            {
                if (!entity.getTags().contains(ownerTag()) || !entity.getPersistentData().getUUID("R45CityJourney").equals(state.journey))
                    throw new IllegalStateException("Moving building UUID resolves to a foreign owner");
                CityCreateBridgeR45.verify(entity, plan.cargo());
            }
            else
            {
                if (index < state.created && !state.allowMissingRecovery)
                    throw new IllegalStateException("Previously spawned owner UUID missing after entities-loaded barrier; explicit inverse/owner recovery required");
                entity = CityCreateBridgeR45.create(level, plan.cargo(), new BlockPos(plan.spec.centre().getX(), plan.sourceY, plan.spec.centre().getZ()), plan.owner);
                entity.addTag(ownerTag()); entity.getPersistentData().putUUID("R45CityJourney", state.journey);
                if (!level.addFreshEntity(entity)) throw new IllegalStateException("Persistent cargo owner insertion rejected");
            }
            double offset = Math.abs(plan.targetY - plan.sourceY) * motionFraction(plan, state.motionTick, state.motionProfile, origin);
            Vec3 checkpointPose = new Vec3(plan.spec.centre().getX() + .5,
                    plan.sourceY + Math.signum(plan.targetY - plan.sourceY) * offset, plan.spec.centre().getZ() + .5);
            if (entity.position().distanceTo(checkpointPose) > 1e-5)
            {
                if (index < state.created && !state.allowMissingRecovery)
                    throw new IllegalStateException("Persisted entity/control pose epochs disagree; no occupant teleport, explicit recovery required");
                // Full route occupancy and source inverse have already been
                // checked. Rehydrate only the exact persisted moving owner.
                entity.setPos(checkpointPose.x, checkpointPose.y, checkpointPose.z);
                entity.xo = entity.getX(); entity.yo = entity.getY(); entity.zo = entity.getZ();
            }
            return entity;
        }

        Tokyo3RetractionDirector.Motion observedMotion()
        {
            if (!java.util.Set.of("SPAWN", "READY", "MOVE", "PLACE", "COVER", "FAULT", "REPLAY_OPEN", "REPLAY_DETACH").contains(state.phase)
                    || loadingPlans || plans.size() != towers.size())
                return Tokyo3RetractionDirector.Motion.UNAVAILABLE;
            double minimum = Double.POSITIVE_INFINITY, maximum = 0, retractionSum = 0;
            int observed = 0;
            for (Plan plan : plans)
            {
                // Recovered owners can already be resident before SPAWN has
                // rebuilt the runtime map. Read their original UUID only.
                Entity entity = entities.get(plan.spec.index());
                if (entity == null) entity = level.getEntity(plan.owner);
                if (entity == null || !entity.isAlive() || !entity.getUUID().equals(plan.owner)
                        || !entity.getTags().contains(ownerTag())
                        || !entity.getPersistentData().hasUUID("R45CityJourney")
                        || !entity.getPersistentData().getUUID("R45CityJourney").equals(state.journey)) continue;
                double signed = (entity.getY() - plan.sourceY) * Math.signum(plan.targetY - plan.sourceY);
                double route = Math.abs(plan.targetY - plan.sourceY);
                if (!Double.isFinite(signed) || signed < -1e-5 || signed > route + 1e-5) continue;
                double metres = Math.max(0, Math.min(route, signed));
                retractionSum += Math.max(0, Math.min(1, (plan.spec.centre().getY() - entity.getY())
                        / (double) (plan.spec.centre().getY() - plan.spec.retractedY())));
                minimum = Math.min(minimum, metres); maximum = Math.max(maximum, metres); observed++;
            }
            return new Tokyo3RetractionDirector.Motion(state.journeyTargetDepth > state.journeySourceDepth,
                    observed == 0 ? 0 : minimum, maximum, observed, towers.size(),
                    observed == towers.size() ? retractionSum / observed : -1);
        }

        void move() throws Exception
        {
            occupied = occupied();
            if (occupied) { stopEntities(); return; }
            int maximum = 0;
            for (Plan plan : plans) maximum = Math.max(maximum, duration(plan) + motionDelay(plan, state.motionProfile, origin));
            int nextTick = Math.min(maximum, state.motionTick + 1);
            Map<Integer, Vec3> targets = new HashMap<>();
            for (var entry : entities.entrySet())
            {
                Plan plan = plans.get(entry.getKey()); Entity entity = entry.getValue();
                if (!entity.isAlive() || entity.getVehicle() != null) throw new IllegalStateException("Original rigid cargo owner disappeared/mounted");
                double delta = Math.abs(plan.targetY - plan.sourceY) * motionFraction(plan, nextTick, state.motionProfile, origin);
                double y = plan.sourceY + Math.signum(plan.targetY - plan.sourceY) * delta;
                Vec3 target = new Vec3(plan.spec.centre().getX() + .5, y, plan.spec.centre().getZ() + .5);
                if (entity.position().distanceTo(target) > .500001) throw new IllegalStateException("Cargo/control pose epochs disagree; explicit recovery required");
                if (CityCreateBridgeR45.blockedByTerrain(entity, target, Math.abs(y - plan.targetY) < 1e-6))
                { recordFirstTerrainBlock(plan, entity, target, nextTick); occupied = true; stopEntities(); return; }
                targets.put(entry.getKey(), target);
            }
            state.motionTick = nextTick;
            state.progress = fraction(nextTick, maximum);
            for (var entry : targets.entrySet()) CityCreateBridgeR45.move(entities.get(entry.getKey()), entry.getValue());
            if (nextTick >= maximum) { state.phase = "PLACE"; state.index = state.cursor = 0; stopEntities(); persist(); }
        }

        void recordFirstTerrainBlock(Plan plan, Entity entity, Vec3 target, int requestedTick) throws Exception
        {
            if (firstTerrainBlockedOutput == null || firstTerrainBlockedRecorded) return;
            JsonObject fact = CityCreateBridgeR45.stockBlockedFact(entity, target);
            fact.addProperty("schema", "projectseele.city-first-actual-stock-blocked-fact-r45.v1");
            fact.addProperty("journey_uuid", state.journey.toString()); fact.addProperty("index", plan.spec.index());
            fact.addProperty("saved_motion_tick", state.motionTick); fact.addProperty("requested_motion_tick", requestedTick);
            fact.addProperty("source_y", plan.sourceY); fact.addProperty("target_y", plan.targetY);
            Files.createDirectories(firstTerrainBlockedOutput.getParent());
            Files.writeString(firstTerrainBlockedOutput, fact.toString(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            firstTerrainBlockedRecorded = true; // The original boolean/pose/motion fact survives any later localization failure.
            try
            {
                JsonObject localization = CityCreateBridgeR45.locateStockWorldBlocker(entity, target);
                localization.addProperty("journey_uuid", state.journey.toString()); localization.addProperty("index", plan.spec.index());
                Path path = firstTerrainBlockedOutput.resolveSibling(firstTerrainBlockedOutput.getFileName() + ".faces.json");
                Files.writeString(path, localization.toString(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            }
            catch (Exception failure)
            {
                JsonObject error = new JsonObject(); error.addProperty("error", failure.toString()); error.addProperty("blocker_localization_complete", false);
                Path path = firstTerrainBlockedOutput.resolveSibling(firstTerrainBlockedOutput.getFileName() + ".localization_error.json");
                Files.writeString(path, error.toString(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            }
        }

        void reconcile(long began) throws Exception
        {
            if (plans.size() != towers.size()) throw new IllegalStateException("Incomplete durable inverse set; no world placements allowed");
            // Recovery collapses the ordered open/detach/place/cover journal
            // to per-coordinate initial/final states. Repeated ground cells
            // may already have a later committed cover, not just AIR.
            int changed = 0, scanned = 0;
            while (state.index < plans.size() && changed < WORK_LIMIT && scanned < WORK_LIMIT && System.nanoTime() - began < WORK_NANOS)
            {
                Plan plan = plans.get(state.index);
                if (currentReconcileFold == null)
                {
                    if (pendingFold == null)
                    {
                        int index = state.index; Path original = planPath(index);
                        UUID journey = state.journey; int from = state.journeySourceDepth, to = state.journeyTargetDepth;
                        reconcileFoldIndex = index;
                        pendingFold = journalReader.submit(() ->
                        {
                            try
                            {
                                CompoundTag data = NbtIo.readCompressed(original.toFile());
                                if (!world.equals(data.getString("WorldUUID")) || data.getLong("Origin") != origin.asLong()
                                        || !journey.equals(data.getUUID("Journey")) || data.getInt("Index") != index)
                                    throw new IllegalStateException("Foreign recovery journal Fold authority");
                                Plan originalPlan = Plan.load(data); originalPlan.validate(plan.spec, from, to, plan.owner);
                                originalPlan.validateOperationSequence(); return originalPlan.fold();
                            }
                            catch (Exception failure) { throw new java.util.concurrent.CompletionException(failure); }
                        });
                        return;
                    }
                    if (!pendingFold.isDone()) return;
                    if (reconcileFoldIndex != state.index) throw new IllegalStateException("Recovery Fold index changed while waiting; preserve inverse");
                    currentReconcileFold = pendingFold.join(); pendingFold = null;
                }
                List<Fold> folded = currentReconcileFold;
                if (state.cursor >= folded.size()) { state.index++; state.cursor = 0; clearReconcileFold(); continue; }
                Fold operation = folded.get(state.cursor++); scanned++;
                Image actual = Image.read(level, operation.pos);
                Image desired = state.rollback ? operation.initial : operation.finalImage;
                if (actual.equals(desired)) continue;
                if (!operation.known.contains(actual)) throw new IllegalStateException("Unknown fullNBT during recovery at " + operation.pos);
                desired.write(level, operation.pos); changed++; actualWrites++;
            }
            if (state.index == plans.size())
            {
                // Recovery resumes at a static authoritative endpoint. It
                // never teleports an occupant or duplicates moving inventory.
                if (System.nanoTime() - began >= WORK_NANOS) { checkpoint(); return; }
                if (!finishEndpointOwners(true, began)) { checkpoint(); return; }
                entities.clear(); state.phase = "FLUSH"; state.index = state.cursor = 0;
            }
            checkpoint();
        }

        void clearReconcileFold()
        {
            if (pendingFold != null) pendingFold.cancel(false);
            pendingFold = null; currentReconcileFold = null; reconcileFoldIndex = -1;
        }

        boolean finishEndpointOwners(boolean recovery, long began) throws Exception
        {
            if (endpointFinalizer == null)
            {
                List<EndpointOwner> owners = new ArrayList<>();
                for (Plan plan : plans)
                {
                    Entity entity = recovery ? level.getEntity(plan.owner) : entities.get(plan.spec.index());
                    if (entity == null)
                    {
                        if (!recovery) throw new IllegalStateException("Original endpoint owner missing before complete verification");
                        continue;
                    }
                    owners.add(new EndpointOwner(plan, entity));
                }
                endpointFinalizer = new CityEndpointFinalizerR51<>(owners);
            }
            // Keep COVER/RECONCILE and their complete original WAL unchanged.
            // A restart already replays RECONCILE from index zero, where an
            // owner removed after exact endpoint placement may be absent.
            // Check remaining controller time before each owner and cap each
            // tick's work/removals. The indivisible stock save/verify can
            // itself exceed WORK_NANOS.
            return endpointFinalizer.step(owner ->
            {
                Entity entity = owner.entity;
                if (!entity.isAlive() || !entity.getUUID().equals(owner.plan.owner)
                        || level.getEntity(owner.plan.owner) != entity || !ownsActor(entity))
                    throw new IllegalStateException("Original endpoint owner authority changed before removal");
                CityCreateBridgeR45.verify(entity, owner.plan.cargo());
            }, owner -> owner.entity.discard(), ENDPOINT_OWNER_LIMIT,
                    () -> System.nanoTime() - began < WORK_NANOS);
        }

        void commit() throws Exception
        {
            clearReconcileFold();
            endpointFinalizer = null;
            meshSettleFrom = -1;
            int endpoint = state.rollback ? state.journeySourceDepth : state.journeyTargetDepth;
            int queued = state.queued;
            state.depth = state.target = endpoint; state.phase = "IDLE";
            state.queued = queued >= 0 && queued != endpoint ? queued : -1; state.queueFault = "";
            state.index = state.cursor = 0; persist(); claim(false);
            ProjectSeele.LOGGER.info("R45 rigid city endpoint={} objects={} writes={} peakWork={}ms peakMotion={}ms nativeFlush={}ms fullNBT=true",
                    endpoint, towers.size(), actualWrites, peakWorkNanos / 1e6, peakMotionNanos / 1e6, endpointFlushNanos / 1e6);
            ProjectSeele.LOGGER.info("R45 rigid city WAL preflight={}ms encode={}ms durableIO={}ms reload={}ms ledgerIO={}ms",
                    walPreflightNanos / 1e6, walSerializationNanos / 1e6, walIoNanos / 1e6, journalLoadNanos / 1e6, ledgerIoNanos / 1e6);
            plans.clear();
            // The next trip is durable IDLE intent. Its occupancy/backend
            // preflight happens on later ticks and cannot fault this commit.
        }

        void syncEndpointMetadata()
        {
            int endpoint = state.rollback ? state.journeySourceDepth : state.journeyTargetDepth;
            for (var tower : towers) if (tower.core() != null)
            {
                BlockState core = level.getBlockState(tower.core());
                if (!core.is(ModBlocks.RETRACTABLE_BUILDING_CORE.get())) throw new IllegalStateException("Fixed core migration identity changed");
                level.setBlock(tower.core(), core.setValue(RetractableBuildingCoreBlock.ARMED, endpoint > 0), Block.UPDATE_CLIENTS);
            }
            Tokyo3RetractionSavedData.get(level).put(new Tokyo3RetractionSavedData.StoredDistrict(origin, endpoint, endpoint, level.getGameTime()));
        }

        String ownerTag() { return FacilityVisibilityR54.TOWER_TAG + world + "/" + origin.asLong(); }

        boolean occupied()
        {
            if (!NervTraversalPolicyR53.strict(level)) return false;
            for (var spec : towers)
            {
                AABB volume = route(spec).inflate(.01);
                if (!level.getEntities((Entity) null, volume, actor -> !ownsActor(actor)
                        && !(actor instanceof com.projectseele.entity.NervArmamentStationEntity station && station.towerR64() >= 0)).isEmpty()) return true;
            }
            return false;
        }

        boolean ownsActor(Entity actor)
        {
            return ownerIds.contains(actor.getUUID()) && actor.getTags().contains(ownerTag())
                    && actor.getPersistentData().hasUUID("R45CityJourney")
                    && state.journey.equals(actor.getPersistentData().getUUID("R45CityJourney"));
        }

        AABB route(CityRigidTopologyR45.Tower spec)
        {
            return new AABB(spec.centre().getX() + spec.minX(), spec.retractedY(), spec.centre().getZ() + spec.minZ(),
                    spec.centre().getX() + spec.maxX() + 1, spec.centre().getY() + spec.height() + 4, spec.centre().getZ() + spec.maxZ() + 1);
        }

        boolean resident()
        {
            if (claimed != chunks.size()) return false;
            for (ChunkPos chunk : chunks)
                if (!level.hasChunk(chunk.x, chunk.z) || !level.areEntitiesLoaded(chunk.toLong())) return false;
            return true;
        }

        void claim(boolean acquire)
        {
            if (acquire)
            {
                int end = Math.min(chunks.size(), claimed + 12);
                for (; claimed < end; claimed++)
                {
                    ChunkPos pos = chunks.get(claimed); level.getChunkSource().addRegionTicket(TICKET, pos, 2, pos);
                }
            }
            else { for (int i = 0; i < claimed; i++) { ChunkPos pos = chunks.get(i); level.getChunkSource().removeRegionTicket(TICKET, pos, 2, pos); } claimed = 0; }
        }

        void stopEntities() throws Exception { for (Entity entity : entities.values()) if (entity.isAlive()) CityCreateBridgeR45.stop(entity); }

        CompoundTag ledgerRoot(String phase)
        {
            CompoundTag tag = state.save(); tag.putString("Phase", phase); tag.putInt("Version", 1);
            tag.putString("WorldUUID", world); tag.putLong("Origin", origin.asLong());
            CompoundTag root = new CompoundTag(); root.put("data", tag); NbtUtils.addCurrentDataVersion(root);
            return root;
        }

        void enterMoveWhenDurable() throws Exception
        {
            if (preparedMove == null)
            {
                CompoundTag snapshot = ledgerRoot("MOVE");
                preparedMove = CompletableFuture.supplyAsync(() -> {
                    long began = System.nanoTime();
                    try { return new ForcedCheckpoint(writePending(file, snapshot), System.nanoTime() - began); }
                    catch (IOException failure) { throw new java.util.concurrent.CompletionException(failure); }
                });
                return;
            }
            if (!preparedMove.isDone()) return;
            ForcedCheckpoint ready = preparedMove.join();
            preparedMove = null;
            // Only the server thread publishes a ledger or starts moving its owners.
            long began = System.nanoTime();
            publish(ready.path(), file);
            state.phase = "MOVE"; observePhaseTiming();
            ledgerIoNanos += ready.writeNanos() + System.nanoTime() - began; lastPersistTick = level.getGameTime(); lastPersistPhase = state.phase;
        }

        void persist() throws Exception
        {
            if (preparedMove != null)
            {
                // A reversal, fault, or server stop supersedes the uncommitted READY snapshot.
                // Its writer owns only a unique temporary file and cannot overwrite this record.
                preparedMove.thenAccept(ready -> {
                    try { Files.deleteIfExists(ready.path()); }
                    catch (IOException failure) { ProjectSeele.LOGGER.warn("Could not remove unpublished city checkpoint {}", ready, failure); }
                });
                preparedMove = null;
            }
            observePhaseTiming();
            long began = System.nanoTime();
            atomic(file, ledgerRoot(state.phase));
            ledgerIoNanos += System.nanoTime() - began; lastPersistTick = level.getGameTime(); lastPersistPhase = state.phase;
        }

        void observePhaseTiming()
        {
            if (observedPhase.equals(state.phase)) return;
            long now = System.nanoTime();
            if (!observedPhase.isEmpty()) phaseTotalsNanos.merge(observedPhase, now - phaseStartedNanos, Long::sum);
            observedPhase = state.phase; phaseStartedNanos = now;
        }

        void checkpoint() throws Exception
        {
            // All images are already durable. An older partial cursor is safe:
            // restart replays known before/after images from index zero. Every
            // phase transition and first WorldTouched barrier remains forced.
            // The cursor inside a phase is not written: loading discards it and
            // starts the phase again, so writing it every second bought nothing
            // for its fsync on the server thread.
            if (!state.phase.equals(lastPersistPhase) || lastPersistTick == Long.MIN_VALUE) persist();
        }
    }

    private record EndpointOwner(Plan plan, Entity entity) {}
    private record ForcedCheckpoint(Path path, long writeNanos) {}

    private static int duration(Plan plan)
    {
        int ticks = Math.max(20, (int) Math.ceil(Math.abs(plan.targetY - plan.sourceY) / SPEED));
        return ticks + (ticks & 1);
    }

    private static int motionDelay(Plan plan, String profile, BlockPos origin)
    { return CityRegionalMotionR54.PROFILE.equals(profile) ? CityRegionalMotionR54.delay(plan.spec.centre().getX()-origin.getX(), plan.spec.centre().getZ()-origin.getZ()) : 0; }

    private static double motionFraction(Plan plan, int tick, String profile, BlockPos origin)
    { return fraction(tick - motionDelay(plan, profile, origin), duration(plan)); }

    private static double fraction(int tick, int duration)
    {
        double t = Math.max(0, Math.min(duration, tick));
        int ramp = Math.min(RAMP_TICKS, duration / 4);
        double normalisation = duration - ramp;
        if (t <= ramp) return t * t / (2D * ramp * normalisation);
        if (t >= duration - ramp)
        {
            double remaining = duration - t;
            return 1D - remaining * remaining / (2D * ramp * normalisation);
        }
        return (t - ramp / 2D) / normalisation;
    }

    private static BlockState hatch(CityRigidTopologyR45.Tower spec, int x, int z)
    {
        if (spec.index() < 93)
        {
            var legacy = ThirdTokyoSurfaceBuilder.movableBuildings().get(spec.index());
            return ThirdTokyoSurfaceBuilder.retractedHatchStateR44(x, z,
                    new ThirdTokyoSurfaceBuilder.TowerSpec(legacy.x(), legacy.z(), spec.height(), spec.half(), legacy.outerWard(), true));
        }
        boolean rim = x == spec.minX() || x == spec.maxX() || z == spec.minZ() || z == spec.maxZ();
        boolean seam = Math.floorMod(x - spec.minX(), 5) == 0 || Math.floorMod(z - spec.minZ(), 5) == 0;
        return (rim ? Blocks.POLISHED_DEEPSLATE : seam ? Blocks.IRON_BLOCK : Blocks.GRAY_CONCRETE).defaultBlockState();
    }

    private static final class State
    {
        String phase = "IDLE", fault = "", faultPhase = "", queueFault = "";
        String motionProfile = "c1_trapezoid_v1";
        int depth, target, queued = -1, index, cursor, savedPlans, created, motionTick;
        int journeySourceDepth, journeyTargetDepth;
        final List<String> journalEntries = new ArrayList<>();
        double progress;
        UUID journey = UUID.randomUUID();
        boolean rollback, worldTouched, allowMissingRecovery;
        CompoundTag previousCommittedLedgerR48=new CompoundTag();
        CompoundTag save()
        {
            CompoundTag tag = new CompoundTag(); tag.putString("Phase", phase); tag.putString("Fault", fault);
            tag.putInt("Depth", depth); tag.putInt("Target", target); tag.putInt("Queued", queued);
            tag.putString("QueueFault", queueFault);
            tag.putInt("Index", index); tag.putInt("Cursor", cursor); tag.putInt("SavedPlans", savedPlans);
            tag.putDouble("Progress", progress); tag.putUUID("Journey", journey); tag.putBoolean("Rollback", rollback);
            tag.putBoolean("WorldTouched", worldTouched); tag.putString("FaultPhase", faultPhase);
            tag.putInt("Created", created); tag.putBoolean("AllowMissingRecovery", allowMissingRecovery);
            tag.putInt("JourneySourceDepth", journeySourceDepth); tag.putInt("JourneyTargetDepth", journeyTargetDepth);
            ListTag entries = new ListTag(); for (String entry : journalEntries) entries.add(net.minecraft.nbt.StringTag.valueOf(entry));
            tag.put("JournalEntries", entries);
            tag.putInt("MotionTick", motionTick); tag.putString("MotionProfile", motionProfile);
            if(!previousCommittedLedgerR48.isEmpty())tag.put("PreviousCommittedLedgerR48",previousCommittedLedgerR48.copy());
            return tag;
        }
        static State load(CompoundTag tag)
        {
            State s = new State(); s.phase = tag.getString("Phase"); s.fault = tag.getString("Fault");
            s.depth = tag.getInt("Depth"); s.target = tag.getInt("Target"); s.queued = tag.getInt("Queued");
            s.queueFault = tag.getString("QueueFault");
            s.index = tag.getInt("Index"); s.cursor = tag.getInt("Cursor"); s.savedPlans = tag.getInt("SavedPlans");
            s.progress = tag.getDouble("Progress"); s.journey = tag.getUUID("Journey"); s.rollback = tag.getBoolean("Rollback"); s.worldTouched = tag.getBoolean("WorldTouched");
            s.faultPhase = tag.getString("FaultPhase"); s.created = tag.getInt("Created"); s.allowMissingRecovery = tag.getBoolean("AllowMissingRecovery");
            s.motionTick = tag.getInt("MotionTick");
            s.motionProfile = tag.contains("MotionProfile") ? tag.getString("MotionProfile") : "c1_trapezoid_v1";
            s.previousCommittedLedgerR48=tag.getCompound("PreviousCommittedLedgerR48").copy();
            s.journeySourceDepth = tag.contains("JourneySourceDepth") ? tag.getInt("JourneySourceDepth") : s.depth;
            s.journeyTargetDepth = tag.contains("JourneyTargetDepth") ? tag.getInt("JourneyTargetDepth") : s.target;
            if (tag.contains("JournalEntries", Tag.TAG_LIST))
            {
                ListTag entries = tag.getList("JournalEntries", Tag.TAG_STRING);
                for (int i = 0; i < entries.size(); i++) s.journalEntries.add(entries.getString(i));
            }
            else
            {
                // Old saves retain their journal files and identity; only the receipt format changes.
                for (int i = 0; i < CityLowriseAddonR48.journalCount(tag); i++) s.journalEntries.add(i + ".dat");
            }
            if (s.worldTouched && !s.phase.equals("IDLE") && !s.motionProfile.equals("c1_trapezoid_v1") && !s.motionProfile.equals(CityRegionalMotionR54.PROFILE))
                throw new IllegalStateException("Previous rigid trajectory requires explicit saved-control migration");
            return s;
        }
        void validate(int objects)
        {
            if (!java.util.Set.of("IDLE", "PREPARE", "WAL_WAIT", "OPEN", "DETACH", "REPLAY_OPEN", "REPLAY_DETACH", "SPAWN", "READY", "MOVE", "PLACE", "COVER", "RECONCILE", "FLUSH", "COMMIT", "FAULT").contains(phase)
                    || (depth != 0 && depth != 312) || (target != 0 && target != 312)
                    || (journeySourceDepth != 0 && journeySourceDepth != 312) || (journeyTargetDepth != 0 && journeyTargetDepth != 312)
                    || (queued != -1 && queued != 0 && queued != 312) || index < 0 || index > objects || cursor < 0
                    || savedPlans < 0 || savedPlans > objects || created < 0 || created > objects || motionTick < 0
                    || !Double.isFinite(progress) || progress < 0 || progress > 1)
                throw new IllegalStateException("Invalid persistent city transaction coordinates or phase");
            if (!phase.equals("IDLE") && (worldTouched || !java.util.Set.of("PREPARE", "WAL_WAIT", "FAULT").contains(phase))
                    && journalEntries.size() != savedPlans)
                throw new IllegalStateException("Incomplete durable original journal entry list");
            if (worldTouched && !phase.equals("IDLE") && (savedPlans != objects || journeySourceDepth == journeyTargetDepth
                    || phase.equals("PREPARE") || phase.equals("WAL_WAIT")))
                throw new IllegalStateException("World mutation requires the full96 immutable original inverse set");
            for (int i = 0; i < journalEntries.size(); i++)
                if (!journalEntries.get(i).equals(i + ".dat")) throw new IllegalStateException("Invalid journal object index");
        }
    }

    private static final class Plan
    {
        final CityRigidTopologyR45.Tower spec;
        final UUID owner;
        final int sourceY, targetY;
        final Map<Long, Image> cells = new LinkedHashMap<>();
        final List<Write> open = new ArrayList<>(), detach = new ArrayList<>(), place = new ArrayList<>(), cover = new ArrayList<>();
        List<Fold> folded;
        CityCreateCargoR45.Cargo cachedCargo;
        int groundContract = 2, initialWorldImageCount;
        Plan(CityRigidTopologyR45.Tower spec, int sourceDepth, int targetDepth, UUID owner)
        {
            this.spec = spec; this.owner = owner;
            sourceY = sourceDepth == 0 ? spec.centre().getY() : spec.retractedY();
            targetY = targetDepth == 0 ? spec.centre().getY() : spec.retractedY();
        }
        List<Write> operations(int stage) { return switch (stage) { case 0 -> open; case 1 -> detach; case 2 -> place; case 3 -> cover; default -> throw new IllegalStateException(); }; }
        CityCreateCargoR45.Cargo cargo()
        {
            if (cachedCargo != null) return cachedCargo;
            Map<BlockState, CompoundTag> states = new HashMap<>();
            CompoundTag building = new CompoundTag(); building.putLong("Centre", spec.centre().asLong());
            building.putInt("Half", spec.half()); building.putInt("Height", spec.height()); building.putBoolean("FixedStreetCore", false);
            CompoundTag footprint = new CompoundTag(); footprint.putInt("MinX", spec.minX()); footprint.putInt("MaxX", spec.maxX());
            footprint.putInt("MinZ", spec.minZ()); footprint.putInt("MaxZ", spec.maxZ()); building.put("R45Footprint", footprint);
            ListTag list = new ListTag(); int count = 0;
            for (var entry : cells.entrySet())
            {
                CompoundTag cell = entry.getValue().save(states); cell.remove("Data"); cell.putLong("Pos", entry.getKey());
                if (entry.getValue().nbt != null) { cell.put("NBT", entry.getValue().nbt.copy()); count++; }
                list.add(cell);
            }
            building.put("Cargo", list); return cachedCargo = new CityCreateCargoR45.Cargo(building, cells.size(), count);
        }
        List<Fold> fold()
        {
            if (folded != null) return folded;
            Map<Long, Fold> rows = new LinkedHashMap<>();
            for (int i = 0; i < 4; i++) for (Write op : operations(i))
            {
                Fold row = rows.computeIfAbsent(op.pos.asLong(), ignored -> new Fold(op.pos, op.before));
                row.known.add(op.before); row.known.add(op.after); row.finalImage = op.after;
            }
            return folded = new ArrayList<>(rows.values());
        }
        void validateOperationSequence()
        {
            Map<Long, Image> previous = new HashMap<>();
            Map<Long, Image> initial = groundContract == 2 ? new LinkedHashMap<>() : null;
            for (int stage = 0; stage < 4; stage++) for (Write operation : operations(stage))
            {
                if (initial != null) initial.putIfAbsent(operation.pos.asLong(), operation.before);
                Image before = previous.put(operation.pos.asLong(), operation.after);
                if (before != null && !before.equals(operation.before))
                    throw new IllegalStateException("Original operation images are discontinuous at " + operation.pos);
            }
            if (initial != null && initialWorldImageCount != initial.size())
                throw new IllegalStateException("Incomplete initial source/destination images");
        }

        CompoundTag save()
        {
            Map<BlockState, CompoundTag> states = new HashMap<>();
            CompoundTag tag = new CompoundTag(); tag.putUUID("Owner", owner); tag.putInt("SourceY", sourceY); tag.putInt("TargetY", targetY);
            tag.putLong("Centre", spec.centre().asLong()); tag.putInt("Index", spec.index()); tag.putString("Kind", spec.kind());
            tag.putInt("Height", spec.height()); tag.putInt("Half", spec.half()); tag.putInt("RetractedY", spec.retractedY());
            tag.putInt("MinX", spec.minX()); tag.putInt("MaxX", spec.maxX()); tag.putInt("MinZ", spec.minZ()); tag.putInt("MaxZ", spec.maxZ());
            tag.putInt("GroundContract", groundContract); tag.putInt("InitialWorldImageCount", initialWorldImageCount);
            tag.putLong("IdentityCentre", spec.identityCentre().asLong());
            if (spec.core() != null) tag.putLong("Core", spec.core().asLong()); tag.putLongArray("Anchors", spec.fixedAnchors());
            ListTag list = new ListTag(); cells.forEach((key, value) -> { CompoundTag cell = value.save(states); cell.putLong("Pos", key); list.add(cell); }); tag.put("Cells", list);
            for (int stage = 0; stage < 4; stage++) { ListTag ops = new ListTag(); for (Write op : operations(stage)) ops.add(op.save(states)); tag.put("Ops" + stage, ops); }
            return tag;
        }
        static Plan load(CompoundTag tag)
        {
            var spec = new CityRigidTopologyR45.Tower(tag.getInt("Index"), tag.getString("Kind"), BlockPos.of(tag.getLong("Centre")), tag.getInt("Height"), tag.getInt("Half"),
                    tag.contains("Core") ? BlockPos.of(tag.getLong("Core")) : null, tag.getLongArray("Anchors"), tag.getInt("MinX"), tag.getInt("MaxX"), tag.getInt("MinZ"), tag.getInt("MaxZ"), tag.getInt("RetractedY"),
                    BlockPos.of(tag.getLong(tag.contains("IdentityCentre") ? "IdentityCentre" : "Centre")));
            Plan p = new Plan(spec, tag.getInt("SourceY") == spec.centre().getY() ? 0 : 312, tag.getInt("TargetY") == spec.centre().getY() ? 0 : 312, tag.getUUID("Owner"));
            p.groundContract = tag.contains("GroundContract") ? tag.getInt("GroundContract") : 1;
            p.initialWorldImageCount = tag.getInt("InitialWorldImageCount");
            if (p.groundContract != 1 && p.groundContract != 2) throw new IllegalStateException("Unknown complete Ground plan contract");
            if (tag.getInt("SourceY") != p.sourceY || tag.getInt("TargetY") != p.targetY)
                throw new IllegalStateException("Journal source/target Y is not an explicit original endpoint");
            for (Tag raw : tag.getList("Cells", Tag.TAG_COMPOUND))
            {
                CompoundTag cell = (CompoundTag) raw;
                if (p.cells.put(cell.getLong("Pos"), Image.load(cell)) != null) throw new IllegalStateException("Duplicate journal cargo position");
            }
            for (int stage = 0; stage < 4; stage++) for (Tag raw : tag.getList("Ops" + stage, Tag.TAG_COMPOUND)) p.operations(stage).add(Write.load((CompoundTag) raw));
            return p;
        }
        void validate(CityRigidTopologyR45.Tower expected, int from, int to, UUID expectedOwner)
        {
            if (spec.index() != expected.index() || !spec.kind().equals(expected.kind()) || !spec.centre().equals(expected.centre())
                    || spec.height() != expected.height() || spec.half() != expected.half() || !java.util.Objects.equals(spec.core(), expected.core())
                    || !java.util.Arrays.equals(spec.fixedAnchors(), expected.fixedAnchors()) || spec.minX() != expected.minX()
                    || spec.maxX() != expected.maxX() || spec.minZ() != expected.minZ() || spec.maxZ() != expected.maxZ()
                    || spec.retractedY() != expected.retractedY() || !spec.identityCentre().equals(expected.identityCentre()) || !owner.equals(expectedOwner)
                    || sourceY != (from == 0 ? spec.centre().getY() : spec.retractedY())
                    || targetY != (to == 0 ? spec.centre().getY() : spec.retractedY()) || cells.isEmpty())
                throw new IllegalStateException("Full journal footprint/controller/anchor/UUID authority changed");
            for (var cell : cells.entrySet())
            {
                BlockPos p = BlockPos.of(cell.getKey()); Image image = cell.getValue();
                if (p.getX() < spec.minX() || p.getX() > spec.maxX() || p.getZ() < spec.minZ() || p.getZ() > spec.maxZ()
                        || p.getY() < 0 || p.getY() > spec.height() + 3 || image.state.hasBlockEntity() != (image.nbt != null))
                    throw new IllegalStateException("Journal cargo leaves its full owned frame or loses BE metadata");
                if (image.nbt != null && !image.equals(image.at(p.offset(spec.centre().getX(), sourceY, spec.centre().getZ()))))
                    throw new IllegalStateException("Original complete BE coordinates changed in cargo journal");
            }
            int ground = (spec.maxX() - spec.minX() + 1) * (spec.maxZ() - spec.minZ() + 1);
            boolean mustOpenGround = to == 0 || groundContract == 2 && sourceY > 80 && targetY < 80;
            if (detach.size() != cells.size() || place.size() != cells.size() || open.size() != (mustOpenGround ? ground : 0)
                    || cover.size() != (to == 312 || CityLowriseAddonR48.retainsRaisedStreetCover(spec) ? ground : 0))
                throw new IllegalStateException("Journal does not contain complete source/target/ground operations");
            for (int stage = 0; stage < 4; stage++)
            {
                java.util.Set<Long> seen = new java.util.HashSet<>();
                for (Write op : operations(stage))
                {
                    if (!seen.add(op.pos.asLong())) throw new IllegalStateException("Duplicate journal operation");
                    int x = op.pos.getX() - spec.centre().getX(), z = op.pos.getZ() - spec.centre().getZ();
                    if (x < spec.minX() || x > spec.maxX() || z < spec.minZ() || z > spec.maxZ())
                        throw new IllegalStateException("Journal operation crosses facility ownership");
                    if (stage == 1 || stage == 2)
                    {
                        int base = stage == 1 ? sourceY : targetY;
                        Image image = cells.get(new BlockPos(x, op.pos.getY() - base, z).asLong());
                        if (image == null || stage == 1 && (!op.before.equals(image) || !op.after.equals(Image.AIR))
                                || stage == 2 && !op.after.equals(image.at(op.pos)))
                            throw new IllegalStateException("Journal cargo/image operation is not the exact captured inverse");
                    }
                    else
                    {
                        Image groundImage = new Image(hatch(spec, x, z), null);
                        if (op.pos.getY() != 80 || stage == 0 && (!op.before.equals(groundImage) || !op.after.equals(Image.AIR))
                                || stage == 3 && (!op.before.equals(Image.AIR) || !op.after.equals(groundImage)))
                            throw new IllegalStateException("Journal hatch operation is not its full owned ground image");
                    }
                }
            }
        }
    }

    private record Image(BlockState state, CompoundTag nbt)
    {
        static final Image AIR = new Image(Blocks.AIR.defaultBlockState(), null);
        static Image read(ServerLevel level, BlockPos pos)
        {
            var chunk = level.getChunkAt(pos);
            BlockState state = chunk.getBlockState(pos);
            // Match Level's IMMEDIATE lookup even on non-BE states: this retains
            // packed/lazy pending NBT and orphaned instantiated BE semantics.
            BlockEntity entity = chunk.getBlockEntity(pos,
                    net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE);
            if (state.hasBlockEntity() && entity == null) throw new IllegalStateException("Complete source BE unavailable at " + pos);
            return state.equals(Blocks.AIR.defaultBlockState()) && entity == null ? AIR : new Image(state, entity == null ? null : entity.saveWithFullMetadata().copy());
        }
        Image at(BlockPos pos)
        {
            if (nbt == null) return this;
            CompoundTag data = nbt.copy(); data.putInt("x", pos.getX()); data.putInt("y", pos.getY()); data.putInt("z", pos.getZ()); return new Image(state, data);
        }
        void write(ServerLevel level, BlockPos pos)
        {
            level.removeBlockEntity(pos);
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            if (nbt != null)
            {
                BlockEntity entity = BlockEntity.loadStatic(pos, state, at(pos).nbt.copy());
                if (entity == null) throw new IllegalStateException("Cannot restore full cargo BE at " + pos);
                level.setBlockEntity(entity); entity.setChanged(); level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
        CompoundTag save() { CompoundTag tag = new CompoundTag(); tag.put("State", NbtUtils.writeBlockState(state)); if (nbt != null) tag.put("Data", nbt.copy()); return tag; }
        CompoundTag save(Map<BlockState, CompoundTag> states)
        {
            CompoundTag tag = new CompoundTag(); tag.put("State", states.computeIfAbsent(state, NbtUtils::writeBlockState));
            if (nbt != null) tag.put("Data", nbt.copy()); return tag;
        }
        static Image load(CompoundTag tag) { return new Image(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("State")), tag.contains("Data") ? tag.getCompound("Data").copy() : null); }
    }

    private record Write(BlockPos pos, Image before, Image after)
    {
        CompoundTag save() { CompoundTag tag = new CompoundTag(); tag.putLong("Pos", pos.asLong()); tag.put("Before", before.save()); tag.put("After", after.save()); return tag; }
        CompoundTag save(Map<BlockState, CompoundTag> states)
        {
            CompoundTag tag = new CompoundTag(); tag.putLong("Pos", pos.asLong());
            tag.put("Before", before.save(states)); tag.put("After", after.save(states)); return tag;
        }
        static Write load(CompoundTag tag) { return new Write(BlockPos.of(tag.getLong("Pos")), Image.load(tag.getCompound("Before")), Image.load(tag.getCompound("After"))); }
    }

    private static final class Fold
    {
        final BlockPos pos; final Image initial; Image finalImage; final java.util.Set<Image> known = new java.util.HashSet<>();
        Fold(BlockPos pos, Image initial) { this.pos = pos; this.initial = initial; finalImage = initial; }
    }

    private static void atomic(Path target, CompoundTag tag) throws IOException
    {
        publish(writePending(target, tag), target);
    }

    private static Path writePending(Path target, CompoundTag tag) throws IOException
    {
        Files.createDirectories(target.getParent()); Path pending = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".pending");
        try
        {
            try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(pending), 65536)
            { { def.setLevel(Deflater.BEST_SPEED); } })) { NbtIo.write(tag, output); }
            try (FileChannel file = FileChannel.open(pending, StandardOpenOption.WRITE)) { file.force(true); }
            return pending;
        }
        catch (IOException | RuntimeException | Error failure)
        {
            try { Files.deleteIfExists(pending); } catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private static void publish(Path pending, Path target) throws IOException
    {
        try { Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        finally { Files.deleteIfExists(pending); }
    }
}
