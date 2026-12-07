package com.projectseele.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.RamielEntity;
import com.projectseele.network.ClientboundBattleMapR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundEvaVideoFramePacket;
import com.projectseele.visual.GeoFrontCommands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * Server side of the command room's battle screens (R66): samples every Angel and Unit for the wireframe map,
 * chooses the broadcast camera's shots, and asks one client that has the battle loaded to draw them.
 *
 * <p>The client is chosen by what the server knows it holds: the Angel within its entity tracking range and the
 * camera's chunk sent to it. A client that sends no frame (its config is off, a shader pack, no Embeddium) is
 * passed over for a minute; with nobody able, the screens keep the map.</p>
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BattleMapDirectorR66
{
    private static final int UPDATE_TICKS = 5, IDLE_TICKS = 20;
    /** Seconds between forced cuts while the camera keeps losing sight. */
    private static final long MIN_CUT_TICKS = 40L;
    /**
     * A camera stands this many chunks inside a possible renderer's view distance: the client has the ground in front
     * of it (Embeddium draws a chunk only once its neighbours are loaded), and the server still finds its chunk sent.
     */
    private static final int CAMERA_MARGIN_CHUNKS = 3;
    /** The current shot's camera stood inside the range when it was chosen; leaving it is then a reason to cut. */
    private static boolean shotHeld;
    private static final Set<Entity> ANGELS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<UUID, Long> DECLINED = new HashMap<>();
    private static BattleBroadcastR66.Shot shot;
    private static UUID shotSubject;
    private static long lastCut = Long.MIN_VALUE / 2;
    private static UUID renderer;
    private static long assignedTick, lastFrameTick = Long.MIN_VALUE / 2;
    private static int shotNumber;
    /** Review switch: a player watching the UN prologue still counts as the command room's audience (FrameFlickerDiagR66). */
    private static final boolean PROLOGUE_AUDIENCE = Boolean.getBoolean("projectseele.prologueBroadcastR66");
    /** The Angel entities behind the last sample's Angel contacts, by contact index. */
    private static final List<Entity> SAMPLED = new ArrayList<>();

    /** R66: a Ramiel that has died stays the broadcast's subject this long: the cross stands for 7.8 s. */
    private static final int FALLEN_TICKS = 200;
    private static RamielEntity fallen;
    private static long fallenUntil;
    /** Where its core broke (x, z), the ground there, and how tall the cross stands. */
    private static double[] fallenAt;
    private static double fallenCross;
    private static boolean fallenShot;
    /** The set-up of the current shot of a giant Angel; null for the ordinary cameras. */
    private static BroadcastGiantR66.View giantView;
    private static long lastEngaged = Long.MIN_VALUE / 2;

    private BattleMapDirectorR66() {}

    /** Its blast and cross have gone out to the clients (CrossExplosionFX.ramiel). */
    public static void ramielFell(RamielEntity angel, net.minecraft.world.phys.Vec3 core, double ground)
    {
        fallen = angel;
        fallenUntil = angel.level().getGameTime() + FALLEN_TICKS;
        fallenCross = com.projectseele.fx.CrossExplosionFX.CROSS_HEIGHT * com.projectseele.fx.CrossExplosionFX.ramielScale(core.y - ground);
        fallenAt = new double[] {core.x, ground, core.z};
        fallenShot = false;
    }

    private static boolean stillShown(Entity entity)
    {
        return entity == fallen && entity.level().getGameTime() < fallenUntil;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event)
    {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Angel) ANGELS.add(event.getEntity());
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event)
    {
        if (!event.getLevel().isClientSide() && !stillShown(event.getEntity())) ANGELS.remove(event.getEntity());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event)
    {
        ANGELS.clear();
        SAMPLED.clear();
        DECLINED.clear();
        fallen = null;
        giantView = null;
        shot = null;
        shotSubject = null;
        shotHeld = false;
        renderer = null;
        lastFrameTick = Long.MIN_VALUE / 2;
    }

    public static void tick(MinecraftServer server)
    {
        int tick = server.getTickCount();
        if (tick % UPDATE_TICKS != 0) return;
        ServerLevel level = server.getLevel(GeoFrontCommands.GEOFRONT);
        if (level == null) return;
        // R66 (the owner, 2026-12-04: the screen kept flashing through the UN prologue started from the command room).
        // A player whose view the prologue has taken stands in the room and sees none of its screens; counted as its
        // audience, his own client was asked to draw the broadcast all through the prologue, for nobody.
        PrologueStageR66 prologue = SachielPrologueR66.stage(level);
        List<ServerPlayer> viewers = new ArrayList<>();
        for (ServerPlayer player : level.players())
            if (ServerboundEvaVideoFramePacket.isCommandViewer(level, player.position())
                    && (PROLOGUE_AUDIENCE || prologue == null || !prologue.watches(player))) viewers.add(player);
        if (viewers.isEmpty())
        {
            // Nobody watches: no sampling, no camera, nobody asked to draw.
            renderer = null;
            return;
        }
        if (!SeeleConfig.battleScreensEnabled())
        {
            renderer = null;
            if (tick % IDLE_TICKS == 0)
                for (ServerPlayer viewer : viewers) send(viewer, new ClientboundBattleMapR66(0, null, null, List.of()));
            return;
        }
        List<BattleBroadcastR66.Contact> contacts = contacts(level);
        BattleBroadcastR66.Contact primary = BattleBroadcastR66.primary(contacts);
        if (primary == null && tick % IDLE_TICKS != 0) return;
        long now = level.getGameTime();
        double[] look = null;
        ServerPlayer drawer = null;
        if (primary != null && SeeleConfig.BATTLE_BROADCAST.get())
        {
            Entity subject = sampled(primary);
            if (subject != null && stillShown(subject))
            {
                if (!fallenShot || shot == null || giantView == null)
                {
                    cut(BroadcastGiantR66.finale(++shotNumber, now, fallenAt[0], fallenAt[1], fallenAt[2], fallenCross,
                            primary.underground() ? (x, z) -> Double.NaN : ground(level), cameraRange(level, primary)), now);
                    fallenShot = true;
                    shotSubject = null;
                }
                look = giantView.look();
            }
            else if (BroadcastGiantR66.giant(primary))
            {
                look = updateGiantShot(level, primary, now, cameraRange(level, primary));
            }
            else
            {
                giantView = null;
                look = BattleBroadcastR66.lookPoint(primary, contacts);
                updateShot(level, primary, contacts, look, now, cameraRange(level, primary));
            }
            drawer = chooseRenderer(level, viewers, primary, look, now);
        }
        else
        {
            shot = null;
            shotSubject = null;
            renderer = null;
        }
        boolean live = renderer != null && now - lastFrameTick <= BattleBroadcastR66.LIVE_TICKS;
        int flags = ClientboundBattleMapR66.BATTLE_SCREENS | (live ? ClientboundBattleMapR66.LIVE : 0);
        ClientboundBattleMapR66 packet = new ClientboundBattleMapR66(flags, shot, look, contacts);
        for (ServerPlayer viewer : viewers) if (viewer != drawer) send(viewer, packet);
        if (drawer != null)
            send(drawer, new ClientboundBattleMapR66(flags | ClientboundBattleMapR66.RENDER, shot, look, contacts));
    }

    private static void send(ServerPlayer player, ClientboundBattleMapR66 packet)
    {
        SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** Every Angel in the dimension and the three canonical Units, primary Angel flagged. */
    static List<BattleBroadcastR66.Contact> contacts(ServerLevel level)
    {
        ANGELS.removeIf(entity -> !stillShown(entity) && (entity.isRemoved() || !entity.isAlive()));
        List<Entity> angels = new ArrayList<>();
        for (Entity entity : ANGELS) if (entity.level() == level) angels.add(entity);
        angels.sort(Comparator.comparingInt(Entity::getId));
        List<BattleBroadcastR66.Contact> out = new ArrayList<>();
        SAMPLED.clear();
        int index = 0;
        for (Entity entity : angels)
        {
            if (index >= 8) break;
            SAMPLED.add(entity);
            float health = entity instanceof LivingEntity living
                    ? living.getHealth() / Math.max(1.0F, living.getMaxHealth()) : Float.NaN;
            boolean fieldDown = entity instanceof RamielEntity ramiel ? ramiel.isExposed()
                    : entity instanceof Angel angel && angel.getAtField() <= 0;
            String name = EntityType.getKey(entity.getType()).getPath().toUpperCase(Locale.ROOT);
            String status = "HP " + percent(health) + (!entity.isAlive() ? "" : entity instanceof RamielEntity
                    ? (fieldDown ? "  CORE EXPOSED" : "  AT FIELD") : fieldDown ? "" : "  AT FIELD");
            int flags = (fieldDown ? BattleBroadcastR66.FIELD_DOWN : 0) | ramielFlags(level, entity)
                    | (entity.getY() < BattleBroadcastR66.SURFACE_Y ? BattleBroadcastR66.UNDERGROUND : 0);
            out.add(new BattleBroadcastR66.Contact(BattleBroadcastR66.KIND_ANGEL, index++, entity.getX(),
                    entity.getY(), entity.getZ(), entity.getBbHeight(), health, flags, name, status));
        }
        EvaFleetSavedData fleet = EvaFleetSavedData.get(level.getServer());
        for (int variant = EvaUnit01Entity.UNIT_00; variant <= EvaUnit01Entity.UNIT_02; variant++)
        {
            EvaUnit01Entity unit = EvaLogisticsDirector.canonicalUnit(level, variant);
            if (unit == null) continue;
            EvaFleetSavedData.Phase phase = fleet.entry(variant).map(EvaFleetSavedData.FleetEntry::phase).orElse(null);
            float health = unit.getHealth() / Math.max(1.0F, unit.getMaxHealth());
            String status = phaseWord(phase, unit) + "  HP " + percent(health);
            if (!unit.isUmbilicalConnected() && phase == EvaFleetSavedData.Phase.DEPLOYED)
            {
                int seconds = Math.max(0, unit.getPowerTicks()) / 20;
                status += String.format(Locale.ROOT, "  INT %d:%02d", seconds / 60, seconds % 60);
            }
            int flags = (unit.isBerserk() ? BattleBroadcastR66.BERSERK : 0)
                    | (unit.getY() < BattleBroadcastR66.SURFACE_Y ? BattleBroadcastR66.UNDERGROUND : 0);
            out.add(new BattleBroadcastR66.Contact(BattleBroadcastR66.KIND_UNIT, variant, unit.getX(), unit.getY(),
                    unit.getZ(), unit.getBbHeight(), health, flags, String.format(Locale.ROOT, "EVA-%02d", variant),
                    status));
        }
        BattleBroadcastR66.Contact primary = BattleBroadcastR66.primary(out);
        if (primary != null)
        {
            int at = out.indexOf(primary);
            out.set(at, new BattleBroadcastR66.Contact(primary.kind(), primary.index(), primary.x(), primary.y(),
                    primary.z(), primary.height(), primary.health(), primary.flags() | BattleBroadcastR66.PRIMARY,
                    primary.name(), primary.status()));
        }
        return out;
    }

    static String phaseWord(EvaFleetSavedData.Phase phase, EvaUnit01Entity unit)
    {
        if (unit.isBerserk()) return "BERSERK";
        if (unit.isPowerDepleted()) return "NO POWER";
        if (phase == null) return "STANDBY";
        return switch (phase)
        {
            case PARKED, CANCELLED -> "CAGE";
            case BRIDGE_RETRACTING, PLUG_INSERTING, PLUG_LOCKING, DRAINING, FILLING -> "ENTRY";
            case PLUG_ABORT_RETURNING, PLUG_ABORT_DOCKED, PLUG_FAULT -> "PLUG FAULT";
            case TO_SILO, SILO_READY -> "LAUNCH";
            case DEPLOYED -> "DEPLOYED";
            case DESCENDING, TO_HANGAR -> "RECOVERY";
        };
    }

    private static String percent(float health)
    {
        return Float.isFinite(health) ? Math.round(Math.max(0, Math.min(1, health)) * 100) + "%" : "--";
    }

    private static void updateShot(ServerLevel level, BattleBroadcastR66.Contact primary,
                                   List<BattleBroadcastR66.Contact> contacts, double[] look, long now,
                                   BattleBroadcastR66.CameraRange range)
    {
        Entity entity = sampled(primary);
        UUID subject = entity == null ? null : entity.getUUID();
        BattleBroadcastR66.HeightField ground = ground(level);
        boolean newSubject = shot == null || !java.util.Objects.equals(subject, shotSubject);
        boolean expired = shot != null && now - shot.start() >= BattleBroadcastR66.SHOT_TICKS;
        boolean blocked = shot != null && now - lastCut >= MIN_CUT_TICKS
                && (!BattleBroadcastR66.clear(shot, look, primary.underground() ? (x, z) -> Double.NaN : ground, now)
                    || shotHeld && !BattleBroadcastR66.held(shot, look, range, now));
        if (!newSubject && !expired && !blocked) return;
        shotNumber = newSubject ? 0 : shotNumber + 1;
        shot = BattleBroadcastR66.choose(shotNumber, now, primary, contacts, ground, range);
        shotHeld = BattleBroadcastR66.heldThroughout(shot, look, range);
        shotSubject = subject;
        lastCut = now;
    }

    private static int ramielFlags(ServerLevel level, Entity entity)
    {
        if (!(entity instanceof RamielEntity ramiel) || !ramiel.isAlive()) return 0;
        return (ramiel.isCharging() || ramiel.getBeamTicks() > 0 || ramiel.isExposed() || cannoneer(level) != null ? BattleBroadcastR66.ENGAGED : 0)
                | (ramiel.isDrilling() ? BattleBroadcastR66.DRILLING : 0);
    }

    /** The Unit charging the positron cannon, if one is. */
    private static EvaUnit01Entity cannoneer(ServerLevel level)
    {
        for (int variant = EvaUnit01Entity.UNIT_00; variant <= EvaUnit01Entity.UNIT_02; variant++)
        {
            EvaUnit01Entity unit = EvaLogisticsDirector.canonicalUnit(level, variant);
            if (unit != null && unit.getCannonCharge() > 0) return unit;
        }
        return null;
    }

    private static void cut(BroadcastGiantR66.View view, long now)
    {
        giantView = view;
        shot = view.shot();
        lastCut = now;
    }

    /**
     * The cameras of an Angel as big as Yashima's Ramiel (BroadcastGiantR66). They stand where they were set up and do
     * not follow its hovering. A charge cuts to the fire line at once; that shot lasts until the exchange is over.
     */
    private static double[] updateGiantShot(ServerLevel level, BattleBroadcastR66.Contact primary, long now,
                                            BattleBroadcastR66.CameraRange range)
    {
        Entity entity = sampled(primary);
        UUID subject = entity == null ? null : entity.getUUID();
        boolean newSubject = shot == null || giantView == null || !java.util.Objects.equals(subject, shotSubject);
        if (newSubject) lastEngaged = Long.MIN_VALUE / 2;
        if ((primary.flags() & BattleBroadcastR66.ENGAGED) != 0) lastEngaged = now;
        double[] aim = aim(level, entity);
        boolean engaged = aim != null && now - lastEngaged <= BroadcastGiantR66.LINGER_TICKS;
        boolean onLine = !newSubject && shot.kind() == BroadcastGiantR66.FIRE_LINE;
        BattleBroadcastR66.HeightField ground = ground(level);
        boolean blocked = !newSubject && now - lastCut >= MIN_CUT_TICKS
                && (!BattleBroadcastR66.clear(shot, giantView.look(), ground, now)
                    || shotHeld && !BattleBroadcastR66.held(shot, giantView.look(), range, now));
        boolean expired = !newSubject && !onLine && now - shot.start() >= BattleBroadcastR66.SHOT_TICKS;
        if (!newSubject && !blocked && !expired && engaged == onLine) return giantView.look();
        shotNumber = newSubject ? 0 : shotNumber + 1;
        cut(engaged ? BroadcastGiantR66.fireLine(shotNumber, now, primary, aim[0], aim[1], ground, range)
                : BroadcastGiantR66.next(shotNumber, now, primary, (primary.flags() & BattleBroadcastR66.DRILLING) != 0, ground, range), now);
        shotHeld = BattleBroadcastR66.heldThroughout(shot, giantView.look(), range);
        shotSubject = subject;
        return giantView.look();
    }

    /** Where Ramiel's fight is: what its beam hit, its target, the Unit charging the cannon, else the Yashima firing position. */
    private static double[] aim(ServerLevel level, Entity entity)
    {
        if (!(entity instanceof RamielEntity ramiel)) return null;
        if (ramiel.getBeamTicks() > 0) return new double[] {ramiel.getBeamEnd().x, ramiel.getBeamEnd().z};
        if (ramiel.getTarget() != null) return new double[] {ramiel.getTarget().getX(), ramiel.getTarget().getZ()};
        EvaUnit01Entity unit = cannoneer(level);
        if (unit != null) return new double[] {unit.getX(), unit.getZ()};
        return TvEncounterSitesR45.site(level, "ramiel").map(site -> new double[] {site.hero().x, site.hero().z}).orElse(null);
    }

    /** How far from the Angel a client still holds it: its view distance, or the Angel's tracking range if shorter. */
    private static double reach(ServerLevel level, BattleBroadcastR66.Contact primary)
    {
        int viewDistance = level.getServer().getPlayerList().getViewDistance();
        Entity angel = sampled(primary);
        int trackingChunks = angel == null ? viewDistance : Math.min(viewDistance, angel.getType().clientTrackingRange());
        return trackingChunks * 16.0D - 8.0D;
    }

    /** Cameras inside the loaded world of a player who could draw the shot; anywhere when nobody could. */
    private static BattleBroadcastR66.CameraRange cameraRange(ServerLevel level, BattleBroadcastR66.Contact primary)
    {
        double reach = reach(level, primary);
        double hold = Math.max(2, level.getServer().getPlayerList().getViewDistance() - CAMERA_MARGIN_CHUNKS) * 16.0D;
        List<double[]> holders = new ArrayList<>();
        PrologueStageR66 stage = SachielPrologueR66.stage(level);
        boolean staged = false;
        for (ServerPlayer player : level.players())
        {
            if (!player.isAlive() || DECLINED.containsKey(player.getUUID())) continue;
            if (BattleBroadcastR66.horizontal(player.getX() - primary.x(), player.getZ() - primary.z()) <= reach)
                holders.add(new double[] {player.getX(), player.getZ(), hold});
            // The UN prologue moves a viewer's client window onto the stage, wherever the player stands (owner,
            // 2026-12-01: the broadcast follows the Angel through it).
            if (!staged && stage != null && stage.watches(player))
            {
                holders.add(stage.cameraReach());
                staged = true;
            }
        }
        if (holders.isEmpty()) return BattleBroadcastR66.ANYWHERE;
        return (x, z) ->
        {
            for (double[] at : holders) if (BattleBroadcastR66.horizontal(x - at[0], z - at[1]) <= at[2]) return true;
            return false;
        };
    }

    private static Entity sampled(BattleBroadcastR66.Contact primary)
    {
        return primary.kind() == BattleBroadcastR66.KIND_ANGEL && primary.index() < SAMPLED.size()
                ? SAMPLED.get(primary.index()) : null;
    }

    /** Loaded chunks' own height maps (buildings included); the baked terrain elsewhere. Never loads a chunk. */
    static BattleBroadcastR66.HeightField ground(ServerLevel level)
    {
        BattleTerrainR66 survey = BattleTerrainR66.get();
        return (x, z) ->
        {
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
            if (chunk != null) return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15) + 1;
            return survey.height(x, z);
        };
    }

    private static ServerPlayer chooseRenderer(ServerLevel level, List<ServerPlayer> viewers,
                                               BattleBroadcastR66.Contact primary, double[] look, long now)
    {
        DECLINED.values().removeIf(until -> until <= now);
        if (renderer != null && BattleBroadcastR66.timedOut(assignedTick, lastFrameTick, now))
        {
            ProjectSeele.LOGGER.info("NERV broadcast: renderer {} sent no frame, passing it over", renderer);
            DECLINED.put(renderer, now + BattleBroadcastR66.DECLINE_TICKS);
            renderer = null;
        }
        double[] camera = shot.camera(look[0], look[1], look[2], now);
        double reach = reach(level, primary);
        ChunkPos angelChunk = new ChunkPos((int) Math.floor(primary.x()) >> 4, (int) Math.floor(primary.z()) >> 4);
        ChunkPos cameraChunk = new ChunkPos((int) Math.floor(camera[0]) >> 4, (int) Math.floor(camera[2]) >> 4);
        var chunkMap = level.getChunkSource().chunkMap;
        List<ServerPlayer> holdingAngel = chunkMap.getPlayers(angelChunk, false);
        List<ServerPlayer> holdingCamera = chunkMap.getPlayers(cameraChunk, false);
        List<BattleBroadcastR66.Candidate> candidates = new ArrayList<>();
        Map<UUID, ServerPlayer> byId = new HashMap<>();
        PrologueStageR66 stage = SachielPrologueR66.stage(level);
        for (ServerPlayer player : level.players())
        {
            if (!player.isAlive() || DECLINED.containsKey(player.getUUID())) continue;
            double distance = BattleBroadcastR66.horizontal(player.getX() - primary.x(), player.getZ() - primary.z());
            boolean tracked = distance <= reach && holdingAngel.contains(player) && holdingCamera.contains(player);
            // During the UN prologue the stage sends a viewer's client the chunks and the walking Angel by hand.
            boolean staged = stage != null && stage.holds(player, angelChunk) && stage.holds(player, cameraChunk);
            if (!tracked && !staged) continue;
            candidates.add(new BattleBroadcastR66.Candidate(player.getUUID(), viewers.contains(player),
                    EvaPilotResolver.controlTarget(player) != null, distance));
            byId.put(player.getUUID(), player);
        }
        BattleBroadcastR66.Candidate chosen = BattleBroadcastR66.pick(candidates, renderer);
        UUID next = chosen == null ? null : (UUID) chosen.id();
        if (!java.util.Objects.equals(next, renderer))
        {
            renderer = next;
            assignedTick = now;
            if (next != null)
                ProjectSeele.LOGGER.info("NERV broadcast: {} draws the {} shot of {}", byId.get(next).getGameProfile().getName(),
                        shot.label(), primary.name());
        }
        return next == null ? null : byId.get(next);
    }

    /** Only the client asked to draw the broadcast may upload it. */
    public static boolean acceptsBroadcastFrom(ServerPlayer sender)
    {
        return renderer != null && renderer.equals(sender.getUUID()) && SeeleConfig.battleScreensEnabled()
                && SeeleConfig.BATTLE_BROADCAST.get();
    }

    public static void broadcastFrameReceived(ServerPlayer sender)
    {
        boolean first = sender.serverLevel().getGameTime() - lastFrameTick > BattleBroadcastR66.LIVE_TICKS;
        lastFrameTick = sender.serverLevel().getGameTime();
        if (first) ProjectSeele.LOGGER.info("NERV broadcast: live from {}", sender.getGameProfile().getName());
    }
}
