package com.projectseele.client.cinema;

import com.google.gson.JsonObject;
import com.projectseele.ProjectSeele;
import com.projectseele.capability.EvaPilotCapability;
import com.projectseele.cinema.CinemaServerSync;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.world.DogmaInterlocks;
import com.projectseele.world.EntryPlugDirector;
import com.projectseele.world.EvaLogisticsDirector;
import com.projectseele.world.NervOriginalActorsR52;
import com.projectseele.world.NervRouteRuntimeR52;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * A shot's "pilot": before the shot the camera player boards a unit where the shot wants it.
 * <pre>
 * "pilot": { "unit": "unit01", "at": [x, y, z], "yaw": 0,
 *            "from": [x, y, z],     // where the unit is now, default its hangar bed
 *            "weapon": "rifle",     // fists knife cannon lance rifle n2 sword (Unit-02) shield (Unit-00)
 *            "lab": true,           // the motion lab's preparation: logistics unlocked, powered, every weapon, full health
 *            "plug": 100,           // how far the plug sequence has run when boarded, 100 = in control (no boot sequence)
 *            "sync": 100, "battery": 6000,   // battery in ticks: 6000 is the 5:00 countdown
 *            "reset": true,         // afterwards the pilot leaves and the unit goes home (/seele eva reset)
 *            "dogma": true }        // first the Central Dogma interlocks are opened, as the command room's radio
 *                                    // order does, and the unit is placed once they stand open (the shaft walls)
 * "pilot": { "unit": "unit01", "carrier": true }   // instead: the pilot boards the unit's entry plug where it hangs at
 *                                    // the boarding bridge in its cage ("at" defaults to the hangar bed), as a player
 *                                    // does at the hatch, and the unit is left as it is: the shot's events then run the
 *                                    // real sortie (/seele eva prepare, /seele eva launch) with the pilot aboard
 * </pre>
 * The chunks at "from" and "at" stay loaded while the shot is prepared and drawn.
 */
final class CinemaPilot
{
    private static final Vec3[] BEDS = { new Vec3(72.5, -1062, 328.5), new Vec3(30.5, -1062, 328.5), new Vec3(-11.5, -1062, 328.5) };
    private static final String[] NAMES = { "unit00", "unit01", "unit02" };

    final int unit, plug, weapon, battery;
    final Vec3 from, at;
    final float yaw, sync;
    final boolean lab, reset, carrier, dogma;

    /** Server thread: the chunks held for the current pilot shot and the unit to send home after it. */
    private static ServerLevel heldLevel;
    private static final List<ChunkPos> HELD = new ArrayList<>();
    private static int unitToReset = -1;
    /** Why the carrier pilot is still waiting to board, for the timeout's message; null when nothing has refused. */
    static volatile String refusal;
    private static long nextRefusalLog;
    /** Server thread: where the unit is put, "at" or the nearest place clear of blocks (clearOf). */
    private Vec3 stand;

    CinemaPilot(JsonObject o)
    {
        String name = o.has("unit") ? o.get("unit").getAsString().toLowerCase(Locale.ROOT).replaceAll("[^0-9]", "") : "1";
        unit = switch (name)
        {
            case "0", "00" -> 0;
            case "1", "01" -> 1;
            case "2", "02" -> 2;
            default -> throw new IllegalArgumentException("pilot unit must be unit00, unit01 or unit02");
        };
        carrier = o.has("carrier") && o.get("carrier").getAsBoolean();
        if (!o.has("at") && !carrier) throw new IllegalArgumentException("pilot needs \"at\"");
        from = CinemaCamera.vec(o, "from", BEDS[unit]);
        at = CinemaCamera.vec(o, "at", from);
        yaw = (float) CinemaCamera.num(o, "yaw", 0);
        weapon = o.has("weapon") ? weapon(o.get("weapon").getAsString()) : -1;
        lab = !o.has("lab") || o.get("lab").getAsBoolean();
        reset = !o.has("reset") || o.get("reset").getAsBoolean();
        dogma = o.has("dogma") && o.get("dogma").getAsBoolean();
        plug = (int) Math.max(0, Math.min(100, CinemaCamera.num(o, "plug", 100)));
        sync = (float) CinemaCamera.num(o, "sync", 100);
        battery = (int) CinemaCamera.num(o, "battery", -1);
    }

    private static int weapon(String name)
    {
        return switch (name.toLowerCase(Locale.ROOT))
        {
            case "fists", "hands" -> EvaUnit01Entity.WEAPON_FISTS;
            case "knife", "progressive_knife" -> EvaUnit01Entity.WEAPON_KNIFE;
            case "cannon", "positron_cannon" -> EvaUnit01Entity.WEAPON_CANNON;
            case "lance", "longinus" -> EvaUnit01Entity.WEAPON_LANCE;
            case "rifle", "pallet_rifle" -> EvaUnit01Entity.WEAPON_RIFLE;
            case "n2" -> EvaUnit01Entity.WEAPON_N2;
            case "sword", "sonic_glaive" -> EvaUnit01Entity.WEAPON_SWORD_R45;
            case "shield" -> EvaUnit01Entity.WEAPON_SHIELD_R45;
            default -> throw new IllegalArgumentException("unknown weapon " + name);
        };
    }

    String unitName()
    {
        return NAMES[unit];
    }

    /**
     * Server thread, once a server tick while the shot is prepared: holds the chunks, then (once the unit has loaded)
     * readies it and puts it at "at". The unit's entity id once it stands there, -1 until then.
     */
    int place(MinecraftServer server, ServerLevel level, ServerPlayer player)
    {
        if (heldLevel != level || HELD.isEmpty())
        {
            release(server);
            heldLevel = level;
            for (Vec3 p : new Vec3[]{from, at})
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++)
                    {
                        ChunkPos c = new ChunkPos((int) Math.floor(p.x / 16) + dx, (int) Math.floor(p.z / 16) + dz);
                        if (!HELD.contains(c) && level.setChunkForced(c.x, c.z, true)) HELD.add(c);
                    }
        }
        if (dogma && !DogmaInterlocks.released(level))
        {
            // The interlocks open a few hundred cells a tick; the wall climb only grips once they stand open.
            String outcome = DogmaInterlocks.order(level, true);
            refusal = "the Central Dogma interlocks are still opening (" + outcome + ")";
            return -1;
        }
        EvaUnit01Entity eva = EvaLogisticsDirector.canonicalUnit(level, unit);
        if (eva == null) return -1;
        if (carrier)
        {
            // The plug as it hangs: the client is waited for until it has it where the server does.
            EntryPlugCarrierEntity plug = EntryPlugDirector.canonical(level, unit);
            return plug == null ? -1 : plug.getId();
        }
        // A unit standing in its hangar is held by the bay's service mechanism (R52): while that hold is on record
        // the unit is drawn as the held service body (an all-zero pose: the bare bind pose, every weapon on its bind
        // bone), boxed by the held geometry, and stood on no ordinary support. A sortie's transport frame replaces the
        // record when it picks the unit up; a shot puts the unit where it wants it without one, so the record went
        // along (the rifle shot and the first shaft climb, 2026-12-03: arms down, the rifle on its back, no grip). It
        // is dropped here as the frame's pick-up and /seele eva reset drop it.
        if (com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(eva))
        {
            com.projectseele.entity.EvaMechanicalFrameR52.resetOriginalMaintenanceR53(eva);
            ProjectSeele.LOGGER.info("CINEMA pilot: {} was held by its bay's service mechanism; the hold is dropped for the shot", unitName());
        }
        if (player.isPassenger()) player.stopRiding();
        eva.ejectPassengers();
        // The unit comes off its hangar bed weightless (the bed's logistics lock holds it with NoGravity); the lab
        // preparation only lifts the lock, and a weightless unit's first jump never comes down.
        if (lab)
        {
            eva.prepareForMotionLab();
            eva.setNoGravity(false);
            eva.fallDistance = 0;
        }
        eva.teleportTo(at.x, at.y, at.z);
        eva.setDeltaMovement(Vec3.ZERO);
        if (stand == null) stand = clearOf(level, eva);
        if (stand != at) eva.teleportTo(stand.x, stand.y, stand.z);
        eva.setYRot(yaw);
        eva.yRotO = eva.yBodyRot = eva.yHeadRot = yaw;
        return eva.getId();
    }

    /**
     * "at", or if the unit's box there overlaps blocks the nearest place (within CLEAR_REACH, along the ground at the
     * same height) where it does not and something is under its middle. A teleport does not look: Tokyo-3's towers
     * stand on the street only while the city is raised, and a spot chosen from a save with the city lowered put the
     * unit two blocks inside one (the climb takes, 2026-12-03: forward went nowhere, the jump came down on its roof's
     * edge). Logged when moved, so the shot list can be put right.
     */
    private Vec3 clearOf(ServerLevel level, EvaUnit01Entity eva)
    {
        // The ordinary box (the one held in the bay may still be on it), above a kerb: a kerb or a slope under the
        // feet is stepped onto, not stood in.
        var full = eva.getDimensions(eva.getPose()).makeBoundingBox(at.x, at.y, at.z);
        var box = new net.minecraft.world.phys.AABB(full.minX, full.minY + KERB, full.minZ, full.maxX, full.maxY, full.maxZ);
        if (level.noCollision(eva, box)) return at;
        for (int r = 1; r <= CLEAR_REACH; r++)
        {
            Vec3 best = null;
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++)
                {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    var moved = box.move(dx, 0, dz);
                    double cx = (moved.minX + moved.maxX) / 2, cz = (moved.minZ + moved.maxZ) / 2;
                    if (!level.noCollision(eva, moved)
                            || level.noCollision(eva, new net.minecraft.world.phys.AABB(cx - 2, moved.minY - KERB - 3, cz - 2, cx + 2, moved.minY, cz + 2))) continue;
                    Vec3 spot = at.add(dx, 0, dz);
                    if (best == null || spot.distanceToSqr(at) < best.distanceToSqr(at)) best = spot;
                }
            if (best != null)
            {
                ProjectSeele.LOGGER.warn("CINEMA pilot: {} at {} would stand in blocks (a building, the city raised?); set down {} blocks off at {}",
                        unitName(), at, String.format(Locale.ROOT, "%.1f", best.distanceTo(at)), best);
                return best;
            }
        }
        ProjectSeele.LOGGER.warn("CINEMA pilot: {} at {} stands in blocks and no clear place is within {} blocks", unitName(), at, CLEAR_REACH);
        return at;
    }
    private static final int CLEAR_REACH = 16;
    private static final double KERB = 3;

    /**
     * Server thread, once the client has the placed unit where the server has it (a ridden Unit's position is its
     * pilot's client's: boarded while the client still had it elsewhere, every packet after asks the server to move
     * it back there). True once the player rides it.
     */
    boolean board(MinecraftServer server, ServerLevel level, ServerPlayer player)
    {
        if (player.isPassenger() && player.getVehicle() instanceof EvaUnit01Entity riding && riding.getUnitVariant() == unit) return true;
        if (carrier) return boardCarrier(level, player);
        EvaUnit01Entity eva = EvaLogisticsDirector.canonicalUnit(level, unit);
        if (eva == null) return false;
        if (player.isPassenger()) player.stopRiding();
        player.setGameMode(GameType.CREATIVE);
        // As the motion lab does: the player is brought into the unit's chunk before the passenger link is made.
        player.teleportTo(level, eva.getX(), eva.getY() + 2, eva.getZ(), yaw, 0);
        if (!eva.boardFromExternalPlug(player, plug))
            throw new IllegalStateException(unitName() + " refused the pilot (launching, in repair, wrecked or occupied)");
        CinemaServerSync.pilotVehicle = eva.getUUID();
        unitToReset = reset ? unit : -1;
        if (weapon >= 0 && !eva.selectMotionLabWeapon(weapon))
            ProjectSeele.LOGGER.warn("CINEMA pilot: {} could not take weapon {}", unitName(), weapon);
        if (battery >= 0) setPower(eva, battery);
        player.getCapability(EvaPilotCapability.DATA).ifPresent(data -> data.setSynchronization(sync));
        ProjectSeele.LOGGER.info("CINEMA pilot boarded {} at {} yaw {} (weapon {}, battery {}; {})", unitName(), eva.position(), yaw,
                eva.getWeapon(), eva.getPowerTicks(), state(eva));
        return true;
    }

    /** Server thread: the pilot steps off the boarding bridge into the hanging plug, as through its hatch. */
    private boolean boardCarrier(ServerLevel level, ServerPlayer player)
    {
        if (player.getVehicle() instanceof EntryPlugCarrierEntity riding && riding.getAssignedVariant() == unit) return true;
        EntryPlugCarrierEntity plug = EntryPlugDirector.canonical(level, unit);
        if (plug == null) return false;
        // Just after the world opens the R52 assembly is still commissioning (or the plug is still on its way back to
        // the dock): boarding is tried again each tick until the prepare phase times out, with the reason logged.
        if (NervOriginalActorsR52.managed(plug) && !NervOriginalActorsR52.boardingAllowed(level, plug, player))
        {
            refusal = unitName() + "'s entry plug is not open for boarding yet (R52 runtime ready " + NervRouteRuntimeR52.ready(level)
                    + ", stage " + plug.getInsertionStage() + ", occupied " + plug.isVehicle() + ", boarding anchor "
                    + NervOriginalActorsR52.boardingAnchor(level, plug) + ", sortie " + NervRouteRuntimeR52.sortieStatusR53(level) + ")";
            if (level.getGameTime() >= nextRefusalLog)
            {
                nextRefusalLog = level.getGameTime() + 100;
                ProjectSeele.LOGGER.info("CINEMA pilot waits: {}", refusal);
            }
            return false;
        }
        if (player.isPassenger()) player.stopRiding();
        player.setGameMode(GameType.CREATIVE);
        Vec3 stand = NervOriginalActorsR52.boardingAnchor(level, plug);
        if (stand == null) stand = plug.position().add(0, 1, 0);
        player.teleportTo(level, stand.x, stand.y, stand.z, yaw, 0);
        if (!plug.boardPassenger(player))
            throw new IllegalStateException(unitName() + "'s entry plug refused the pilot (stage " + plug.getInsertionStage()
                    + ", occupied " + plug.isVehicle() + ")");
        unitToReset = reset ? unit : -1;
        player.getCapability(EvaPilotCapability.DATA).ifPresent(data -> data.setSynchronization(sync));
        ProjectSeele.LOGGER.info("CINEMA pilot boarded {}'s entry plug at {} (stood at {})", unitName(), plug.position(), stand);
        return true;
    }

    /** What can keep a boarded unit from moving, aiming or being drawn as piloted, for the boarding log line. */
    static String state(EvaUnit01Entity eva)
    {
        return String.format(Locale.ROOT, "logistics lock %s, service hold %s, transport frame %s, shutdown %s, activation %d, powered %s",
                eva.isNervLogisticsLocked(), com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(eva),
                com.projectseele.entity.EvaMechanicalFrameR52.active(eva), com.projectseele.entity.EvaShutdownR30.mode(eva),
                eva.getActivationTicks(), eva.isPoweredOn());
    }

    @SuppressWarnings("unchecked")
    private static void setPower(EvaUnit01Entity eva, int ticks)
    {
        try
        {
            var field = EvaUnit01Entity.class.getDeclaredField("DATA_POWER_TICKS");
            field.setAccessible(true);
            eva.getEntityData().set((EntityDataAccessor<Integer>) field.get(null), ticks);
        }
        catch (ReflectiveOperationException problem)
        {
            ProjectSeele.LOGGER.warn("CINEMA pilot: battery not set", problem);
        }
    }

    /** Server thread: the pilot leaves, the last piloted unit goes home and the held chunks are let go. */
    static void release(MinecraftServer server)
    {
        CinemaServerSync.pilotVehicle = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers())
            if (player.isPassenger()) player.stopRiding();
        if (unitToReset >= 0) CinemaServerSync.run(server, "seele eva reset " + NAMES[unitToReset]);
        unitToReset = -1;
        if (heldLevel != null) for (ChunkPos c : HELD) heldLevel.setChunkForced(c.x, c.z, false);
        HELD.clear();
        heldLevel = null;
    }
}
