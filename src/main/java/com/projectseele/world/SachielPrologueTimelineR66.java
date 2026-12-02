package com.projectseele.world;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * R66 UN prologue to the Sachiel chapter (episode 1's structure, original lines), rebuilt after the owner's 2026-12-02
 * playtest: the Angel comes up the valley from the Odawara side, the valley's batteries and guns, a fighter strike and
 * three gunships throw everything at it and every hit stops on its A.T. Field, its light lance downs a battery, a
 * fighter and a gunship, the UN sets off an N² mine on the airfield, the smoke swallows the Angel whole, it is seen again
 * as a dark shape regenerating as the smoke thins, walks out of it, the picture breaks up, and it is next seen inside the
 * ring line, walking into the city along the east boulevard.
 *
 * Server and client read this pure timeline: the server walks the actor and sends the lines; the client points the
 * camera and draws the aircraft, the batteries, the missiles, the lance, the explosions and the blast (none of it is a
 * server entity, so nothing can clip, be shot or be saved, and a commander deep in the GeoFront sees all of it). Ticks
 * count from the prologue's start.
 *
 * The route has two legs. Leg A is the airfield valley east of the city, walked west (from the Odawara side) until the
 * cut; leg B is the east boulevard inside the ring line, walked west toward the towers. Between them lie a ravine and the
 * ring viaduct (deck 13 to 40 blocks over the ground), which a sixty-block giant cannot cross without walking through
 * them, so the picture cuts there on a burst of static after the blast. Both legs were checked block by block on a copy
 * of the formal world (2026-12-02, owner: it walked through bridges and buildings): nothing solid stands in the walking
 * body's envelope (legs and body 10 blocks either side from three blocks over the soles to the head, the arms 21 either
 * side from fifteen up). The plateau's old way to the real spawn went through a shaft's barrier floors, a kiosk canopy
 * and the towers' arms, so leg B ends on the boulevard, 130 blocks short of the real spawn: the prologue fades out on
 * it and the real Sachiel appears at its spawn as before. Another world (another spawn) gets one straight approach
 * instead, with no jump.
 */
public final class SachielPrologueTimelineR66
{
    public static final int DURATION = 1660;
    /**
     * The N² mine goes off; the actor stands in the fire until RESUME and walks again until the cut. Owner 2026-12-02:
     * the blast must last; the smoke hides the Angel completely for a while and thins slowly to show it regenerating.
     */
    public static final int N2_BLAST = 860, RESUME = 1370, CUT = 1450;
    /** It slows to a halt over this many ticks as the mine falls, and takes as long to get going again. */
    public static final int RAMP = 30;
    /** Static covers the cut from CUT - CUT_IN to CUT + CUT_OUT; the stage moves its window inside it. */
    public static final int CUT_IN = 8, CUT_OUT = 14;
    public static final int REGEN_FROM = 1160, REGEN_UNTIL = 1400;
    /** Nothing of the actor is drawn while the smoke is solid round it; it shows dark until SILHOUETTE_UNTIL. */
    public static final int HIDE_FROM = N2_BLAST + 12, HIDE_UNTIL = 1170, SILHOUETTE_UNTIL = 1400;
    /** From here the prologue has told the commander it is an Angel, so the chapter's alert skips its first two lines. */
    public static final int PATTERN_BLUE = 560;
    public static final int FADE = 14;

    /** Fighters: the run starts here, releases at RELEASE_U of the run, and the lance takes FIGHTER_DOWNED at HIT_U. */
    public static final int FIGHTERS = 4, FIGHTER_FROM = 440, FIGHTER_RUN = 150, FIGHTER_DOWNED = 3;
    public static final double RELEASE_U = .42, FIGHTER_HIT_U = .62;
    /** Gunships: arrive, hold station abeam the Angel, fire, one is downed, the others leave before the mine. */
    public static final int GUNSHIPS = 3, GUN_ARRIVE = 600, GUN_ON_STATION = 670, GUN_DEPART = 770, GUN_GONE = 828, GUNSHIP_DOWNED = 0;
    public static final int GUNSHIP_HIT = 725;
    /** The battery in the foreground of the battery shot is destroyed by the lance. */
    public static final int SITE_HIT = 400;
    /** The N² mine falls for this long before it goes off. */
    public static final int N2_FALL = 30;
    public static final double GRAVITY = .075;

    /** Where a missile meets the field: on a sphere round the Angel's chest. */
    public static final double FIELD_HEIGHT = 32, FIELD_RADIUS = 28;
    /** The Angel's face, where the lance comes from. */
    public static final double FACE_HEIGHT = 50;

    // ------------------------------------------------------------------ lines

    public record Line(int tick, String speaker, String channel, String key) {}

    private static final String CMD = "radio.projectseele.channel.command", UN = "radio.projectseele.channel.un";
    private static final String AOBA = "hud.projectseele.chat.name.aoba", HYUGA = "hud.projectseele.chat.name.hyuga",
            FUYUTSUKI = "hud.projectseele.chat.name.fuyutsuki", MAYA = "hud.projectseele.chat.name.maya",
            GENDO = "hud.projectseele.chat.name.gendo", UN_COMMANDER = "hud.projectseele.chat.name.un_commander",
            UN_AIR = "hud.projectseele.chat.name.un_air_control", UN_STAFF = "hud.projectseele.chat.name.un_staff";

    public static final List<Line> LINES = List.of(
            new Line(0, AOBA, CMD, "radio.projectseele.prologue.0"),
            new Line(95, HYUGA, CMD, "radio.projectseele.prologue.1"),
            new Line(185, UN_COMMANDER, UN, "radio.projectseele.prologue.2"),
            new Line(290, UN_STAFF, UN, "radio.projectseele.prologue.3"),
            new Line(380, FUYUTSUKI, CMD, "radio.projectseele.prologue.4"),
            new Line(455, UN_AIR, UN, "radio.projectseele.prologue.5"),
            new Line(PATTERN_BLUE, AOBA, CMD, "radio.projectseele.prologue.6"),
            new Line(640, UN_AIR, UN, "radio.projectseele.prologue.7"),
            new Line(735, HYUGA, CMD, "radio.projectseele.prologue.8"),
            new Line(800, UN_COMMANDER, UN, "radio.projectseele.prologue.9"),
            new Line(885, HYUGA, CMD, "radio.projectseele.prologue.10"),
            new Line(1000, UN_STAFF, UN, "radio.projectseele.prologue.11"),
            new Line(1180, AOBA, CMD, "radio.projectseele.prologue.12"),
            new Line(1255, MAYA, CMD, "radio.projectseele.prologue.13"),
            new Line(1320, UN_COMMANDER, UN, "radio.projectseele.prologue.15"),
            new Line(1385, GENDO, CMD, "radio.projectseele.prologue.16"),
            new Line(1468, AOBA, CMD, "radio.projectseele.prologue.14"),
            new Line(1560, FUYUTSUKI, CMD, "radio.projectseele.prologue.17"));

    private SachielPrologueTimelineR66() {}

    /**
     * Whether the prologue plays at this chapter start: every Sachiel start on the surface route. It used to play once
     * per world; the owner (2026-12-02) never saw it on a later test, so it plays each time and Enter skips it.
     */
    public static boolean shouldPlay(String chapter, boolean surfaceRoute)
    {
        return "sachiel".equals(chapter) && surfaceRoute;
    }

    /**
     * Whether automatic (NPC) sorties wait: in the Sachiel chapter, while the prologue runs and until the alert has
     * said its battle-stations line (index 2; alertLine counts lines already said). The owner, 2026-12-01: units launch
     * after the UN fight, never during it.
     */
    public static boolean holdsAutomaticSortie(String chapter, String phase, int alertLine, boolean prologueRunning)
    {
        return "sachiel".equals(chapter) && (prologueRunning || "alert".equals(phase) && alertLine < 3);
    }

    /** The alert line the chapter resumes at once the prologue ends or is skipped at {@code elapsed}. */
    public static int alertLineAfter(int elapsed)
    {
        return elapsed >= PATTERN_BLUE ? 2 : 0;
    }

    /** The line on screen at {@code tick}, or null before the first. */
    public static Line lineAt(int tick)
    {
        Line current = null;
        for (var line : LINES) if (line.tick() <= tick) current = line;
        return current;
    }

    // ------------------------------------------------------------------ route

    private static final Vec3 UP = new Vec3(0, 1, 0);
    /** The formal world's Sachiel spawn: the measured valley route is used where the chapter spawns here. */
    public static final Vec3 VALLEY_SPAWN = new Vec3(10.5, 81, 15.5);
    /**
     * Leg A: the airfield valley, walked west from the Odawara side. Leg B: the east boulevard inside the ring, walked
     * west from where the hills behind it end (x 212) to where the arms would reach the first tower (x 140).
     */
    public static final List<Vec3> VALLEY_A = List.of(new Vec3(682, 73, -118), new Vec3(520, 73, -110), new Vec3(366, 73, -101));
    public static final List<Vec3> VALLEY_B = List.of(new Vec3(212, 81, 4), new Vec3(140, 81, 4));
    /** The straight approach elsewhere: leg A ends where leg B starts, so nothing jumps; both walked at leg A's pace. */
    public static final double STRAIGHT_A = 320, STRAIGHT_B = 72;

    /** The ground under a point (the client's height map); the timeline itself only knows the route's own heights. */
    public interface Ground
    {
        double y(double x, double z, double fallback);

        Ground ROUTE = (x, z, fallback) -> fallback;
    }

    /** Two polylines with their arc lengths; y on every point is the ground there. */
    public static final class Route
    {
        private final List<List<Vec3>> legs;
        private final double[][] lengths;
        private List<Shot> shots;

        public Route(List<Vec3> a, List<Vec3> b)
        {
            if (a.size() < 2 || b.size() < 2) throw new IllegalArgumentException("A prologue leg needs two points");
            this.legs = List.of(List.copyOf(a), List.copyOf(b));
            this.lengths = new double[2][];
            for (int leg = 0; leg < 2; leg++)
            {
                var points = legs.get(leg);
                double[] cumulative = new double[points.size()];
                for (int i = 1; i < points.size(); i++)
                    cumulative[i] = cumulative[i - 1] + Math.sqrt(points.get(i).subtract(points.get(i - 1)).horizontalDistanceSqr());
                lengths[leg] = cumulative;
            }
        }

        /** The measured valley route when the spawn is the formal world's, else a straight approach along {@code dir}. */
        public static Route forSpawn(Vec3 spawn, Vec3 dir)
        {
            if (spawn.distanceTo(VALLEY_SPAWN) < 3) return new Route(VALLEY_A, VALLEY_B);
            Vec3 d = dir.multiply(1, 0, 1).lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : dir.multiply(1, 0, 1).normalize();
            Vec3 bStart = spawn.subtract(d.scale(STRAIGHT_B)), aStart = bStart.subtract(d.scale(STRAIGHT_A));
            return new Route(List.of(aStart, bStart), List.of(bStart, spawn));
        }

        public List<Vec3> leg(int leg) { return legs.get(leg); }

        public double length(int leg) { double[] c = lengths[leg]; return c[c.length - 1]; }

        public Vec3 end() { var b = legs.get(1); return b.get(b.size() - 1); }

        /** Whether leg B starts somewhere else than leg A ends (the actor jumps at the cut). */
        public boolean jumps() { return leg(0).get(leg(0).size() - 1).distanceTo(leg(1).get(0)) > 1; }

        /** The point {@code s} blocks along a leg, clamped to its ends; y interpolated from the route's heights. */
        public Vec3 along(int leg, double s)
        {
            var points = legs.get(leg);
            double[] c = lengths[leg];
            if (s <= 0) return points.get(0);
            for (int i = 1; i < points.size(); i++)
                if (s <= c[i])
                {
                    double k = (s - c[i - 1]) / Math.max(1e-9, c[i] - c[i - 1]);
                    return points.get(i - 1).lerp(points.get(i), k);
                }
            return points.get(points.size() - 1);
        }

        /** The walking direction {@code s} blocks along a leg, smoothed over 24 blocks so corners turn gently. */
        public Vec3 heading(int leg, double s)
        {
            double length = length(leg);
            double a = Math.max(0, Math.min(length - 1, s - 12)), b = Math.max(1, Math.min(length, s + 12));
            Vec3 d = along(leg, b).subtract(along(leg, a)).multiply(1, 0, 1);
            if (d.lengthSqr() < 1e-8)
            {
                var points = legs.get(leg);
                d = points.get(points.size() - 1).subtract(points.get(0)).multiply(1, 0, 1);
            }
            return d.normalize();
        }

        /** Flattened for the packet: leg A's point count, then x, y, z of every point of both legs. */
        public double[] encode()
        {
            var a = legs.get(0);
            var b = legs.get(1);
            double[] out = new double[1 + 3 * (a.size() + b.size())];
            out[0] = a.size();
            int i = 1;
            for (var p : a) { out[i++] = p.x; out[i++] = p.y; out[i++] = p.z; }
            for (var p : b) { out[i++] = p.x; out[i++] = p.y; out[i++] = p.z; }
            return out;
        }

        public static Route decode(double[] in)
        {
            int na = (int) in[0], nb = (in.length - 1) / 3 - na;
            List<Vec3> a = new ArrayList<>(), b = new ArrayList<>();
            for (int i = 0; i < na + nb; i++)
            {
                var p = new Vec3(in[1 + 3 * i], in[2 + 3 * i], in[3 + 3 * i]);
                (i < na ? a : b).add(p);
            }
            return new Route(a, b);
        }
    }

    public static Vec3 lateral(Vec3 dir)
    {
        return new Vec3(-dir.z, 0, dir.x);
    }

    private static double smooth(double x)
    {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static double clamp(double x, double lo, double hi)
    {
        return Math.max(lo, Math.min(hi, x));
    }

    /** The leg the actor is on at {@code tick}: A until the cut, B from it. */
    public static int leg(double tick)
    {
        return tick < CUT ? 0 : 1;
    }

    /** Leg A's walking time in full-pace ticks: the two ramps each count half. */
    private static final double LEG_A_TICKS = N2_BLAST - RAMP + CUT - RESUME;

    /**
     * Full-pace ticks walked on leg A by {@code tick}: it slows to a halt over RAMP ticks as the mine comes down and
     * takes RAMP ticks to get going again (half a cosine each way, so the walk eases into the guard and out of it).
     */
    private static double legATicks(double tick)
    {
        double t = Math.max(0, tick);
        double stop = N2_BLAST - RAMP;
        if (t <= stop) return t;
        if (t < N2_BLAST) { double u = (t - stop) / RAMP; return stop + RAMP * (u + Math.sin(Math.PI * u) / Math.PI) / 2; }
        if (t <= RESUME) return stop + RAMP / 2.0;
        if (t < RESUME + RAMP) { double u = (t - RESUME) / RAMP; return stop + RAMP / 2.0 + RAMP * (u - Math.sin(Math.PI * u) / Math.PI) / 2; }
        return stop + Math.min(t, CUT) - RESUME;
    }

    /** Leg A is walked while not standing in the blast, leg B from the cut to the end: both at about 0.35 b/t. */
    public static double walked(Route route, double tick)
    {
        if (tick < CUT) return route.length(0) * legATicks(tick) / LEG_A_TICKS;
        return route.length(1) * clamp((tick - CUT) / (double) (DURATION - CUT), 0, 1);
    }

    /** Blocks per tick at full pace on a leg. */
    public static double speed(Route route, int leg)
    {
        return leg == 0 ? route.length(0) / LEG_A_TICKS : route.length(1) / (DURATION - CUT);
    }

    /** Blocks per tick at {@code tick}: the full pace, or less while it slows for the mine and gets going again. */
    public static double pace(Route route, double tick)
    {
        if (tick >= CUT) return tick < DURATION ? speed(route, 1) : 0;
        double share;
        if (tick < N2_BLAST - RAMP) share = 1;
        else if (tick < N2_BLAST) share = (1 + Math.cos(Math.PI * (tick - (N2_BLAST - RAMP)) / RAMP)) / 2;
        else if (tick < RESUME) share = 0;
        else if (tick < RESUME + RAMP) share = (1 - Math.cos(Math.PI * (tick - RESUME) / RAMP)) / 2;
        else share = 1;
        return speed(route, 0) * share;
    }

    /** Distance walked since the prologue began, both legs together (the walk cycle's clock; the cut adds a gap). */
    public static double strideDistance(Route route, double tick)
    {
        return walked(route, tick) + (leg(tick) == 1 ? route.length(0) + 100 : 0);
    }

    /** The actor's feet at {@code tick} at the route's height (the server and client put them on the real ground). */
    public static Vec3 actor(Route route, double tick)
    {
        return route.along(leg(tick), walked(route, tick));
    }

    public static Vec3 forward(Route route, double tick)
    {
        return route.heading(leg(tick), walked(route, tick));
    }

    /** A point in the Angel's frame at {@code tick}: {@code ahead} toward the city, {@code up}, {@code side} to its right-hand lateral. */
    private static Vec3 frame(Vec3 origin, Vec3 forward, double ahead, double up, double side)
    {
        return origin.add(forward.scale(ahead)).add(UP.scale(up)).add(lateral(forward).scale(side));
    }

    public static Vec3 fieldImpact(Vec3 actor, Vec3 from)
    {
        Vec3 chest = actor.add(0, FIELD_HEIGHT, 0);
        Vec3 toward = from.subtract(chest);
        return chest.add(toward.lengthSqr() < 1e-6 ? new Vec3(0, 0, FIELD_RADIUS) : toward.normalize().scale(FIELD_RADIUS));
    }

    public static Vec3 face(Vec3 actor, Vec3 forward)
    {
        return actor.add(0, FACE_HEIGHT, 0).add(forward.scale(4));
    }

    // ------------------------------------------------------------------ defence sites

    public enum SiteKind { LAUNCHER, GUN }

    /** A battery or gun beside a leg: {@code s} blocks along it, {@code side} blocks to its lateral (positive: right-hand). */
    public record Site(int leg, double s, double side, SiteKind kind, int[] salvos, int gunFrom, int gunUntil) {}

    /**
     * Leg A's lateral points north (right of a westward walk): the sites that way stand on the flat strip along the
     * airfield's north edge, under the hills (which rise 1 in 1.6 from 75 blocks out); the others on the open south
     * apron 90 blocks the other way. Leg B's sites stand on the open lots south of the boulevard (its lateral points
     * north), clear of the fences, the low roofs and the towers (checked on the formal world's copy).
     */
    public static final List<Site> SITES = List.of(
            new Site(0, 60, 68, SiteKind.LAUNCHER, new int[] {175, 330}, 0, 0),
            new Site(0, 150, 70, SiteKind.LAUNCHER, new int[] {215, 345}, 0, 0),
            new Site(0, 230, 66, SiteKind.LAUNCHER, new int[] {300, 470}, 0, 0),
            new Site(0, 110, -96, SiteKind.LAUNCHER, new int[] {250, 420}, 0, 0),
            new Site(0, 200, -92, SiteKind.LAUNCHER, new int[] {280, 505}, 0, 0),
            new Site(0, 30, 64, SiteKind.GUN, new int[0], 200, 600),
            new Site(0, 175, -100, SiteKind.GUN, new int[0], 228, 620),
            new Site(0, 270, -98, SiteKind.GUN, new int[0], 256, 640),
            new Site(1, 26, -24, SiteKind.LAUNCHER, new int[] {1472, 1545}, 0, 0),
            new Site(1, 44, -26, SiteKind.LAUNCHER, new int[] {1500, 1575}, 0, 0),
            new Site(1, 60, -32, SiteKind.GUN, new int[0], 1462, 1600));
    /** The battery the lance destroys at SITE_HIT (the foreground of the battery shot). */
    public static final int SITE_DOWNED = 1;
    public static final int SALVO = 6, SALVO_SPACING = 5, BURST = 9, BURST_SPACING = 2, BURST_EVERY = 28;

    public static Vec3 sitePosition(Route route, int index, Ground ground)
    {
        var site = SITES.get(index);
        double s = Math.min(site.s(), route.length(site.leg()));
        Vec3 base = route.along(site.leg(), s).add(lateral(route.heading(site.leg(), s)).scale(site.side()));
        return new Vec3(base.x, ground.y(base.x, base.z, base.y), base.z);
    }

    /** Whether a site still stands at {@code tick}: the downed battery falls to the lance, leg A's all burn in the blast. */
    public static boolean siteStanding(int index, double tick)
    {
        if (index == SITE_DOWNED && tick >= SITE_HIT) return false;
        return SITES.get(index).leg() != 0 || tick < N2_BLAST;
    }

    /** Whether a site is drawn at all: leg A's until the cut (as wrecks after the blast), leg B's from it. */
    public static boolean siteShown(int index, double tick)
    {
        return SITES.get(index).leg() == leg(tick);
    }

    // ------------------------------------------------------------------ fighters

    /** The run's frame: the actor where and as it stands at the release. */
    private static Vec3 fighterAnchor(Route route) { return actor(route, FIGHTER_FROM + RELEASE_U * FIGHTER_RUN); }

    private static Vec3 fighterForward(Route route) { return forward(route, FIGHTER_FROM + RELEASE_U * FIGHTER_RUN); }

    /** Formation slot behind the lead (ahead, up, side) and where each one breaks to after the release. */
    private static final double[][] SLOT = {{0, 0, 0}, {30, 5, -28}, {30, 9, 28}, {60, 14, 56}};
    private static final double[] BREAK = {-46, -84, 46, 88};

    /** A fighter's waypoint {@code k} in the anchor frame (ahead toward the city, up, side). */
    private static double[] fighterWaypoint(int i, int k)
    {
        double[][] lead = {{760, 135, 8}, {470, 110, 4}, {240, 82, 0}, {60, 104, 0}, {-160, 140, 0}, {-420, 180, 0}};
        double[] p = lead[k].clone();
        double split = k <= 2 ? 0 : k == 3 ? 1 : k == 4 ? 2.2 : 3.6;
        p[0] += SLOT[i][0] * (k <= 2 ? 1 : .5);
        p[1] += SLOT[i][1];
        p[2] += SLOT[i][2] * (k <= 2 ? 1 : 0) + BREAK[i] * split;
        return p;
    }

    private static double catmull(double p0, double p1, double p2, double p3, double t)
    {
        return .5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t);
    }

    /** Fighter {@code i} at run fraction {@code u} (0..1), whether or not it still flies. */
    private static Vec3 fighterPath(Route route, int i, double u)
    {
        int n = 6;
        double x = clamp(u, 0, 1) * (n - 1);
        int k = Math.min(n - 2, (int) Math.floor(x));
        double t = x - k;
        double[] p0 = fighterWaypoint(i, Math.max(0, k - 1)), p1 = fighterWaypoint(i, k), p2 = fighterWaypoint(i, k + 1), p3 = fighterWaypoint(i, Math.min(n - 1, k + 2));
        double ahead = catmull(p0[0], p1[0], p2[0], p3[0], t), up = catmull(p0[1], p1[1], p2[1], p3[1], t), side = catmull(p0[2], p1[2], p2[2], p3[2], t);
        return frame(fighterAnchor(route), fighterForward(route), ahead, up, side);
    }

    public static double fighterU(double tick)
    {
        return (tick - FIGHTER_FROM) / FIGHTER_RUN;
    }

    public static int fighterHitTick() { return (int) Math.round(FIGHTER_FROM + FIGHTER_HIT_U * FIGHTER_RUN); }

    public static int fighterReleaseTick(int i) { return (int) Math.round(FIGHTER_FROM + RELEASE_U * FIGHTER_RUN) + 2 * i; }

    /** Fighter {@code i} flying at {@code tick}, or null (before and after its run, or once the lance has it). */
    public static Vec3 fighter(Route route, int i, double tick)
    {
        double u = fighterU(tick);
        if (u < 0 || u > 1) return null;
        if (i == FIGHTER_DOWNED && tick >= fighterHitTick()) return null;
        return fighterPath(route, i, u);
    }

    public static Vec3 fighterVelocity(Route route, int i, double tick)
    {
        double u = fighterU(tick);
        return fighterPath(route, i, u + .5 / FIGHTER_RUN).subtract(fighterPath(route, i, u - .5 / FIGHTER_RUN));
    }

    // ------------------------------------------------------------------ gunships

    private static final double[][] STATION = {{95, 44, -62}, {125, 56, -10}, {152, 68, 44}};

    /** Gunship {@code i}'s hover point in the Angel's frame now; they keep pace with it. */
    public static Vec3 gunshipStation(Route route, int i, double tick)
    {
        double[] st = STATION[i];
        double bob = 2.5 * Math.sin((tick + 37 * i) * .06), sway = 4 * Math.sin((tick + 53 * i) * .031);
        return frame(actor(route, tick), forward(route, tick), st[0], st[1] + bob, st[2] + sway);
    }

    /** Gunship {@code i} flying at {@code tick}, or null (before arrival, after leaving, or once the lance has it). */
    public static Vec3 gunship(Route route, int i, double tick)
    {
        if (tick < GUN_ARRIVE || tick >= GUN_GONE) return null;
        if (i == GUNSHIP_DOWNED && tick >= GUNSHIP_HIT) return null;
        double[] st = STATION[i];
        if (tick < GUN_ON_STATION)
        {
            Vec3 from = frame(actor(route, GUN_ARRIVE), forward(route, GUN_ARRIVE), 560 + 40 * i, 120 + 10 * i, st[2] * 1.4);
            return from.lerp(gunshipStation(route, i, tick), smooth((tick - GUN_ARRIVE) / (double) (GUN_ON_STATION - GUN_ARRIVE)));
        }
        if (tick >= GUN_DEPART)
        {
            Vec3 away = frame(actor(route, GUN_DEPART), forward(route, GUN_DEPART), 620 + 30 * i, 150 + 15 * i, st[2] * 2);
            double k = (tick - GUN_DEPART) / (double) (GUN_GONE - GUN_DEPART);
            return gunshipStation(route, i, GUN_DEPART).lerp(away, k * k * (3 - 2 * k) * .4 + k * k * .6);
        }
        return gunshipStation(route, i, tick);
    }

    // ------------------------------------------------------------------ wrecks

    /** A downed craft's fall: from where the lance hit it, carried on by its speed, spun (gunship), until the ground. */
    public record Wreck(Vec3 hit, Vec3 velocity, int hitTick, boolean spin, double drag) {}

    public static Wreck fighterWreck(Route route)
    {
        int t = fighterHitTick();
        return new Wreck(fighterPath(route, FIGHTER_DOWNED, fighterU(t)), fighterVelocity(route, FIGHTER_DOWNED, t), t, false, .93);
    }

    public static Wreck gunshipWreck(Route route)
    {
        Vec3 at = gunship(route, GUNSHIP_DOWNED, GUNSHIP_HIT - 1e-3);
        return new Wreck(at, gunshipStation(route, GUNSHIP_DOWNED, GUNSHIP_HIT).subtract(gunshipStation(route, GUNSHIP_DOWNED, GUNSHIP_HIT - 1)), GUNSHIP_HIT, true, .965);
    }

    /** Where a wreck is {@code dt} ticks after the hit, ignoring the ground; horizontal speed bleeds off, gravity pulls. */
    public static Vec3 wreckAt(Wreck w, double dt)
    {
        double drag = w.drag(), carried = (1 - Math.pow(drag, dt)) / (1 - drag);
        Vec3 flat = new Vec3(w.velocity().x, 0, w.velocity().z).scale(carried);
        double y = w.velocity().y * carried - .5 * GRAVITY * dt * dt;
        Vec3 p = w.hit().add(flat).add(0, y, 0);
        if (w.spin())
        {
            double a = dt * .22, r = Math.min(9, dt * .4);
            p = p.add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        return p;
    }

    /** Ticks from the hit until the wreck reaches the ground under it. */
    public static int wreckFall(Wreck w, Ground ground)
    {
        for (int dt = 1; dt < 400; dt++)
        {
            Vec3 p = wreckAt(w, dt);
            if (p.y <= ground.y(p.x, p.z, w.hit().y - 60) + 1) return dt;
        }
        return 400;
    }

    /** Where a wreck comes down, on the ground. */
    public static Vec3 wreckLanding(Wreck w, Ground ground)
    {
        Vec3 p = wreckAt(w, wreckFall(w, ground));
        return new Vec3(p.x, ground.y(p.x, p.z, p.y), p.z);
    }

    // ------------------------------------------------------------------ shots

    public enum Source { SITE, FIGHTER, GUNSHIP }

    /** A missile, rocket or tracer burst member: who fires it (and which), when it leaves and when it meets the field. */
    public record Shot(Source source, int index, int launch, int flight, boolean tracer, int slot) {}

    /** Every shot of the prologue, in launch order. */
    public static List<Shot> shots(Route route)
    {
        if (route.shots != null) return route.shots;
        List<Shot> out = new ArrayList<>();
        for (int i = 0; i < SITES.size(); i++)
        {
            var site = SITES.get(i);
            Vec3 at = sitePosition(route, i, Ground.ROUTE);
            for (int salvo : site.salvos())
                for (int k = 0; k < SALVO; k++)
                {
                    int launch = salvo + k * SALVO_SPACING;
                    if (!siteStanding(i, launch)) continue;
                    double distance = at.distanceTo(actor(route, launch).add(0, FIELD_HEIGHT, 0));
                    out.add(new Shot(Source.SITE, i, launch, (int) clamp(distance / 6.5, 14, 44), false, k));
                }
            if (site.kind() == SiteKind.GUN)
                for (int burst = site.gunFrom(); burst < site.gunUntil(); burst += BURST_EVERY)
                    for (int k = 0; k < BURST; k++)
                    {
                        int launch = burst + k * BURST_SPACING;
                        if (!siteStanding(i, launch)) continue;
                        double distance = at.distanceTo(actor(route, launch).add(0, FIELD_HEIGHT, 0));
                        out.add(new Shot(Source.SITE, i, launch, (int) clamp(distance / 14, 4, 16), true, k));
                    }
        }
        for (int i = 0; i < FIGHTERS; i++)
            for (int k = 0; k < 2; k++)
            {
                int launch = fighterReleaseTick(i) + 3 * k;
                if (fighter(route, i, launch) == null) continue;
                double distance = fighter(route, i, launch).distanceTo(actor(route, launch).add(0, FIELD_HEIGHT, 0));
                out.add(new Shot(Source.FIGHTER, i, launch, (int) clamp(distance / 8, 12, 40), false, k));
            }
        for (int i = 0; i < GUNSHIPS; i++)
            for (int volley = GUN_ON_STATION + 10 + 5 * i; volley < GUN_DEPART - 5; volley += 16)
                for (int k = 0; k < 2; k++)
                {
                    int launch = volley + 2 * k;
                    if (gunship(route, i, launch) == null) continue;
                    double distance = gunship(route, i, launch).distanceTo(actor(route, launch).add(0, FIELD_HEIGHT, 0));
                    out.add(new Shot(Source.GUNSHIP, i, launch, (int) clamp(distance / 7.5, 10, 36), false, k));
                }
        out.sort((a, b) -> Integer.compare(a.launch(), b.launch()));
        route.shots = Collections.unmodifiableList(out);
        return route.shots;
    }

    /** Where a shot leaves from: a cell of the battery's pod, a gun's muzzle, a wing pylon, a rocket pod. */
    public static Vec3 shotOrigin(Route route, Shot shot, Ground ground)
    {
        return switch (shot.source())
        {
            case SITE ->
            {
                Vec3 base = sitePosition(route, shot.index(), ground);
                var site = SITES.get(shot.index());
                Vec3 toward = actor(route, shot.launch()).subtract(base).multiply(1, 0, 1).normalize();
                Vec3 side = lateral(toward);
                double offset = site.kind() == SiteKind.GUN ? (shot.slot() % 2 == 0 ? -1.95 : 1.95) : ((shot.slot() % 3) - 1) * 1.2;
                yield base.add(0, site.kind() == SiteKind.GUN ? 3.6 : 4.4 + (shot.slot() / 3) * 1.1, 0).add(toward.scale(4)).add(side.scale(offset));
            }
            case FIGHTER -> fighter(route, shot.index(), shot.launch()).add(0, -.6, 0);
            case GUNSHIP -> gunship(route, shot.index(), shot.launch()).add(0, -.4, 0);
        };
    }

    /** Where a shot ends: on the field, facing where it came from, at the Angel's position when it arrives. */
    public static Vec3 shotTarget(Route route, Shot shot, Ground ground)
    {
        Vec3 from = shotOrigin(route, shot, ground);
        Vec3 actor = actor(route, shot.launch() + shot.flight());
        Vec3 impact = fieldImpact(actor, from);
        // Spread the salvo over the field a little, so six hits are six flashes, not one.
        Vec3 side = lateral(impact.subtract(actor.add(0, FIELD_HEIGHT, 0)).normalize());
        double spread = shot.tracer() ? 6 : 9;
        double a = (shot.slot() * 2.39996 + shot.index() * 1.3 + shot.launch() * .7) % (2 * Math.PI);
        Vec3 jitter = side.scale(Math.cos(a) * spread).add(0, Math.sin(a) * spread * .7, 0);
        return fieldImpact(actor, from.add(jitter.scale(from.distanceTo(impact) / FIELD_RADIUS)));
    }

    /** A missile's position {@code k} (0..1) of the way: a shallow arc, rockets and tracers almost straight. */
    public static Vec3 shotPoint(Vec3 from, Vec3 to, double k, Shot shot)
    {
        Vec3 mid = from.lerp(to, .5);
        double lift = shot.tracer() ? 0 : shot.source() == Source.SITE ? from.distanceTo(to) * .22 : from.distanceTo(to) * .05;
        Vec3 control = mid.add(0, lift, 0);
        double u = 1 - k;
        return from.scale(u * u).add(control.scale(2 * u * k)).add(to.scale(k * k));
    }

    // ------------------------------------------------------------------ the lance

    public enum Target { SITE, FIGHTER, GUNSHIP }

    public record Lance(int tick, Target target, int index) {}

    /** The Angel's three light lances: the foreground battery, a fighter, a gunship. */
    public static final List<Lance> LANCES = List.of(new Lance(SITE_HIT, Target.SITE, SITE_DOWNED),
            new Lance(fighterHitTick(), Target.FIGHTER, FIGHTER_DOWNED), new Lance(GUNSHIP_HIT, Target.GUNSHIP, GUNSHIP_DOWNED));
    /** The lance flies this long and burns this long once it lands. */
    public static final int LANCE_TRAVEL = 2, LANCE_BURN = 10;

    public static Vec3 lanceTarget(Route route, Lance lance, Ground ground)
    {
        return switch (lance.target())
        {
            case SITE -> sitePosition(route, lance.index(), ground).add(0, 3, 0);
            case FIGHTER -> fighterWreck(route).hit();
            case GUNSHIP -> gunshipWreck(route).hit();
        };
    }

    // ------------------------------------------------------------------ the N² mine

    /** The mine as it falls (null outside its fall): from high over the Angel, a little ahead, onto its feet. */
    public static Vec3 n2Mine(Route route, double tick)
    {
        if (tick < N2_BLAST - N2_FALL || tick >= N2_BLAST) return null;
        Vec3 ground = actor(route, N2_BLAST);
        Vec3 f = forward(route, N2_BLAST);
        double k = (tick - (N2_BLAST - N2_FALL)) / N2_FALL;
        Vec3 top = frame(ground, f, 160, 420, -40);
        return top.lerp(ground.add(0, 6, 0), k * (.4 + .6 * k));
    }

    // ------------------------------------------------------------------ camera

    public record CameraShot(Vec3 position, Vec3 target, float fov) {}

    /** Where each shot starts (ticks); the camera holds its framing rule from one to the next. */
    public static final int[] CUTS = {0, 150, 300, 440, 575, 668, 790, N2_BLAST, 1010, HIDE_UNTIL - 10, 1300, CUT, 1560};

    /** The shot number at {@code tick}. */
    public static int shotIndex(double tick)
    {
        int index = 0;
        for (int i = 0; i < CUTS.length; i++) if (tick >= CUTS[i]) index = i;
        return index;
    }

    /**
     * The directed camera at {@code tick}, before the client lifts it out of the ground. {@code actor} is the actor's
     * feet now (on the real ground), {@code blast} where the mine went off.
     */
    public static CameraShot camera(Route route, double tick, Vec3 actor, Vec3 blast, Ground ground)
    {
        Vec3 f = forward(route, tick);
        Vec3 chest = actor.add(0, 34, 0);
        switch (shotIndex(tick))
        {
            case 0 ->
            {
                // Down the valley: the Angel walks toward us out of the Odawara side, the airfield and both ridges behind it.
                double k = smooth(tick / 150);
                return new CameraShot(frame(actor, f, 215 - 45 * k, 72 - 16 * k, -58 + 10 * k), actor.add(0, 26, 0).subtract(f.scale(20)), 62);
            }
            case 1 ->
            {
                // At its feet, looking up as it strides past; the first salvos burst on the field above.
                double k = smooth((tick - 150) / 150);
                return new CameraShot(frame(actor, f, 62 - 22 * k, 2.5, -38 - 8 * k), actor.add(0, 50, 0), 64);
            }
            case 2 ->
            {
                // Behind the foreground battery: its salvo arcs away from us onto the field, then the lance answers.
                Vec3 site = sitePosition(route, SITE_DOWNED, ground);
                Vec3 away = site.subtract(actor).multiply(1, 0, 1).normalize();
                return new CameraShot(site.add(away.scale(30)).add(lateral(away).scale(-10)).add(0, 12, 0), chest, 58);
            }
            case 3 ->
            {
                // Over the city-side end of the valley, behind the strike: the fighters come past us onto the Angel.
                return new CameraShot(frame(actor, f, 175, 58, -26), actor.add(0, 40, 0), 66);
            }
            case 4 ->
            {
                // The wreck comes down beside it; the Angel walks on.
                Vec3 crash = wreckLanding(fighterWreck(route), ground);
                Vec3 look = chest.lerp(new Vec3(crash.x, actor.y + 10, crash.z), .4);
                return new CameraShot(frame(actor, f, 110, 14, -70), look, 64);
            }
            case 5 ->
            {
                // Behind the middle gunship: its rockets go away from us, the lead one takes the lance.
                Vec3 g = gunship(route, 1, Math.min(tick, GUN_DEPART - 1));
                if (g == null) g = gunshipStation(route, 1, tick);
                Vec3 away = g.subtract(chest).normalize();
                return new CameraShot(g.add(away.scale(34)).add(0, 7, 0), chest.add(0, 4, 0), 60);
            }
            case 6 ->
            {
                // The gunships run for the city; the mine falls out of the sky onto the Angel.
                return new CameraShot(frame(actor, f, 245, 92, -72), actor.add(0, 70, 0), 66);
            }
            case 7 ->
            {
                // The blast from the plateau's edge: held still, wide; the view tilts up after the climbing cloud.
                Vec3 bf = forward(route, N2_BLAST);
                double k = smooth((tick - N2_BLAST) / (CUTS[8] - N2_BLAST));
                return new CameraShot(frame(blast, bf, 250, 42, -80), blast.add(0, 80 + 95 * k, 0), 76);
            }
            case 8 ->
            {
                // From the open airfield it crossed, south-east of the blast: nothing but smoke where the Angel stood,
                // the cloud towering over it. Shots 8-10 stay on the south apron: the hills west and north of the blast
                // are wooded to 30 blocks up and hid the Angel from the old places (sight lines checked on the copy).
                Vec3 bf = forward(route, N2_BLAST);
                double k = smooth((tick - CUTS[8]) / (CUTS[9] - CUTS[8]));
                return new CameraShot(frame(blast, bf, -150 + 20 * k, 34 - 6 * k, -70 + 8 * k), blast.add(0, 95 - 30 * k, 0), 68);
            }
            case 9 ->
            {
                // Creeping in on the smoke from the front quarter as it thins: a dark shape inside it, the burns
                // glowing as they close.
                Vec3 bf = forward(route, N2_BLAST);
                double k = smooth((tick - CUTS[9]) / (CUTS[10] - CUTS[9]));
                return new CameraShot(frame(blast, bf, 30 + 5 * k, 14 - 5 * k, -100 + 15 * k), actor.add(0, 32 + 4 * k, 0), 50);
            }
            case 10 ->
            {
                // Low on the apron ahead of it as it steps out of the smoke.
                Vec3 bf = forward(route, N2_BLAST);
                return new CameraShot(frame(blast, bf, 35, 3, -60), actor.add(0, 44, 0), 66);
            }
            case 11 ->
            {
                // Inside the ring line, down the boulevard from the city side: it comes on, the last batteries fire.
                double k = smooth((tick - CUT) / (CUTS[12] - CUT));
                return new CameraShot(frame(actor, f, 125 - 25 * k, 30 - 6 * k, 8), actor.add(0, 34, 0), 62);
            }
            default ->
            {
                // Last: over its shoulder as it walks into the city, the streets ahead of it.
                double k = smooth((tick - CUTS[12]) / (double) (DURATION - CUTS[12]));
                return new CameraShot(frame(actor, f, -60 - 15 * k, 62 - 8 * k, 45), frame(actor, f, 140, 12, 0), 66);
            }
        }
    }

    /**
     * Where the viewers' chunk window centres during camera shot {@code shot} (or the whole prologue for -1): the middle
     * of everything the camera and the actor visit then (the shots sampled at the route's own heights).
     */
    public static Vec3 stageCentre(Route route, int shot)
    {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        int from = shot < 0 ? 0 : CUTS[shot], to = shot < 0 || shot + 1 >= CUTS.length ? DURATION : CUTS[shot + 1];
        for (int t = from; t < to; t += 5)
        {
            Vec3 a = actor(route, t);
            Vec3 c = camera(route, t, a, actor(route, N2_BLAST), Ground.ROUTE).position();
            for (Vec3 p : new Vec3[] {a, c})
            {
                minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x);
                minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
            }
        }
        return new Vec3((minX + maxX) / 2, actor(route, from).y, (minZ + maxZ) / 2);
    }

    /**
     * Where a giant's feet land at path distance {@code s}: the ground profile opened over 24 blocks (the highest of
     * the lowest points in every 24-block stretch), so a deck, wall or trunk narrower than its stride is stepped over
     * instead of ridden up onto, while slopes keep their height. {@code column} is NaN where the ground is unknown.
     */
    public static double footing(java.util.function.DoubleUnaryOperator column, double s)
    {
        double best = Double.NaN;
        for (int a = -12; a <= 12; a += 3)
        {
            double low = Double.NaN;
            for (int b = -12; b <= 12; b += 3)
            {
                double h = column.applyAsDouble(s + a + b);
                if (!Double.isNaN(h) && (Double.isNaN(low) || h < low)) low = h;
            }
            if (!Double.isNaN(low) && (Double.isNaN(best) || low > best)) best = low;
        }
        return best;
    }

    /** Letterbox strength 0..1: in over the first ticks, out over the last. */
    public static float letterbox(double tick)
    {
        return (float) (smooth(tick / FADE) * (1 - smooth((tick - (DURATION - 2 * FADE)) / (2 * FADE))));
    }

    /** Static over the cut: 0..1. */
    public static float signalLoss(double tick)
    {
        double d = tick - CUT;
        if (d < -CUT_IN || d > CUT_OUT) return 0;
        return (float) (d < 0 ? smooth((d + CUT_IN) / CUT_IN) : 1 - smooth((d - CUT_OUT * .4) / (CUT_OUT * .6)));
    }

    /** The N² flash over the whole picture: 0..1, white for a sixth of a second, a glare fading over four and a half. */
    public static float n2Flash(double tick)
    {
        double d = tick - N2_BLAST;
        if (d < 0 || d > N2_FLASH) return 0;
        double glare = d < 3 ? 1 : Math.max(Math.exp(-(d - 3) / 11), .32 * Math.exp(-(d - 3) / 34));
        return (float) (glare * smooth((N2_FLASH - d) / 20));
    }

    public static final int N2_FLASH = 90;

    /**
     * How thick the smoke round the actor is: 0 clear, 1 solid. It closes over it a moment after the blast, stays solid
     * until HIDE_UNTIL, thins over the next 180 ticks to a veil (the dark shape shows in it while it regenerates) and
     * opens the rest of the way as it walks out.
     */
    public static float shroud(double tick)
    {
        double d = tick - N2_BLAST;
        if (d < 4) return 0;
        double close = smooth((d - 4) / 7);
        double open = tick < HIDE_UNTIL ? 0 : .7 * smooth((tick - HIDE_UNTIL) / 180) + .3 * smooth((tick - RESUME) / 70);
        return (float) (close * (1 - open));
    }

    /** Whether the actor is not drawn at all (the smoke is solid round it). */
    public static boolean actorHidden(double tick)
    {
        return tick >= HIDE_FROM && tick < HIDE_UNTIL;
    }

    /** How dark the actor is drawn: 1 a black shape against its own fire as the smoke opens, 0 lit as usual. */
    public static float silhouette(double tick)
    {
        if (tick < HIDE_FROM || tick >= SILHOUETTE_UNTIL) return 0;
        if (tick < HIDE_UNTIL + 100) return 1;
        return (float) (1 - smooth((tick - HIDE_UNTIL - 100) / (SILHOUETTE_UNTIL - HIDE_UNTIL - 100)));
    }
}
