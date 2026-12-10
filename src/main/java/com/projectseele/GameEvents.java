package com.projectseele;

import com.projectseele.alarm.AngelAlarmSystem;
import com.projectseele.capability.EvaPilotCapability;
import com.projectseele.capability.EvaPilotProvider;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.RamielEntity;
import com.projectseele.event.ThirdImpactDirector;
import com.projectseele.network.ServerboundEvaVideoFramePacket;
import com.projectseele.world.MagiDeepLabBuilder;
import com.projectseele.world.NervCommandTelemetry;
import com.projectseele.world.NervCommandDisplayState;
import com.projectseele.world.NervFacilityTopologyBuilder;
import com.projectseele.world.NervOperationsConsole;
import com.projectseele.world.CommandRoomSlidingDoorDirector;
import com.projectseele.world.LiftSlidingDoorDirector;
import com.projectseele.world.NervRuntimeMaintenance;
import com.projectseele.world.S20CommandPresentationDirector;
import com.projectseele.world.S20CommandRoomRepairs;
import com.projectseele.world.S20CommandTransitDirector;
import com.projectseele.world.S20EvaPlantDirector;
import com.projectseele.world.S20PersonnelRouteDirector;
import com.projectseele.world.S20PhysicalElevatorDirector;
import com.projectseele.world.S20MovingElevatorsAdapter;
import com.projectseele.world.S20SurfaceCleanupDirector;
import com.projectseele.world.S20SurfaceTransitDirector;
import com.projectseele.world.S20SurfaceAccessGate;
import com.projectseele.world.S22FleetMigration;
import com.projectseele.world.EvaLogisticsDirector;
import com.projectseele.world.EvaMotionLabDirector;
import com.projectseele.world.EvaPilotResolver;
import com.projectseele.world.EntryPlugDirector;
import com.projectseele.world.FacilityV2ArchitectureDirector;
import com.projectseele.world.FacilityV2BuildDirector;
import com.projectseele.world.FacilityV2BootstrapDirector;
import com.projectseele.world.FacilityV2CommandInteriorDirector;
import com.projectseele.world.FacilityV2ElevatorDirector;
import com.projectseele.world.FacilityV2ProgrammeDirector;
import com.projectseele.world.FacilityV2StagedBuildDirector;
import com.projectseele.world.FacilitySchemaV2;
import com.projectseele.world.FacilityWorldPolicy;
import com.projectseele.world.GeoFrontFabricDirector;
import com.projectseele.world.NervCarrierVisuals;
import com.projectseele.world.TrainingPilotDirector;
import com.projectseele.world.IntegratedNervMapBuilder;
import com.projectseele.world.Tokyo3RetractionDirector;
import com.projectseele.world.TerminalDogmaBuilder;
import com.projectseele.world.ThirdTokyoSurfaceBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus glue: drives the Angel alarm and combat bookkeeping. */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class GameEvents
{
    private static boolean terminalDogmaSpecimenChecked;
    private static boolean facilityAmbientMobsCleared;
    private static int facilitySnowSweepCursor;
    private static final int TOKYO3_SNOW_RADIUS = 240;
    private static final int TOKYO3_SNOW_DIAMETER =
            TOKYO3_SNOW_RADIUS * 2 + 1;
    private static final int TOKYO3_SNOW_COLUMNS_PER_TICK = 512;

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event)
    {
        if (event.getEntity() instanceof Angel && event.getEntity() instanceof Mob mob
                && event.getNewTarget() instanceof ServerPlayer)
        {
            AngelAlarmSystem.engage(mob);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event)
    {
        if (event.getEntity() instanceof Angel && event.getEntity().level().getServer() != null)
        {
            AngelAlarmSystem.disengage(event.getEntity().level().getServer(), event.getEntity().getUUID());
            if (event.getSource().getEntity() instanceof ServerPlayer pilot
                    && EvaPilotResolver.controlTarget(pilot) != null)
            {
                EvaPilotCapability.awardAngelKill(pilot);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event)
    {
        // Track who the Angel managed to hurt, for the flawless-kill advancement.
        if (event.getSource().getEntity() instanceof RamielEntity ramiel
                && event.getEntity() instanceof ServerPlayer player)
        {
            ramiel.markPlayerHurt(player.getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerTickBoundary(TickEvent.ServerTickEvent event)
    {
        if (event.phase == TickEvent.Phase.START)
        {
        }
        else
        {
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END)
        {
            return;
        }
        if (EvaMotionLabDirector.tick(event.getServer()))
        {
            return;
        }
        maintainFacilityEnvironment(event.getServer());
        boolean brokenArchive =
                FacilityWorldPolicy.isReadOnlyBrokenArchive(
                        event.getServer());
        boolean cleanRebuild =
                FacilityWorldPolicy.isCleanRebuild(event.getServer());
        S22FleetMigration.tick(event.getServer());
        if (FacilityWorldPolicy.isS20Rebuild(event.getServer())
                && !FacilityWorldPolicy.isS22MigrationFrozen(
                event.getServer()))
        {
            ServerLevel r52FacilityLevel=event.getServer().getLevel(com.projectseele.world.FacilitySchemaV2.DIMENSION);
            boolean r52Claimed=r52FacilityLevel!=null&&com.projectseele.world.NervRouteRuntimeR52.claimed(r52FacilityLevel);
            boolean r52Declared=r52FacilityLevel!=null&&com.projectseele.world.NervLegacyGenerationGuardR52.retired(r52FacilityLevel);
            boolean spatialFrozen = r52Declared||
                    FacilityWorldPolicy.isSpatialPreviewFrozen(event.getServer());
            if (!r52Declared&&event.getServer().getTickCount() % 100 == 0)
            {
                MagiDeepLabBuilder.retireS20DuplicatePresentation(
                        event.getServer());
            }
            // R28 freezes architecture builders, but these two bounded
            // maintenance paths own only the three approved chair cells and
            // exact legacy Tokyo-3 roof/hatch signatures.  Keeping them
            // outside the spatial gate is what lets an immutable human-edited
            // save receive the requested runtime repairs.
            S20CommandPresentationDirector.tickRuntimePresentation(event.getServer());
            if(r52Claimed)S20CommandPresentationDirector.tick(event.getServer());
            // Same exemption, same discipline: one shot per server run over an
            // explicit coordinate list, and every cell must still hold the
            // state it was measured with.
            if(!r52Declared)S20CommandRoomRepairs.tick(event.getServer());
            if (event.getServer().getTickCount() % 20 == 0)
            {
                ServerLevel surface = event.getServer().getLevel(
                        com.projectseele.world.FacilitySchemaV2.DIMENSION);
                if (surface != null)
                {
                    Tokyo3RetractionDirector.register(surface,
                            IntegratedNervMapBuilder.tokyo3Origin(surface));
                }
            }
            if (!spatialFrozen)
            {
                S20CommandPresentationDirector.tick(event.getServer());
                S20CommandTransitDirector.tick(event.getServer());
                S20PersonnelRouteDirector.tick(event.getServer());
                S20EvaPlantDirector.tick(event.getServer());
                S20SurfaceCleanupDirector.tick(event.getServer());
                S20SurfaceTransitDirector.tick(event.getServer());
            }
            ServerLevel geoFront = event.getServer().getLevel(
                    com.projectseele.world.FacilitySchemaV2.DIMENSION);
            if (geoFront != null)
            {
                CommandRoomSlidingDoorDirector.tick(geoFront);
                com.projectseele.world.DogmaInterlocks.tick(geoFront);
                com.projectseele.world.HeavensDoor.tick(geoFront);
                if (!r52Declared&&!terminalDogmaSpecimenChecked
                        && event.getServer().getTickCount() % 100 == 0)
                {
                    terminalDogmaSpecimenChecked =
                            TerminalDogmaBuilder.repairRuntimeSpecimen(
                                    geoFront,
                                    IntegratedNervMapBuilder.geoFrontOrigin());
                }
                for (S20PhysicalElevatorDirector.LiftSpec lift
                        : S20PhysicalElevatorDirector.s20Lifts(geoFront))
                {
                    /*
                     * The continuous-cage adapter is the sole owner of every
                     * S20 personnel shaft once Moving Elevators is present.
                     * A controller needs one server tick to join its group;
                     * falling through during that bootstrap frame lets the
                     * retired block copier overwrite the controller and makes
                     * Moving Elevators dereference a missing group on remove.
                    */
                    S20MovingElevatorsAdapter.reconcile(geoFront, lift);
                }
                if(!r52Declared)S20SurfaceAccessGate.tick(geoFront);
            }
            /*
             * The S20 freeze marker protects authored blocks; it must not
             * disable runtime command-room video.  Screen visibility,
             * capture demand and dummy/human pilot feeds do not write map
             * geometry, and operators still need them while the static
             * recovery world is locked against builders.
             */
            TrainingPilotDirector.tickFeeds(event.getServer());
        }
        else if (cleanRebuild && !brokenArchive)
        {
            FacilityV2BootstrapDirector.tick(event.getServer());
            FacilityV2ArchitectureDirector.tick(event.getServer());
            FacilityV2StagedBuildDirector.tick(event.getServer());
            FacilityV2BuildDirector.tick(event.getServer());
            FacilityV2ProgrammeDirector.tick(event.getServer());
            FacilityV2CommandInteriorDirector.tick(event.getServer());
            GeoFrontFabricDirector.tick(event.getServer());
            FacilityV2ElevatorDirector.tick(event.getServer());
        }
        else if (!brokenArchive)
        {
            /*
             * Legacy maintenance is a world generator in disguise. It is
             * legal only in ordinary pre-v2 saves, never in either the clean
             * rebuild or the archived failed rescue.
             */
            NervFacilityTopologyBuilder.tick(event.getServer());
            NervRuntimeMaintenance.tick(event.getServer());
            if (event.getServer().getTickCount()
                    % NervCommandTelemetry.REFRESH_INTERVAL_TICKS == 0)
            {
                NervCommandTelemetry.tick(event.getServer());
                if (SeeleConfig.runtimeWorldRepairEnabled())
                {
                    MagiDeepLabBuilder.tick(event.getServer());
                }
            }
            // The command room is ~195 blocks from the cages, well past a
            // client's render distance, so only the server sees both ends.
            TrainingPilotDirector.tickFeeds(event.getServer());
        }
        if (event.getServer().getTickCount() % 20 == 0)
        {
            AngelAlarmSystem.validate(event.getServer());
            ServerboundEvaVideoFramePacket.syncCaptureDemand(
                    event.getServer());
        }
        com.projectseele.world.BattleMapDirectorR66.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event)
    {
        if (event.getObject() instanceof Player)
        {
            event.addCapability(EvaPilotProvider.ID, new EvaPilotProvider());
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event)
    {
        event.getOriginal().reviveCaps();
        event.getOriginal().getCapability(EvaPilotCapability.DATA).ifPresent(oldData ->
                event.getEntity().getCapability(EvaPilotCapability.DATA).ifPresent(
                        newData -> newData.copyFrom(oldData)));
        event.getOriginal().invalidateCaps();
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
        {
            AngelAlarmSystem.syncTo(player);
            ThirdImpactDirector.syncTo(player);
            NervCommandDisplayState.syncTo(player);
            startAtHomeOnce(player);
            giveEmployeeCardOnce(player);
        }
    }

    /** Shinji's room in Misato's apartment, Comfort 17 unit 11-A-2: feet on the floor, south of his door. */
    static final double HOME_X = -50.5D, HOME_Y = 163.0D, HOME_Z = 781.5D;
    static final float HOME_YAW = 180.0F;

    /**
     * R65 owner feedback: a new game starts in Misato's apartment (11-A-2), not at the empty overworld spawn. Only a
     * player who has never played here is moved, once; a returning player keeps their place and is only marked. The
     * bedroom doorway is the initial respawn point, until the player chooses a bed.
     */
    private static void startAtHomeOnce(ServerPlayer player)
    {
        var root = player.getPersistentData();
        var kept = root.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        if (kept.getBoolean("projectseele_start_11a2_r65")) return;
        kept.putBoolean("projectseele_start_11a2_r65", true);
        root.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, kept);
        boolean fresh = player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME)) == 0;
        ServerLevel geofront = player.server.getLevel(FacilitySchemaV2.DIMENSION);
        if (!fresh || geofront == null || player.isPassenger()) return;
        BlockPos home = BlockPos.containing(HOME_X, HOME_Y, HOME_Z);
        // The revised building and earlier saves have different floor heights.
        if (geofront.getBlockState(new BlockPos(-21, 167, 772)).is(com.projectseele.registry.ModBlocks.APARTMENT_FUTON.get()))
            home = new BlockPos(-20, 167, 773);
        else if (geofront.getBlockState(new BlockPos(-24, 167, 775)).is(com.projectseele.registry.ModBlocks.APARTMENT_BED.get()))
            home = new BlockPos(-25, 167, 776);
        player.setRespawnPosition(geofront.dimension(), home, HOME_YAW, true, false);
        player.teleportTo(geofront, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, HOME_YAW, 0.0F);
        ProjectSeele.LOGGER.info("New player {} starts in apartment 11-A-2", player.getGameProfile().getName());
    }

    /**
     * R65: every pilot is NERV staff. The card gates (the spiral staff station, the surface access gates) opened
     * only for operators, since nothing in survival hands out the card; one employee card on a player's first join
     * fixes that. Kept across deaths with the persisted tag; the Terminal Dogma card stays apart.
     */
    private static void giveEmployeeCardOnce(ServerPlayer player)
    {
        var root = player.getPersistentData();
        var kept = root.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        if (kept.getBoolean("projectseele_employee_card_r65")) return;
        var card = com.projectseele.registry.ModItems.NERV_EMPLOYEE_CARD.get();
        if (!player.getInventory().contains(new net.minecraft.world.item.ItemStack(card)))
        {
            var stack = new net.minecraft.world.item.ItemStack(card);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        kept.putBoolean("projectseele_employee_card_r65", true);
        root.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, kept);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
        {
            ThirdImpactDirector.syncTo(player);
            NervCommandDisplayState.syncTo(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
        {
            ThirdImpactDirector.syncTo(player);
            NervCommandDisplayState.syncTo(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        // Client: a click on Heaven's Door is handled, so the hand swings and a held block is not placed.
        // The use packet still goes to the server, which moves the door.
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getLevel().isClientSide()
                && !event.getEntity().isSpectator()
                && com.projectseele.world.HeavensDoor.controls(event.getLevel(), event.getPos()))
        {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND
                && event.getEntity() instanceof ServerPlayer player)
        {
            if (com.projectseele.world.HeavensDoor.use(player, event.getPos()))
            {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            // These finite handlers also run at HIGHEST. Preserve their
            // actual swipe/manual input regardless of listener registration order.
            if (com.projectseele.world.SeeleConferenceAccessR47.protectedReader(player.serverLevel(), event.getPos())
                    || com.projectseele.world.FacilityDoorControlsR49.protectedReader(player.serverLevel(), event.getPos())
                    || com.projectseele.world.FacilityDoorControlsR49.ownsDoor(player.serverLevel(), event.getPos())) return;
            // Reserve the authored door's passage hold before the vanilla
            // button pulse. Keep vanilla use uncancelled for click/animation.
            if (!player.isSpectator()
                    && CommandRoomSlidingDoorDirector.handleUse(
                            player, event.getPos()))
            {
                return;
            }
            boolean cleanRebuild =
                    FacilityWorldPolicy.isCleanRebuild(player.getServer());
            boolean s20Rebuild =
                    FacilityWorldPolicy.isS20Rebuild(player.getServer());
            /*
             * Exact authored console controls outrank the deliberately broad
             * chair hit boxes.  The three ground-recovery buttons sit only
             * one block in front of the former Fuyutsuki chair; handling the
             * seat first mounted the operator instead of recalling an EVA.
             * Leave the vanilla button use uncancelled so it still clicks and
             * visibly depresses.
             */
            if (s20Rebuild && NervOperationsConsole.handleUse(
                    player, event.getPos()))
            {
                return;
            }
            if (S20CommandPresentationDirector.handleSeatUse(
                    player, event.getPos())
                    || cleanRebuild
                    && FacilityV2CommandInteriorDirector.handleSeatUse(
                    player, event.getPos()))
            {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            // Do not cancel the vanilla button use: its powered animation and
            // click sound are the physical acknowledgement for the operator.
            if (s20Rebuild)
            {
                if (S20SurfaceAccessGate.handleUse(player, event.getPos()))
                {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                    return;
                }
                if (S20MovingElevatorsAdapter.handleExternalCall(
                        player, event.getPos()))
                {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                    return;
                }
                if (S20MovingElevatorsAdapter.isMovingElevatorsBlock(
                        player.serverLevel().getBlockState(event.getPos())))
                {
                    if (S20MovingElevatorsAdapter.handleSecureUse(
                            player, event.getPos()))
                    {
                        event.setCanceled(true);
                        event.setCancellationResult(
                                InteractionResult.SUCCESS);
                    }
                    else if (S20MovingElevatorsAdapter
                            .isCabinBackingControl(
                                    player.serverLevel(), event.getPos()))
                    {
                        player.displayClientMessage(Component.translatable("message.projectseele.lift.choose"), true);
                        event.setCanceled(true);
                        event.setCancellationResult(
                                InteractionResult.SUCCESS);
                    }
                    else
                    {
                        S20MovingElevatorsAdapter.prepareDoorsBeforeUse(
                                player, event.getPos());
                    }
                    // A successful card swipe is consumed here; ordinary
                    // unlocked controls remain owned by Moving Elevators.
                    return;
                }
                boolean handled = false;
                boolean spatialFrozen = com.projectseele.world.NervLegacyGenerationGuardR52.retired(player.serverLevel())||
                        FacilityWorldPolicy.isSpatialPreviewFrozen(
                                player.getServer());
                for (S20PhysicalElevatorDirector.LiftSpec lift
                        : S20PhysicalElevatorDirector.s20Lifts(
                        player.serverLevel()))
                {
                    if (S20MovingElevatorsAdapter.owns(
                            player.serverLevel(), lift))
                    {
                        // The official cage and remote panel now own this
                        // shaft; never let a leftover legacy button wake the
                        // retired integer-step mover.
                        continue;
                    }
                    if (spatialFrozen
                            && !s20FrozenLiftRuntimeAllowed(
                                    player.getServer(),
                                    player.serverLevel(), lift))
                    {
                        continue;
                    }
                    if (S20PhysicalElevatorDirector.handleUse(
                            player, event.getPos(), lift))
                    {
                        handled = true;
                        break;
                    }
                }
                if (!handled)
                {
                    handled = NervOperationsConsole.handleUse(
                            player, event.getPos());
                }
                if (!handled)
                {
                    EvaLogisticsDirector.handleUse(player,
                            event.getPos());
                }
                return;
            }
            if (cleanRebuild)
            {
                /*
                 * Facility-v2 owns several independent physical control
                 * surfaces.  The old branch returned immediately after
                 * asking the lift director, even when the clicked block was
                 * not a lift control.  That swallowed every command-room
                 * launch key and every cage PREPARE / RECALL / STATUS key in
                 * the clean S19 world.  Route the click through the modern
                 * handlers in authority order and still leave vanilla's
                 * button animation/sound uncancelled.
                 */
                if (!FacilityV2ElevatorDirector.handleUse(
                        player, event.getPos())
                        && !NervOperationsConsole.handleUse(
                        player, event.getPos()))
                {
                    EvaLogisticsDirector.handleUse(
                            player, event.getPos());
                }
                return;
            }
            if (!NervOperationsConsole.handleUse(player, event.getPos()))
            {
                if (!EvaLogisticsDirector.handleUse(
                        player, event.getPos()))
                {
                    if (!FacilityV2ElevatorDirector.handleUse(
                            player, event.getPos())
                            && !NervFacilityTopologyBuilder.handleUse(
                            player, event.getPos()))
                    {
                        MagiDeepLabBuilder.handleUse(player, event.getPos());
                    }
                }
            }
        }
    }

    private static boolean s20FrozenLiftRuntimeAllowed(
            MinecraftServer server, ServerLevel level,
            S20PhysicalElevatorDirector.LiftSpec lift)
    {
        if (FacilityWorldPolicy.isR10R12Approved(server)
                && S20PhysicalElevatorDirector.isR10ApprovedLift(lift))
        {
            return true;
        }
        if (FacilityWorldPolicy.isR14R16Approved(server)
                && S20PhysicalElevatorDirector.isR14ApprovedLift(lift))
        {
            return true;
        }
        if (S20PhysicalElevatorDirector.isRetainedCompactCageLift(lift)
                && S20PhysicalElevatorDirector.hasHealthyRuntime(
                        level, lift))
        {
            return true;
        }
        if (FacilityWorldPolicy.isS22Coastal(server)
                && S20PhysicalElevatorDirector.isCentralDogmaLift(lift))
        {
            return true;
        }
        if (S20PhysicalElevatorDirector.isCommanderOfficeLift(lift))
        {
            return true;
        }
        return S20PhysicalElevatorDirector.isSurfaceTransitLift(lift)
                && (FacilityWorldPolicy.isS22Coastal(server)
                || S20SurfaceTransitDirector.installed(level)
                || S20PhysicalElevatorDirector.hasHealthyRuntime(
                        level, lift));
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event)
    {
        if (event.getLevel() instanceof ServerLevel facilityLevel
                && facilityLevel.dimension().equals(FacilitySchemaV2.DIMENSION)
                && isDisallowedFacilityMob(event.getEntity()))
        {
            event.setCanceled(true);
            return;
        }
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                && FacilityWorldPolicy.legacyGenerationAllowed(
                        level.getServer())
                && NervRuntimeMaintenance.rejectJoin(level, event.getEntity()))
        {
            event.setCanceled(true);
            return;
        }
        if (!event.getLevel().isClientSide
                && event.getEntity() instanceof EvaUnit01Entity unit)
        {
            if (!EvaLogisticsDirector.validateCanonical(unit))
            {
                event.setCanceled(true);
            }
        }
    }
    @SubscribeEvent
    public static void onEntityTravelToDimension(EntityTravelToDimensionEvent event)
    {
        EvaUnit01Entity eva = event.getEntity() instanceof EvaUnit01Entity unit
                ? unit : EvaPilotResolver.controlTarget(event.getEntity());
        if (eva != null && eva.isLaunchSequenceActive())
        {
            event.setCanceled(true);
        }
    }

    private static void maintainFacilityEnvironment(MinecraftServer server)
    {
        ServerLevel level = server.getLevel(FacilitySchemaV2.DIMENSION);
        if (level == null)
        {
            return;
        }
        if (server.getTickCount() % 20 == 0)
        {
            // This dimension is an authored NERV/Tokyo-3 set, not a weather
            // simulation.  Keep a long authoritative clear interval so a
            // save/reload or command-side weather pulse cannot produce even
            // one visible snowfall frame between maintenance passes.
            level.setWeatherParameters(1_000_000, 0, false, false);
        }
        /*
         * Weather is already forced clear.  Existing roof snow is therefore
         * a finite cleanup job, not something worth 2,048 height-map probes
         * on every server tick.  Sweep a bounded batch once per second so the
         * city still self-cleans without consuming the integrated server's
         * 50 ms tick budget.
         */
        if (server.getTickCount() % 20 == 0)
        {
            clearTokyo3Snow(level);
        }
        if (!facilityAmbientMobsCleared)
        {
            java.util.List<Entity> unwanted = new java.util.ArrayList<>();
            for (Entity entity : level.getAllEntities())
            {
                if (isDisallowedFacilityMob(entity))
                {
                    unwanted.add(entity);
                }
            }
            unwanted.forEach(Entity::discard);
            facilityAmbientMobsCleared = true;
        }
    }

    /** Removes precipitation only from loaded Tokyo-3 surface columns. */
    private static void clearTokyo3Snow(ServerLevel level)
    {
        BlockPos origin = IntegratedNervMapBuilder.tokyo3Origin(level);
        int columns = TOKYO3_SNOW_DIAMETER * TOKYO3_SNOW_DIAMETER;
        for (int checked = 0;
             checked < TOKYO3_SNOW_COLUMNS_PER_TICK; checked++)
        {
            int index = facilitySnowSweepCursor++;
            if (facilitySnowSweepCursor >= columns)
            {
                facilitySnowSweepCursor = 0;
            }
            int x = origin.getX() - TOKYO3_SNOW_RADIUS
                    + index % TOKYO3_SNOW_DIAMETER;
            int z = origin.getZ() - TOKYO3_SNOW_RADIUS
                    + index / TOKYO3_SNOW_DIAMETER;
            // A ticket/holder can exist while its FULL future is still pending.
            // Do not follow that with Level height/state calls which may join it.
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null)
            {
                continue;
            }
            clearTokyo3SnowColumn(level, chunk, x, z);
        }
    }

    private static void clearTokyo3SnowColumn(ServerLevel level,
            net.minecraft.world.level.chunk.LevelChunk chunk, int x, int z)
    {
        // Keep the exact Level.getHeight result (+1) and five-cell snow mask,
        // but read the already available chunk without a synchronous load.
        int top = chunk.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types
                        .MOTION_BLOCKING, x & 15, z & 15) + 1;
        for (int y = top + 1; y >= top - 3; y--)
        {
            BlockPos position = new BlockPos(x, y, z);
            net.minecraft.world.level.block.state.BlockState state =
                    chunk.getBlockState(position);
            if (state.is(net.minecraft.world.level.block.Blocks.SNOW)
                    || state.is(net.minecraft.world.level.block.Blocks
                    .SNOW_BLOCK)
                    || state.is(net.minecraft.world.level.block.Blocks
                    .POWDER_SNOW))
            {
                level.setBlock(position,
                        net.minecraft.world.level.block.Blocks.AIR
                                .defaultBlockState(),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
    }

    private static boolean isDisallowedFacilityMob(Entity entity)
    {
        if (!(entity instanceof Mob))
        {
            return false;
        }
        return !ProjectSeele.MODID.equals(BuiltInRegistries.ENTITY_TYPE
                .getKey(entity.getType()).getNamespace());
    }
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event)
    {
        terminalDogmaSpecimenChecked = false;
        facilityAmbientMobsCleared = false;
        facilitySnowSweepCursor = 0;
        AngelAlarmSystem.reset();
        NervCommandTelemetry.reset();
        NervOperationsConsole.reset();
        CommandRoomSlidingDoorDirector.resetRuntime();
        com.projectseele.world.HeavensDoor.reset();
        LiftSlidingDoorDirector.resetRuntime();
        TrainingPilotDirector.resetRuntime();
        EvaLogisticsDirector.releaseRouteTickets(event.getServer());
        EntryPlugDirector.resetRuntime();
        NervCarrierVisuals.resetRuntime();
        EvaLogisticsDirector.resetRuntime();
        GeoFrontFabricDirector.resetRuntime();
        NervFacilityTopologyBuilder.resetRuntime();
        NervRuntimeMaintenance.reset();
    }
}
