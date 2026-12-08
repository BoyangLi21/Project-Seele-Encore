package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.NervStaffEntity;
import com.projectseele.registry.ModEntities;
import com.projectseele.registry.ModSounds;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66 (owner, 2026-12-08): the hangar's people look busy. While a Unit is made ready for launch or brought home, the
 * technicians of the two piers beside its cage line the side galleries along it, work, point, report and change
 * places; afterwards they go back to their posts. A pier between two Units under way divides its people. Nobody
 * leaves his pier: the moving walkways and the boarding bridges between them are left to the pilots. Keys are worked
 * only where a console stands; in quiet hours one or the other goes round to look at one.
 * <p>
 * For show only, as StaffConsoleDirectorR66: it reads the launch board and moves bodies. No block is used, no order
 * given, and no procedure waits for anybody here. The three posted technicians are the roster's; the rest are extras
 * (NervStaffEntity.crew: never saved) who are there while a player is near the cages.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class HangarCrewR66
{
    static final int FLOOR = -1014;
    /** The middle of the bays of Units 00, 01 and 02; a Unit's chest to look at. */
    static final int[] BAY = {72, 30, -12};
    private static final double UNIT_Y = -1030, UNIT_Z = 328.5;
    /** The piers from west to east, {x0, z0, x1, z1} each, and the Unit on their west and east side (-1 none). */
    static final int[][] PIERS = {{-36, 314, -30, 353}, {6, 314, 12, 353}, {48, 314, 54, 353}, {90, 314, 95, 353}};
    static final int[][] SIDES = {{-1, 2}, {2, 1}, {1, 0}, {0, -1}};
    /** The side gallery's rail row is this far from the bay's middle; its places (clear of the gallery's lamps and of the plug bridge's door at 333-334). */
    static final int RAIL = 18;
    static final int[] PLACES = {329, 324, 318, 322, 331, 326, 337, 339};
    /** The places with a console (HangarConsoleBlockR66, over the rail beside the place); they are taken first. */
    static final int[] CONSOLES = {329, 324, 318};
    /** Somebody at the rail stands this much nearer to it than his cell's middle. */
    private static final double LEAN = .6;
    /** The extras' posts {pier, x, z, yaw}. The roster's hangar/2/0, 1/0 and 0/0 are on the first three piers. */
    static final int[][] EXTRAS = {{0, -31, 350, -90}, {0, -33, 347, 180}, {1, 8, 316, -90}, {1, 10, 317, 90}, {1, 7, 350, 180},
            {2, 50, 316, -90}, {2, 52, 317, 90}, {2, 49, 350, 180}, {3, 92, 351, 90}, {3, 94, 350, 90}, {3, 91, 316, 90}};
    private static final double NEAR = 120;
    private static final int WATCH_TICKS = 10, WIND_DOWN = 160, GREETED = 120, STUCK = 60;

    private static final class Worker
    {
        final NervStaffEntity npc;
        final int number, pier;
        /** The Unit he is called to, or -1; the one whose side he stands at, or -1 at his post; the cell {x, z} he is to stand in, and the way there. */
        int called = -1, unit = -1;
        int[] goal;
        List<double[]> way = List.of();
        int step;
        boolean walking, alone;
        long stepSince, nextTry, nextMove, until, typing;
        Vec3 point;

        Worker(NervStaffEntity npc, int number, int pier)
        {
            this.npc = npc;
            this.number = number;
            this.pier = pier;
        }
    }

    private static final Map<UUID, Worker> WORKERS = new HashMap<>();
    private static final long[] busyUntil = new long[BAY.length];
    private static boolean awake, stopped;

    private HangarCrewR66() {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event)
    {
        WORKERS.clear();
        java.util.Arrays.fill(busyUntil, 0);
        awake = stopped = false;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || stopped) return;
        long now = event.getServer().getTickCount();
        boolean watch = now % WATCH_TICKS == 0;
        if (!watch && !awake) return;
        ServerLevel level = event.getServer().getLevel(FacilitySchemaV2.DIMENSION);
        if (level == null) return;
        try
        {
            if (watch) watch(level, now);
            if (awake) for (Worker w : List.copyOf(WORKERS.values())) tick(level, w, now);
        }
        catch (RuntimeException fault)
        {
            ProjectSeele.LOGGER.error("R66 hangar crew: stopped until the server restarts", fault);
            stopped = true;
            sleep();
        }
    }

    // ----- who is there, and which Unit is under way -----

    private static void watch(ServerLevel level, long now)
    {
        if (!SeeleConfig.STAFF_CONSOLES.get() || !close(level) || !NervRouteRuntimeR52.claimed(level) || !NervOriginalActorsR52.mappedPersonnel(level))
        {
            if (awake) sleep();
            return;
        }
        if (!awake) ProjectSeele.LOGGER.info("R66 hangar crew: awake");
        awake = true;
        var units = LaunchBoardServerR66.recent(level.getServer()).units();
        for (int i = 0; i < BAY.length; i++)
            if (i < units.size() && gathers(units.get(i).status())) busyUntil[i] = now + WIND_DOWN;
        if (now % 40 == 0 || WORKERS.isEmpty()) muster(level);
        for (Worker w : WORKERS.values())
        {
            w.alone = w.npc.greetedWithin(GREETED) || StaffConversationR24.inConversation(w.npc) || StaffCommandBookR24.order(w.npc) != null;
            int west = SIDES[w.pier][0], east = SIDES[w.pier][1];
            boolean first = west >= 0 && now < busyUntil[west], second = east >= 0 && now < busyUntil[east];
            int unit = first && (!second || w.number % 2 == 0) ? west : second ? east : -1;
            if (unit == w.called && w.goal != null) continue;
            if (w.walking && w.npc.free()) halt(w);
            w.called = w.unit = unit;
            w.goal = unit < 0 ? home(w) : place(w, unit, level.random);
            // They do not all set off in one tick, and the first round of a quiet hour comes a while after the work.
            w.nextTry = now + level.random.nextInt(30);
            if (unit < 0) w.nextMove = now + 200 + level.random.nextInt(600);
        }
    }

    /** The Unit is in its cage being made ready, on its way out of it, or coming home to it. */
    static boolean gathers(LaunchBoardR66.Status status)
    {
        return switch (status)
        {
            case PREPARING, ENTRY, DRAINING, GATES, RELEASE, RESETTING, TRANSFER, FAULT, RECOVERING, STOWING -> true;
            default -> false;
        };
    }

    private static boolean close(ServerLevel level)
    {
        Vec3 middle = new Vec3(BAY[1], FLOOR, UNIT_Z);
        boolean near = false;
        for (var player : level.players()) if (player.distanceToSqr(middle) < NEAR * NEAR) near = true;
        return near && level.hasChunkAt(new BlockPos(PIERS[1][0], FLOOR, PIERS[1][3]));
    }

    private static void muster(ServerLevel level)
    {
        WORKERS.values().removeIf(w -> w.npc.isRemoved() || !w.npc.isAlive());
        for (var npc : level.getEntitiesOfClass(NervStaffEntity.class, new AABB(PIERS[0][0] - 4, FLOOR - 1, PIERS[0][1], PIERS[3][2] + 1, FLOOR + 3, PIERS[0][3] + 2), npc -> npc.isAlive()))
        {
            if (WORKERS.containsKey(npc.getUUID())) continue;
            for (int i = 0; i < BAY.length; i++)
                if (npc.memberId().equals("hangar/" + i + "/0")) WORKERS.put(npc.getUUID(), new Worker(npc, 0, 2 - i));
        }
        for (int i = 0; i < EXTRAS.length; i++) extra(level, i);
    }

    private static void extra(ServerLevel level, int i)
    {
        UUID id = UUID.nameUUIDFromBytes(("projectseele:hangar-crew-r66/" + i).getBytes(StandardCharsets.UTF_8));
        if (WORKERS.containsKey(id) || level.getEntity(id) != null) return;
        int pier = EXTRAS[i][0], yaw = EXTRAS[i][3];
        BlockPos post = new BlockPos(EXTRAS[i][1], FLOOR, EXTRAS[i][2]);
        if (!level.hasChunkAt(post) || !StaffWalkR66.safe(new World(level), new int[]{post.getX(), FLOOR, post.getZ()}, PIERS[pier])) return;
        var npc = ModEntities.NERV_STAFF.get().create(level);
        if (npc == null) return;
        npc.setUUID(id);
        npc.crew();
        // The roster's three are 01, 03 and 05.
        npc.assign("crew/r66/hangar/" + i, "NERV 机库整备员 " + (i < 3 ? "0" + (2 * i + 2) : i < 6 ? "0" + (i + 4) : "" + (i + 4)), "technician", "technician", post);
        npc.stationYaw(yaw);
        npc.moveTo(post.getX() + .5, FLOOR, post.getZ() + .5, yaw, 0);
        npc.setOnGround(true);
        npc.yBodyRot = yaw;
        npc.setYHeadRot(yaw);
        if (level.noCollision(npc) && level.addFreshEntity(npc)) WORKERS.put(id, new Worker(npc, i + 1, pier));
    }

    /** The extras go; the posted three stop where they are and go on from there when somebody comes back. */
    private static void sleep()
    {
        awake = false;
        for (Worker w : WORKERS.values())
        {
            if (w.npc.isRemoved()) continue;
            if (w.npc.isCrew()) w.npc.discard();
            else if (w.npc.free()) halt(w);
        }
        WORKERS.clear();
    }

    // ----- one person -----

    private static int[] home(Worker w)
    {
        return new int[]{w.npc.station().getX(), w.npc.station().getZ()};
    }

    /** The rail row of a pier's side gallery along a Unit. */
    static int rail(int pier, int unit)
    {
        return BAY[unit] + (SIDES[pier][1] == unit ? -RAIL : RAIL);
    }

    /** A place along the Unit that nobody else has: a console while one is free, else anywhere at the rail. */
    private static int[] place(Worker w, int unit, RandomSource random)
    {
        int[] at = free(rail(w.pier, unit), CONSOLES, random);
        if (at == null) at = free(rail(w.pier, unit), PLACES, random);
        return at != null ? at : w.goal != null ? w.goal : home(w);
    }

    private static int[] free(int x, int[] places, RandomSource random)
    {
        int first = random.nextInt(places.length);
        for (int i = 0; i < places.length; i++)
        {
            int z = places[(first + i) % places.length];
            if (WORKERS.values().stream().noneMatch(o -> o.goal != null && o.goal[0] == x && o.goal[1] == z)) return new int[]{x, z};
        }
        return null;
    }

    /** In quiet hours: from his post to a console of his pier, and back. */
    private static void round(Worker w, RandomSource random, long now)
    {
        int[] at = null;
        int side = SIDES[w.pier][random.nextInt(2)];
        if (w.unit < 0 && side >= 0 && WORKERS.values().stream().noneMatch(o -> o.pier == w.pier && o.unit >= 0)) at = free(rail(w.pier, side), CONSOLES, random);
        w.unit = at == null ? -1 : side;
        w.goal = at == null ? home(w) : at;
        w.nextMove = now + 500 + random.nextInt(700);
    }

    /** Whether he stands at a console. */
    private static boolean console(Worker w)
    {
        return w.unit >= 0 && java.util.Arrays.stream(CONSOLES).anyMatch(z -> z == w.goal[1]);
    }

    /** Where exactly he stands: at the rail when at work, else in the middle of his cell. */
    private static double[] spot(Worker w)
    {
        double lean = w.unit < 0 ? 0 : Math.signum(BAY[w.unit] - w.goal[0]) * LEAN;
        return new double[]{w.goal[0] + .5 + lean, w.goal[1] + .5};
    }

    private static void halt(Worker w)
    {
        if (w.walking)
        {
            w.npc.getNavigation().stop();
            w.npc.setDeltaMovement(Vec3.ZERO);
            w.npc.setNoAi(true);
            w.walking = false;
        }
        w.until = 0;
        w.npc.endWork();
    }

    private static void tick(ServerLevel level, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        if (npc.isRemoved() || !npc.free())
        {
            // An order has taken him: the entity has dropped this work itself.
            w.walking = false;
            return;
        }
        if (w.alone)
        {
            if (w.walking || npc.atWork()) halt(w);
            return;
        }
        if (w.goal == null) return;
        if (w.walking)
        {
            walk(level, w, now);
            return;
        }
        double[] spot = spot(w);
        double dx = spot[0] - npc.getX(), dz = spot[1] - npc.getZ();
        if (dx * dx + dz * dz > .1)
        {
            if (now >= w.nextTry) set(level, w, now);
            return;
        }
        if (w.called < 0 && now >= w.nextMove && now >= w.until)
        {
            round(w, npc.getRandom(), now);
            return;
        }
        if (w.called >= 0 && now >= w.nextMove && now >= w.until)
        {
            w.nextMove = now + 160 + npc.getRandom().nextInt(240);
            // Whoever has a console mostly stays with it.
            if (!console(w) || npc.getRandom().nextInt(3) == 0) w.goal = place(w, w.unit, npc.getRandom());
            return;
        }
        stand(level, w, now);
    }

    private static void set(ServerLevel level, Worker w, long now)
    {
        w.nextTry = now + 60;
        if (Math.abs(w.npc.getY() - FLOOR) > .6) return;
        int[] box = PIERS[w.pier];
        // (leaning at the rail he is in the rail's own cell: the way starts from the one behind him)
        int x = Mth.clamp(w.npc.blockPosition().getX(), box[0], box[2]), z = w.npc.blockPosition().getZ();
        var cells = way(new World(level), box, x, z, w.goal[0], w.goal[1]);
        if (cells.isEmpty()) return;
        var way = new ArrayList<double[]>();
        for (int i = cells.size() > 1 ? 1 : 0; i < cells.size(); i++) way.add(new double[]{cells.get(i)[0] + .5, cells.get(i)[1] + .5});
        way.add(spot(w));
        halt(w);
        w.way = way;
        w.step = 0;
        w.stepSince = now;
        w.walking = true;
        w.npc.setNoAi(false);
        w.npc.workWalk();
    }

    private static void walk(ServerLevel level, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        double[] to = w.way.get(w.step);
        double dx = to[0] - npc.getX(), dz = to[1] - npc.getZ(), distance = dx * dx + dz * dz;
        boolean last = w.step == w.way.size() - 1;
        if (distance < (last ? .02 : .16))
        {
            if (!last)
            {
                w.step++;
                w.stepSince = now;
                return;
            }
            halt(w);
            w.nextMove = now + (w.called >= 0 ? 160 : 400) + npc.getRandom().nextInt(240);
            return;
        }
        // The next cell is looked at as he comes to it, and a player in the way is waited for.
        boolean shut = !last && !StaffWalkR66.safe(new World(level), new int[]{Mth.floor(to[0]), FLOOR, Mth.floor(to[1])}, PIERS[w.pier]);
        boolean blocked = level.players().stream().anyMatch(p -> !p.isSpectator() && Math.abs(p.getY() - FLOOR) < 2
                && p.distanceToSqr(new Vec3(to[0], FLOOR, to[1])) < .8);
        if (shut || now - w.stepSince > STUCK)
        {
            halt(w);
            w.nextTry = now + 60;
            return;
        }
        if (!blocked) npc.getMoveControl().setWantedPosition(to[0], FLOOR, to[1], w.called >= 0 ? 1.15 : .8);
    }

    /** At his place: hands at the console if he has one, a look or an arm toward the Unit, a word to the others. */
    private static void stand(ServerLevel level, Worker w, long now)
    {
        NervStaffEntity npc = w.npc;
        if (w.unit < 0 && w.until == 0 && !npc.isCrew() && !npc.atWork() && Math.abs(Mth.wrapDegrees(npc.stationYaw() - npc.getYRot())) < 1)
        {
            npc.endWork();
            return;
        }
        if (now >= w.until)
        {
            RandomSource random = npc.getRandom();
            int roll = random.nextInt(100), length = 40 + random.nextInt(60);
            boolean busy = w.called >= 0, console = console(w);
            int bay = w.unit >= 0 ? w.unit : nearest(npc.getX());
            int gesture = console && roll < 75 ? StaffGestureR66.TYPE : roll < (console ? 88 : 60) ? StaffGestureR66.LOOK
                    : busy && roll < (console ? 94 : 82) ? StaffGestureR66.POINT : busy ? StaffGestureR66.REPORT : StaffGestureR66.NONE;
            w.point = new Vec3(BAY[bay] + .5, UNIT_Y + random.nextInt(24), UNIT_Z);
            if (gesture == StaffGestureR66.TYPE)
            {
                Vec3 keys = keys(w.goal, bay);
                if (StaffReachR66.reachable(StaffReachR66.local(keys.x - npc.getX(), keys.y - npc.getY(), keys.z - npc.getZ(), facing(w)))) w.point = keys;
                else gesture = StaffGestureR66.LOOK;
            }
            w.typing = gesture == StaffGestureR66.TYPE ? now + length : 0;
            w.until = now + length + (busy || console ? 5 : 100 + random.nextInt(200));
            npc.work(StaffGestureR66.pack(gesture, length, false, w.point.x, w.point.y, w.point.z), BlockPos.containing(w.point));
        }
        if (now < w.typing && npc.getRandom().nextInt(14) == 0)
            level.playSound(null, npc.blockPosition().above(), ModSounds.DECK_KEY.get(), SoundSource.BLOCKS, .18F, 1.05F + npc.getRandom().nextFloat() * .2F);
        float body = facing(w);
        npc.setYRot(Mth.approachDegrees(npc.getYRot(), body, 12));
        npc.yBodyRot = npc.getYRot();
        if (w.point == null) return;
        double dx = w.point.x - npc.getX(), dy = w.point.y - npc.getEyeY(), dz = w.point.z - npc.getZ();
        float look = (float) Math.toDegrees(Math.atan2(-dx, dz));
        look = npc.getYRot() + Mth.clamp(Mth.wrapDegrees(look - npc.getYRot()), -70, 70);
        npc.setYHeadRot(Mth.approachDegrees(npc.getYHeadRot(), look, 14));
        npc.setXRot(Mth.approach(npc.getXRot(), Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -40, 40), 6));
    }

    /** The middle of the keys of the console at a place {x, z} along a Unit. */
    static Vec3 keys(int[] place, int unit)
    {
        double out = Math.signum(BAY[unit] - place[0]);
        return new Vec3(place[0] + .5 + out * (1.5 - HangarConsoleBlockR66.KEYS_IN), FLOOR + HangarConsoleBlockR66.KEYS_UP, place[1] + .5);
    }

    /** At the rail toward the Unit, at his post as posted. */
    private static float facing(Worker w)
    {
        return w.unit < 0 ? w.npc.stationYaw() : BAY[w.unit] > w.npc.getX() ? -90 : 90;
    }

    private static int nearest(double x)
    {
        int best = 0;
        for (int i = 1; i < BAY.length; i++) if (Math.abs(BAY[i] - x) < Math.abs(BAY[best] - x)) best = i;
        return best;
    }

    /** The shortest way over a pier from one cell to another, {x, z} each, every cell safe by StaffWalkR66; empty if there is none. */
    static List<int[]> way(StaffWalkR66.Cells cells, int[] box, int x, int z, int toX, int toZ)
    {
        int width = box[2] - box[0] + 1, depth = box[3] - box[1] + 1;
        if (x < box[0] || x > box[2] || z < box[1] || z > box[3] || toX < box[0] || toX > box[2] || toZ < box[1] || toZ > box[3]) return List.of();
        int start = (z - box[1]) * width + x - box[0], end = (toZ - box[1]) * width + toX - box[0];
        int[] from = new int[width * depth];
        java.util.Arrays.fill(from, -2);
        from[start] = -1;
        var open = new ArrayDeque<Integer>(List.of(start));
        while (!open.isEmpty() && from[end] == -2)
        {
            int at = open.poll();
            for (int[] d : new int[][]{{0, 1}, {0, -1}, {1, 0}, {-1, 0}})
            {
                int nx = at % width + d[0], nz = at / width + d[1], next = nz * width + nx;
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth || from[next] != -2
                        || !StaffWalkR66.safe(cells, new int[]{nx + box[0], FLOOR, nz + box[1]}, box)) continue;
                from[next] = at;
                open.add(next);
            }
        }
        if (from[end] == -2) return List.of();
        var way = new ArrayList<int[]>();
        for (int at = end; at >= 0; at = from[at]) way.add(0, new int[]{at % width + box[0], at / width + box[1]});
        return way;
    }

    private record World(ServerLevel level) implements StaffWalkR66.Cells
    {
        @Override
        public boolean clear(int x, int y, int z)
        {
            BlockPos feet = new BlockPos(x, y, z);
            return level.hasChunkAt(feet) && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir();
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
}
