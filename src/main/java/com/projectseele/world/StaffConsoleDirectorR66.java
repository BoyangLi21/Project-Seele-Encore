package com.projectseele.world;

import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import com.projectseele.alarm.AngelAlarmSystem;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.NervStaffEntity;
import com.projectseele.registry.ModEntities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66 (owner, 2026-12-07: "发射等按键别忘了还是让NPC去按一下，就是象征意义的就好了"): the command rooms' posted staff
 * work their consoles. It reads the launch board, the alarm, the operation, the city and the Yashima gun, and answers
 * their changes with gestures (StaffCuesR66) at the stations of one table (StaffStationsR66).
 * <p>
 * For show only. It uses no block, sends no order, and nothing in the mod asks what it is doing: StaffConsoleR66Test
 * holds every call it makes against a list, and looks through the mod's classes for anyone calling it. Its people are
 * never busy(), so an order takes one at once; the officers who can carry an order out by hand (StaffAuthorityR25)
 * never leave their posts for it, and somebody being talked to is left alone.
 * <p>
 * A room with no player near sleeps: one distance check a player every five ticks.
 * <p>
 * A station may bring an operator of the table's own (StaffStationsR66.Own): he is there, at his post, while a player
 * is near the room and his console and seat stand, is never saved, and can be given no order (StaffAuthorityR25).
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class StaffConsoleDirectorR66
{
    private static final int WATCH_TICKS = 5, CITY_TICKS = 20, MUSTER_TICKS = 40, TABLE_TICKS = 200;
    /** The operators stay at their consoles this long after the last of it. */
    private static final int WIND_DOWN = 200;
    private static final int GREETED = 120, CUE_LIFE = 110, WALK_LIMIT = 200;
    /** A player this close to a console gets its keys: whoever works there goes back to his post. */
    private static final double YIELD = 1.8;
    /** A seat is given up to a player who comes right up to it; sitting down and getting up take this long. */
    private static final double SEAT_YIELD = .9;
    private static final int SLIDE_TICKS = 9;

    private enum Place { POST, CONSOLE, VISIT, AWAY }

    private record Act(int gesture, long from, long until) {}

    private static final class Worker
    {
        final NervStaffEntity npc;
        final StaffStationsR66.Station station;
        final boolean walks;
        final ArrayDeque<Act> cues = new ArrayDeque<>();
        Place place = Place.AWAY;
        boolean paused = true, alone, usable;
        /** Under way: where to, what it is when there, and since when. */
        Vec3 walk;
        Place walkTo;
        long walkSince, nextWalk, closeSince;
        Worker visited;
        /** On his seat (the station's sit point); on the way down to it (1) or up from it (-1), and since when. */
        boolean sat;
        int slide, slideTicks = SLIDE_TICKS;
        long slideSince;
        /** The gesture under way, the turn it waits for, its end; the next idle one; the key's click. */
        int gesture, length;
        boolean turning;
        Vec3 point;
        long since, until, nextIdle, click;

        Worker(NervStaffEntity npc, StaffStationsR66.Station station, long now)
        {
            this.npc = npc;
            this.station = station;
            this.walks = station.walk() && !StaffAuthorityR25.commandContact(npc);
            this.nextIdle = now + npc.getRandom().nextInt(60);
        }
    }

    private static final class RoomState
    {
        final StaffStationsR66.Room room;
        final Map<UUID, Worker> workers = new HashMap<>();
        /** The operators the table brings itself, by station id. */
        final Map<String, NervStaffEntity> own = new HashMap<>();
        Vec3 offset = Vec3.ZERO;
        boolean awake;
        StaffCuesR66.Facts facts;
        long busyUntil;

        RoomState(StaffStationsR66.Room room)
        {
            this.room = room;
        }
    }

    private static List<RoomState> rooms;
    private static long tableChecked = Long.MIN_VALUE / 2, tableModified = -1, cityRead = Long.MIN_VALUE / 2;
    private static int cityMotion;

    private StaffConsoleDirectorR66() {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event)
    {
        rooms = null;
        tableChecked = Long.MIN_VALUE / 2;
        tableModified = -1;
        cityRead = Long.MIN_VALUE / 2;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        boolean watch = now % WATCH_TICKS == 0;
        if (!watch && !anyAwake()) return;
        ServerLevel level = server.getLevel(FacilitySchemaV2.DIMENSION);
        if (level == null) return;
        try
        {
            if (watch) watch(level, now);
            for (RoomState state : rooms == null ? List.<RoomState>of() : rooms)
                if (state.awake) for (Worker w : List.copyOf(state.workers.values())) tick(level, state, w, now);
        }
        catch (RuntimeException fault)
        {
            // A show must not stop the server, nor repeat its fault every tick.
            ProjectSeele.LOGGER.error("R66 staff consoles: stopped until the server restarts", fault);
            tableChecked = Long.MAX_VALUE / 2;
            var stopped = rooms;
            rooms = List.of();
            if (stopped != null) stopped.forEach(state ->
            {
                sleep(state);
                dismiss(state);
            });
        }
    }

    private static boolean anyAwake()
    {
        if (rooms != null) for (RoomState state : rooms) if (state.awake) return true;
        return false;
    }

    // ----- the rooms -----

    private static void watch(ServerLevel level, long now)
    {
        boolean on = SeeleConfig.STAFF_CONSOLES.get();
        if (on && now - tableChecked >= TABLE_TICKS && !level.players().isEmpty()) table(level, now);
        if (rooms == null) return;
        StaffCuesR66.Facts facts = null;
        for (RoomState state : rooms)
        {
            boolean close = on && close(level, state);
            own(level, state, close);
            // While the installation holds its personnel (NervStaffEntity.tick) nobody moves.
            boolean awake = close && !(NervRouteRuntimeR52.claimed(level) && !NervOriginalActorsR52.mappedPersonnel(level));
            if (!awake)
            {
                if (state.awake) sleep(state);
                continue;
            }
            if (facts == null) facts = read(level, now);
            if (!state.awake)
            {
                state.awake = true;
                state.facts = null;
                state.busyUntil = 0;
                ProjectSeele.LOGGER.info("R66 staff consoles: room {} awake, busy={}", state.room.id(), facts.busy());
            }
            if (facts.busy()) state.busyUntil = now + WIND_DOWN;
            for (var happening : StaffCuesR66.changes(state.facts, facts))
                for (var cue : StaffCuesR66.cues(happening))
                    for (Worker w : state.workers.values())
                        if (cue.role().equals(StaffCuesR66.ALL) || cue.role().equals(w.station.role()))
                        {
                            if (w.cues.size() >= 6) w.cues.removeFirst();
                            w.cues.add(new Act(cue.gesture(), now + cue.delay(), now + cue.delay() + CUE_LIFE));
                        }
            state.facts = facts;
            if (now % MUSTER_TICKS == 0 || state.workers.isEmpty()) muster(level, state, now);
            for (Worker w : state.workers.values())
            {
                w.alone = leftAlone(level, w.npc);
                w.usable = usable(level, state, w);
            }
        }
    }

    /** The world's own table if it has one, else the jar's. A table that cannot be read leaves the last one in force. */
    private static void table(ServerLevel level, long now)
    {
        tableChecked = now;
        var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve(StaffStationsR66.WORLD_FILE);
        try
        {
            long modified = Files.isRegularFile(file) ? Files.getLastModifiedTime(file).toMillis() : 0;
            if (rooms != null && modified == tableModified) return;
            tableModified = modified;
            var table = modified == 0 ? StaffStationsR66.builtIn()
                    : StaffStationsR66.parse(JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject());
            if (rooms != null) rooms.forEach(state ->
            {
                sleep(state);
                dismiss(state);
            });
            rooms = table.stream().map(RoomState::new).toList();
            ProjectSeele.LOGGER.info("R66 staff consoles: {} rooms, {} stations from {}", table.size(),
                    table.stream().mapToInt(r -> r.stations().size()).sum(), modified == 0 ? "the jar" : file.getFileName());
        }
        catch (Exception rejected)
        {
            ProjectSeele.LOGGER.warn("R66 staff consoles: table not used: {}", rejected.toString());
            if (rooms == null) rooms = StaffStationsR66.builtIn().stream().map(RoomState::new).toList();
        }
    }

    /** A player is near the room, its middle is loaded and the headquarters' frame known. */
    private static boolean close(ServerLevel level, RoomState state)
    {
        double[] b = state.room.bounds();
        Vec3 offset = Vec3.ZERO;
        if (state.room.headquarters() && NervRouteRuntimeR52.claimed(level))
        {
            var frame = NervHeadquartersFrameR52.frame(level);
            if (frame == null) return false;
            offset = Vec3.atLowerCornerOf(frame.translation());
        }
        Vec3 middle = new Vec3((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2).add(offset);
        boolean near = false;
        for (var player : level.players())
            if (player.distanceToSqr(middle) <= state.room.near() * state.room.near()) near = true;
        if (!near || !level.hasChunkAt(BlockPos.containing(middle))) return false;
        state.offset = offset;
        return true;
    }

    /**
     * The table's own operators (StaffStationsR66.Own): each at his post while a player is near the room and his
     * console and seat stand; muster() then finds him as it finds the posted staff, by his member id.
     */
    private static void own(ServerLevel level, RoomState state, boolean close)
    {
        if (!close)
        {
            dismiss(state);
            return;
        }
        for (var station : state.room.stations())
        {
            var who = station.own();
            if (who == null) continue;
            var there = state.own.get(station.id());
            if (there != null && there.isAlive() && !there.isRemoved()) continue;
            state.own.remove(station.id());
            Vec3 post = at(state, who.post());
            BlockPos cell = BlockPos.containing(post);
            if (!level.hasChunkAt(cell) || !present(level, state, station) || !new World(level).floor(cell.getX(), cell.getY(), cell.getZ())) continue;
            UUID id = UUID.nameUUIDFromBytes(("projectseele:own-r66/" + state.room.id() + "/" + station.id()).getBytes(StandardCharsets.UTF_8));
            var left = level.getEntity(id);
            if (left != null)
            {
                if (left instanceof NervStaffEntity staff && staff.isAlive() && staff.isCrew()) state.own.put(station.id(), staff);
                continue;
            }
            var npc = ModEntities.NERV_STAFF.get().create(level);
            if (npc == null) return;
            npc.setUUID(id);
            npc.crew();
            npc.assign(who.member(), who.name(), "operator", who.skin(), cell);
            npc.stationYaw(who.yaw());
            npc.moveTo(post.x, post.y, post.z, who.yaw(), 0);
            // (crew(): he is never let fall onto his floor, and a path is made only for somebody on the ground)
            npc.setOnGround(true);
            npc.yBodyRot = who.yaw();
            npc.setYHeadRot(who.yaw());
            if (level.noCollision(npc) && level.addFreshEntity(npc)) state.own.put(station.id(), npc);
        }
    }

    private static void dismiss(RoomState state)
    {
        for (NervStaffEntity npc : state.own.values()) if (!npc.isRemoved()) npc.discard();
        state.own.clear();
    }

    /** Everybody stops where he is: nobody is moved home unseen (NervStaffEntity: never through a locked door). */
    private static void sleep(RoomState state)
    {
        state.awake = false;
        for (Worker w : state.workers.values())
        {
            // (a reserve desk's extra goes with the room; the table's own operator stays while a player is near: own())
            if (w.station.crew() && w.npc.isCrew()) w.npc.discard();
            else if (w.npc.free()) halt(w);
        }
        state.workers.clear();
    }

    /** One reading of the records; nothing in them is changed, and no chunk or entity is loaded for it. */
    private static StaffCuesR66.Facts read(ServerLevel level, long now)
    {
        // (the moving city is read from its 96 towers: once a second will do)
        if (now - cityRead >= CITY_TICKS || now < cityRead)
        {
            cityRead = now;
            cityMotion = city(level);
        }
        var units = LaunchBoardServerR66.recent(level.getServer()).units().stream().map(LaunchBoardR66.Unit::status).toList();
        var campaign = TvCampaignSavedData.peek(level);
        String mission = campaign != null && DialogueContextR66.contexts(0, campaign.active, campaign.phase).contains(DialogueContextR66.MISSION)
                ? campaign.active : "";
        boolean alert = AngelAlarmSystem.sounding() || !mission.isEmpty() && campaign.phase.equals("alert");
        var gun = mission.equals("ramiel") ? TvYashimaSavedDataR50.peek(level) : null;
        return new StaffCuesR66.Facts(units, alert, mission, cityMotion, gun == null ? 0 : gun.shots,
                gun == null || gun.coolantReady && gun.reloadReady);
    }

    private static int city(ServerLevel level)
    {
        BlockPos origin = IntegratedNervMapBuilder.tokyo3Origin(level);
        int depth, target;
        try
        {
            if (CityCreateDistrictR45.owns(level, origin))
            {
                var status = CityCreateDistrictR45.status(level, origin);
                depth = status.depth();
                target = status.targetDepth();
            }
            else
            {
                var district = Tokyo3RetractionSavedData.get(level).get(origin).orElse(null);
                if (district == null) return StaffCuesR66.CITY_STILL;
                depth = district.depth();
                target = district.targetDepth();
            }
        }
        catch (RuntimeException loading)
        {
            return StaffCuesR66.CITY_STILL;
        }
        return target > depth ? StaffCuesR66.CITY_LOWERING : target < depth ? StaffCuesR66.CITY_RAISING : StaffCuesR66.CITY_STILL;
    }

    // ----- who works where -----

    private static void muster(ServerLevel level, RoomState state, long now)
    {
        double[] b = state.room.bounds();
        AABB area = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]).move(state.offset);
        state.workers.values().removeIf(w -> w.npc.isRemoved() || !w.npc.isAlive());
        var people = level.getEntitiesOfClass(NervStaffEntity.class, area, npc -> npc.isAlive() && !npc.isPassenger());
        for (NervStaffEntity npc : people)
        {
            if (state.workers.containsKey(npc.getUUID())) continue;
            for (var station : state.room.stations())
            {
                boolean his = station.staff().isEmpty()
                        ? Vec3.atBottomCenterOf(npc.station()).distanceToSqr(at(state, station.feet())) <= 1.5 * 1.5
                        : station.staff().equals(npc.memberId());
                if (!his || state.workers.values().stream().anyMatch(w -> w.station == station)) continue;
                state.workers.put(npc.getUUID(), new Worker(npc, station, now));
                break;
            }
        }
        if (SeeleConfig.RESERVE_CREW.get()) crew(level, state, now);
        else state.workers.values().removeIf(w ->
        {
            boolean extra = w.station.crew() && w.npc.isCrew();
            if (extra) w.npc.discard();
            return extra;
        });
    }

    /** One extra a muster, at a crew desk nobody holds. NervStaffEntity.crew: never saved. */
    private static void crew(ServerLevel level, RoomState state, long now)
    {
        int number = 0;
        for (var station : state.room.stations())
        {
            if (!station.crew()) continue;
            number++;
            if (state.workers.values().stream().anyMatch(w -> w.station == station) || !present(level, state, station)) continue;
            Vec3 feet = at(state, station.feet());
            var npc = ModEntities.NERV_STAFF.get().create(level);
            if (npc == null) return;
            npc.setUUID(UUID.nameUUIDFromBytes(("projectseele:crew-r66/" + state.room.id() + "/" + station.id()).getBytes(StandardCharsets.UTF_8)));
            npc.crew();
            npc.assign("crew/r66/" + state.room.id() + "/" + station.id(), "NERV 操作员 0" + number, "operator", "operator", BlockPos.containing(feet));
            npc.stationYaw(station.yaw());
            npc.moveTo(feet.x, feet.y, feet.z, station.yaw(), 0);
            npc.yBodyRot = station.yaw();
            npc.setYHeadRot(station.yaw());
            if (!level.noCollision(npc) || level.getEntity(npc.getUUID()) != null || !level.addFreshEntity(npc)) continue;
            state.workers.put(npc.getUUID(), new Worker(npc, station, now));
            return;
        }
    }

    private static Vec3 at(RoomState state, double[] point)
    {
        return new Vec3(point[0], point[1], point[2]).add(state.offset);
    }

    private static BlockPos block(RoomState state, int[] cell)
    {
        return new BlockPos(cell[0], cell[1], cell[2]).offset(BlockPos.containing(state.offset));
    }

    /** The console (and the chair, where the table names one) is there, and a floor to stand on. */
    private static boolean present(ServerLevel level, RoomState state, StaffStationsR66.Station station)
    {
        if (!station.hasConsole()) return false;
        BlockPos console = block(state, station.console()), feet = BlockPos.containing(at(state, station.feet()));
        if (!level.hasChunkAt(console) || !level.hasChunkAt(feet) || level.getBlockState(console).isAir()) return false;
        if (station.seat() != null && level.getBlockState(block(state, station.seat())).isAir()) return false;
        return station.seated() || new World(level).floor(feet.getX(), feet.getY(), feet.getZ());
    }

    /** The station can be worked now: it is there, no player wants its keys, nobody else stands at it. */
    private static boolean usable(ServerLevel level, RoomState state, Worker w)
    {
        if (!present(level, state, w.station)) return false;
        if (!w.walks) return true;
        Vec3 feet = at(state, w.station.feet());
        if (w.station.sit() != null)
        {
            // His own seat: he leaves it to a player who comes right up to it. The keys are reached past him, and the
            // seat's cell is nobody's way, so he stays in it while an officer works the console beside him.
            Vec3 seat = at(state, w.station.sit());
            for (var player : level.players())
                if (!player.isSpectator() && (player.distanceToSqr(seat) < SEAT_YIELD * SEAT_YIELD || !w.sat && player.distanceToSqr(feet) < .64)) return false;
            if (w.sat) return true;
        }
        else for (var player : level.players())
            if (!player.isSpectator() && player.distanceToSqr(feet) < YIELD * YIELD) return false;
        for (Worker other : state.workers.values())
        {
            if (other == w) continue;
            double distance = other.npc.distanceToSqr(feet);
            // An officer carrying an order out needs the room at the keys.
            if (distance < .64 || other.npc.busy() && distance < 9) return false;
        }
        return true;
    }

    private static boolean leftAlone(ServerLevel level, NervStaffEntity npc)
    {
        if (npc.greetedWithin(GREETED) || StaffConversationR24.inConversation(npc) || StaffCommandBookR24.order(npc) != null) return true;
        for (var order : StaffPilotOrdersR25.pending(level)) if (order.officer().equals(npc.getUUID())) return true;
        return false;
    }

    // ----- one person -----

    private static void halt(Worker w)
    {
        if (w.walk != null)
        {
            w.npc.getNavigation().stop();
            w.npc.setDeltaMovement(Vec3.ZERO);
            w.npc.setNoAi(true);
            w.walk = null;
        }
        w.gesture = StaffGestureR66.NONE;
        w.npc.endWork();
    }

    private static void tick(ServerLevel level, RoomState state, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        if (npc.isRemoved() || !npc.free())
        {
            // An order, or the walk back from one: the entity has dropped this work itself.
            w.walk = null;
            w.gesture = StaffGestureR66.NONE;
            w.paused = true;
            return;
        }
        if (w.alone)
        {
            if (!w.paused) halt(w);
            w.paused = true;
            return;
        }
        if (w.paused)
        {
            w.paused = false;
            w.slide = 0;
            w.place = where(state, w);
            // Sits down on the chair he is posted at.
            if (w.station.seated() && w.place == Place.CONSOLE)
            {
                Vec3 chair = at(state, w.station.feet());
                npc.setPos(chair.x, chair.y, chair.z);
            }
            // Found on his seat (the room woke, or he was talked to there) he is sitting, beside it he stands.
            if (w.walks && w.station.sit() != null && w.place == Place.CONSOLE)
            {
                Vec3 spot = at(state, w.sat ? w.station.sit() : w.station.feet());
                npc.setPos(spot.x, spot.y, spot.z);
            }
        }
        if (w.slide != 0)
        {
            slide(state, w, now);
            return;
        }
        if (w.walk != null)
        {
            walk(level, state, w, now);
            return;
        }
        boolean busy = now < state.busyUntil, stay = busy || w.station.keep();
        if (w.sat)
        {
            // Up from the seat first, whatever takes him away from it.
            if (!(stay && w.usable) && (w.gesture == StaffGestureR66.NONE || !w.usable))
            {
                seat(state, w, -1, now);
                return;
            }
        }
        else if (w.walks && now >= w.nextWalk && (w.gesture == StaffGestureR66.NONE || w.place != Place.CONSOLE || !w.usable))
        {
            if (stay && w.usable)
            {
                if ((w.place == Place.POST || w.place == Place.AWAY || w.place == Place.VISIT && w.gesture == StaffGestureR66.NONE)
                        && set(level, state, w, at(state, w.station.feet()), Place.CONSOLE, now)) return;
            }
            else if (w.place != Place.POST && set(level, state, w, Vec3.atBottomCenterOf(npc.station()), Place.POST, now)) return;
        }
        // Beside his seat with nothing in hand: he sits down.
        if (!w.sat && w.walks && w.station.sit() != null && w.place == Place.CONSOLE && stay && w.usable && w.gesture == StaffGestureR66.NONE)
        {
            seat(state, w, 1, now);
            return;
        }
        gesture(level, state, w, busy, now);
        if (w.walk == null) face(state, w, busy);
    }

    private static Place where(RoomState state, Worker w)
    {
        Vec3 here = w.npc.position();
        double stand = w.station.feet() == null ? Double.MAX_VALUE : here.distanceToSqr(at(state, w.station.feet()));
        // (a pause can catch him between his seat and the stand beside it: he is at the nearer of the two)
        w.sat = w.walks && w.station.sit() != null && here.distanceToSqr(at(state, w.station.sit())) < Math.min(.3, stand);
        if (w.sat) return Place.CONSOLE;
        if (stand < (!w.walks ? 1.5 * 1.5 : w.station.sit() != null ? .3 : .16)) return Place.CONSOLE;
        return !w.walks || w.npc.position().distanceToSqr(Vec3.atBottomCenterOf(w.npc.station())) < 1 ? Place.POST : Place.AWAY;
    }

    // ----- the seat -----

    /** Down onto the seat (1) or up from it (-1): the body's own move, a step sideways with the knees bending. */
    private static void seat(RoomState state, Worker w, int way, long now)
    {
        w.slide = way;
        w.slideSince = now;
        // (a corner seat's stand is across the corner from it: the longer step takes its time)
        w.slideTicks = Math.max(SLIDE_TICKS, Math.round(SLIDE_TICKS * (float) at(state, w.station.feet()).distanceTo(at(state, w.station.sit()))));
        w.gesture = StaffGestureR66.NONE;
        w.turning = false;
        w.click = 0;
        w.npc.work(StaffGestureR66.pack(StaffGestureR66.NONE, 10, way > 0, 0, 0, 0), w.npc.blockPosition());
    }

    private static void slide(RoomState state, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        Vec3 stand = at(state, w.station.feet()), seat = at(state, w.station.sit());
        float t = Mth.clamp((now - w.slideSince) / (float) w.slideTicks, 0, 1);
        t = t * t * (3 - 2 * t);
        if (w.slide < 0) t = 1 - t;
        npc.setPos(Mth.lerp(t, stand.x, seat.x), Mth.lerp(t, stand.y, seat.y), Mth.lerp(t, stand.z, seat.z));
        npc.setYRot(Mth.approachDegrees(npc.getYRot(), w.station.yaw(), 24));
        npc.yBodyRot = npc.getYRot();
        npc.setYHeadRot(Mth.approachDegrees(npc.getYHeadRot(), npc.getYRot(), 24));
        npc.setXRot(Mth.approach(npc.getXRot(), 0, 6));
        if (now - w.slideSince < w.slideTicks) return;
        w.sat = w.slide > 0;
        w.slide = 0;
        w.place = Place.CONSOLE;
        w.nextIdle = now + 6;
        // On his feet again: what sent him up goes on at once.
        if (!w.sat) w.nextWalk = now;
    }

    private static boolean seated(Worker w)
    {
        return w.station.seated() || w.sat;
    }

    // ----- walking -----

    private static boolean set(ServerLevel level, RoomState state, Worker w, Vec3 to, Place as, long now)
    {
        w.nextWalk = now + 100;
        var cells = new World(level);
        int[] box = box(state);
        int floor = Mth.floor(at(state, w.station.feet()).y);
        if (box == null) return false;
        // Round the colleagues, not through them.
        var taken = new ArrayList<AABB>();
        for (Worker other : state.workers.values()) if (other != w) taken.add(other.npc.getBoundingBox());
        // (a cell's own height and the head's: without the third nothing is stepped up, without the one below nothing down)
        java.util.function.Predicate<BlockPos> allowed = p -> p.getY() == floor + 1
                || p.getY() == floor && StaffWalkR66.safe(cells, new int[]{p.getX(), p.getY(), p.getZ()}, box)
                && taken.stream().noneMatch(body -> body.intersects(new AABB(p)));
        w.npc.walkOnly(allowed);
        Path path = w.npc.getNavigation().createPath(BlockPos.containing(to), 0);
        if (path == null || !path.canReach() || !safe(level, state, w, path, 0, path.getNodeCount()))
        {
            w.npc.walkOnly(null);
            return false;
        }
        halt(w);
        w.npc.setNoAi(false);
        if (!w.npc.getNavigation().moveTo(path, now < state.busyUntil ? 1 : .8))
        {
            w.npc.setNoAi(true);
            return false;
        }
        w.npc.walkOnly(allowed);
        w.npc.workWalk();
        w.walk = to;
        w.walkTo = as;
        w.walkSince = now;
        w.closeSince = 0;
        w.place = Place.AWAY;
        return true;
    }

    private static boolean safe(ServerLevel level, RoomState state, Worker w, Path path, int from, int to)
    {
        var cells = new ArrayList<int[]>();
        for (int i = from; i < Math.min(to, path.getNodeCount()); i++)
        {
            var node = path.getNode(i);
            cells.add(new int[]{node.x, node.y, node.z});
        }
        return StaffWalkR66.safe(new World(level), cells, box(state), Mth.floor(at(state, w.station.feet()).y));
    }

    private static int[] box(RoomState state)
    {
        int[] box = state.room.walk();
        int dx = (int) state.offset.x, dz = (int) state.offset.z;
        return box == null ? null : new int[]{box[0] + dx, box[1] + dz, box[2] + dx, box[3] + dz};
    }

    private static void walk(ServerLevel level, RoomState state, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        double dx = w.walk.x - npc.getX(), dz = w.walk.z - npc.getZ(), distance = Math.sqrt(dx * dx + dz * dz);
        Path path = npc.getNavigation().getPath();
        // The way is looked at again as it is walked: a door shut or a trapdoor opened since ends it.
        boolean blocked = now % 5 == 0 && path != null && !path.isDone()
                && !safe(level, state, w, path, path.getNextNodeIndex(), path.getNextNodeIndex() + 3);
        if (!blocked && npc.getNavigation().isDone() && distance < 1.2)
        {
            if (w.closeSince == 0) w.closeSince = now;
            // The last half block, inside the cell the path has already found safe.
            npc.getMoveControl().setWantedPosition(w.walk.x, w.walk.y, w.walk.z, .6);
        }
        boolean there = distance < .1 || w.closeSince > 0 && now - w.closeSince > 30 && distance < .4;
        if (!there && !blocked && now - w.walkSince < WALK_LIMIT && !(npc.getNavigation().isDone() && distance >= 1.2)) return;
        Place reached = there ? w.walkTo : Place.AWAY;
        halt(w);
        w.place = reached;
        if (!there) w.nextWalk = now + 200;
        else if (reached == Place.VISIT) w.nextWalk = now + 90;
        w.nextIdle = now + 4;
    }

    private record World(ServerLevel level) implements StaffWalkR66.Cells
    {
        @Override
        public boolean clear(int x, int y, int z)
        {
            // Air at the feet (no plate, no wire, no key lying there); at the head a key on the wall at most.
            BlockPos feet = new BlockPos(x, y, z);
            if (!level.hasChunkAt(feet) || !level.getBlockState(feet).isAir()) return false;
            var head = level.getBlockState(feet.above());
            return head.isAir() || head.getBlock() instanceof ButtonBlock;
        }

        @Override
        public boolean open(int x, int y, int z)
        {
            BlockPos feet = new BlockPos(x, y, z);
            return level.hasChunkAt(feet) && passable(feet) && passable(feet.above());
        }

        private boolean passable(BlockPos at)
        {
            var state = level.getBlockState(at);
            return state.is(BlockTags.CLIMBABLE) || state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN)
                    || state.getCollisionShape(level, at).isEmpty();
        }

        @Override
        public boolean floor(int x, int y, int z)
        {
            BlockPos at = new BlockPos(x, y - 1, z);
            if (!level.hasChunkAt(at)) return false;
            var state = level.getBlockState(at);
            return !(state.getBlock() instanceof TrapDoorBlock) && state.isFaceSturdy(level, at, Direction.UP);
        }
    }

    // ----- gestures -----

    private static void gesture(ServerLevel level, RoomState state, Worker w, boolean busy, long now)
    {
        if (w.turning)
        {
            // The arm goes out once the body faces the console.
            if (Math.abs(Mth.wrapDegrees(yaw(state, w, busy) - w.npc.getYRot())) < 12 || now - w.since > 20) start(state, w, now);
            return;
        }
        if (w.click > 0 && now >= w.click)
        {
            w.click = 0;
            level.playSound(null, w.point.x, w.point.y, w.point.z, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .12F,
                    1.2F + w.npc.getRandom().nextFloat() * .2F);
        }
        w.cues.removeIf(cue -> now > cue.until());
        boolean over = w.gesture == StaffGestureR66.NONE || now >= w.until;
        for (Act cue : w.cues)
        {
            if (now < cue.from()) continue;
            // A cue breaks off idle work; a press is always finished.
            if (!over && w.gesture == StaffGestureR66.PRESS) return;
            if (cue.gesture() == StaffGestureR66.PRESS && w.station.hasConsole() && w.place != Place.CONSOLE)
            {
                // On the way to the console: the key is still pressed if he gets there in time.
                continue;
            }
            w.cues.remove(cue);
            begin(state, w, cue.gesture(), cue.gesture() == StaffGestureR66.PRESS ? StaffGestureR66.PRESS_TICKS : 60, now);
            return;
        }
        if (!over) return;
        if (w.gesture != StaffGestureR66.NONE)
        {
            w.gesture = StaffGestureR66.NONE;
            w.nextIdle = now + (busy ? 4 + w.npc.getRandom().nextInt(24) : 200 + w.npc.getRandom().nextInt(500));
            // Stays turned as he is; the arms go down.
            w.npc.work(StaffGestureR66.pack(StaffGestureR66.NONE, 10, seated(w), 0, 0, 0), w.npc.blockPosition());
        }
        if (now >= w.nextIdle) idle(level, state, w, busy, now);
    }

    /** Between events: hands on the keys, eyes on the screen, a word with a neighbour; in peacetime a little of it. */
    private static void idle(ServerLevel level, RoomState state, Worker w, boolean busy, long now)
    {
        RandomSource random = w.npc.getRandom();
        int roll = random.nextInt(100);
        w.nextIdle = now + (busy ? 40 : 300);
        if (w.place == Place.VISIT) return;
        if (w.place == Place.CONSOLE && w.usable)
        {
            if (busy && w.walks && !w.sat && roll < 4 && visit(level, state, w, now)) return;
            if (roll < (busy ? 60 : 50)) begin(state, w, StaffGestureR66.TYPE, 50 + random.nextInt(busy ? 90 : 40), now);
            else if (busy && roll < 70) begin(state, w, StaffGestureR66.PRESS, StaffGestureR66.PRESS_TICKS, now);
            else if (roll < 86) begin(state, w, StaffGestureR66.LOOK, 30 + random.nextInt(40), now);
            else begin(state, w, roll < 94 ? StaffGestureR66.LEAN : StaffGestureR66.REPORT, 50, now);
            return;
        }
        if (roll < 60) begin(state, w, StaffGestureR66.LOOK, 60 + random.nextInt(busy ? 90 : 40), now);
        else if (roll < 75) begin(state, w, StaffGestureR66.LEAN, 50, now);
        else if (busy && roll < 88 && !w.station.role().equals(StaffCuesR66.DEPUTY)) begin(state, w, StaffGestureR66.REPORT, 50, now);
        else if (busy && roll < 93 && w.station.role().equals(StaffCuesR66.COMMAND)) begin(state, w, StaffGestureR66.POINT, 50, now);
    }

    /** Over to a colleague's console for a moment; afterwards tick() sends him back to his own. */
    private static boolean visit(ServerLevel level, RoomState state, Worker w, long now)
    {
        for (Worker other : state.workers.values())
        {
            if (other == w || other.station.visit() == null || other.place != Place.CONSOLE || other.paused) continue;
            Vec3 spot = at(state, other.station.visit());
            if (level.players().stream().anyMatch(p -> p.distanceToSqr(spot) < 1.5)
                    || state.workers.values().stream().anyMatch(o -> o != w && o.npc.distanceToSqr(spot) < .64)) continue;
            if (!set(level, state, w, spot, Place.VISIT, now)) return false;
            w.visited = other;
            w.cues.add(new Act(StaffGestureR66.LEAN, now, now + WALK_LIMIT));
            return true;
        }
        return false;
    }

    private static void begin(RoomState state, Worker w, int gesture, int length, long now)
    {
        // A key only from the console itself, and only one the arm can reach; otherwise he looks at the screen.
        if (gesture == StaffGestureR66.PRESS || gesture == StaffGestureR66.TYPE)
        {
            Vec3 reach = w.station.hasConsole() ? at(state, w.station.reach()) : null;
            // (seated on the low seat his shoulders are a thigh's length lower)
            if (reach == null || w.place != Place.CONSOLE || !w.usable || !StaffReachR66.reachable(StaffReachR66.local(
                    reach.x - w.npc.getX(), reach.y - w.npc.getY() + (w.sat ? StaffReachR66.SEAT_DROP : 0), reach.z - w.npc.getZ(), w.station.yaw())))
            {
                gesture = StaffGestureR66.LOOK;
                length = 50;
            }
            else w.point = reach;
        }
        if (gesture == StaffGestureR66.LOOK || gesture == StaffGestureR66.POINT || gesture == StaffGestureR66.REPORT)
            w.point = at(state, state.room.screen());
        else if (gesture == StaffGestureR66.LEAN)
        {
            Worker next = w.place == Place.VISIT && w.visited != null ? w.visited : neighbour(state, w);
            w.point = next == null ? at(state, state.room.screen()) : next.npc.getEyePosition();
            if (next == null) gesture = StaffGestureR66.LOOK;
        }
        w.gesture = gesture;
        w.length = length;
        w.since = now;
        w.until = now + length + 20;
        w.click = 0;
        w.turning = true;
    }

    private static void start(RoomState state, Worker w, long now)
    {
        w.turning = false;
        w.until = now + (w.gesture == StaffGestureR66.PRESS ? StaffGestureR66.PRESS_TICKS : (w.length + 9) / 10 * 10);
        if (w.gesture == StaffGestureR66.PRESS) w.click = now + StaffGestureR66.CONTACT;
        w.npc.work(StaffGestureR66.pack(w.gesture, w.length, seated(w), w.point.x, w.point.y, w.point.z), BlockPos.containing(w.point));
    }

    private static Worker neighbour(RoomState state, Worker w)
    {
        Worker nearest = null;
        for (Worker other : state.workers.values())
            if (other != w && Math.abs(other.npc.getY() - w.npc.getY()) < 2 && other.npc.distanceToSqr(w.npc) < 100
                    && (nearest == null || other.npc.distanceToSqr(w.npc) < nearest.npc.distanceToSqr(w.npc))) nearest = other;
        return nearest;
    }

    // ----- facing -----

    /** Where the body turns: the console's own way, turned aside no further than the head needs; at a post to the screen. */
    private static float yaw(RoomState state, Worker w, boolean busy)
    {
        boolean hands = w.gesture == StaffGestureR66.PRESS || w.gesture == StaffGestureR66.TYPE;
        if (w.place == Place.CONSOLE && (hands || seated(w))) return w.station.yaw();
        float look = w.gesture == StaffGestureR66.NONE || w.point == null || hands ? Float.NaN : toward(w.npc, w.point);
        if (w.place == Place.CONSOLE) return Float.isNaN(look) ? w.station.yaw() : aside(w.station.yaw(), look, 55);
        float post = busy ? toward(w.npc, at(state, state.room.screen())) : w.npc.stationYaw();
        if (Float.isNaN(look)) return post;
        return w.gesture == StaffGestureR66.POINT || w.place == Place.VISIT ? look : aside(post, look, 55);
    }

    private static float aside(float body, float look, float most)
    {
        float turn = Mth.wrapDegrees(look - body);
        return Math.abs(turn) <= most ? body : look - Math.copySign(most, turn);
    }

    private static float toward(NervStaffEntity npc, Vec3 point)
    {
        return (float) Math.toDegrees(Math.atan2(-(point.x - npc.getX()), point.z - npc.getZ()));
    }

    private static void face(RoomState state, Worker w, boolean busy)
    {
        NervStaffEntity npc = w.npc;
        float body = yaw(state, w, busy), off = Math.abs(Mth.wrapDegrees(body - npc.getYRot()));
        if (w.gesture == StaffGestureR66.NONE && !busy && off < 1 && !w.station.seated())
        {
            // Nothing to do and facing as posted: the entity's own idle takes over.
            npc.endWork();
            return;
        }
        if (!npc.atWork()) npc.work(StaffGestureR66.pack(StaffGestureR66.NONE, 10, seated(w), 0, 0, 0), npc.blockPosition());
        npc.setYRot(Mth.approachDegrees(npc.getYRot(), body, 12));
        npc.yBodyRot = npc.getYRot();
        float look = npc.getYRot(), pitch = 0;
        if (w.gesture != StaffGestureR66.NONE && w.point != null)
        {
            double dx = w.point.x - npc.getX(), dy = w.point.y - npc.getEyeY(), dz = w.point.z - npc.getZ();
            look = toward(npc, w.point);
            pitch = Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -40, 40);
        }
        look = npc.getYRot() + Mth.clamp(Mth.wrapDegrees(look - npc.getYRot()), -75, 75);
        npc.setYHeadRot(Mth.approachDegrees(npc.getYHeadRot(), look, 14));
        npc.setXRot(Mth.approach(npc.getXRot(), pitch, 6));
    }
}
