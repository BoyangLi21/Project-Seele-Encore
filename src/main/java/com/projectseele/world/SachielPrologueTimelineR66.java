package com.projectseele.world;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * R66 UN prologue to the Sachiel chapter (episode 1's structure, original lines): the Angel crosses the northern
 * hills, UN gunships fire on it and every hit stops on its A.T. Field, it downs one gunship, the UN sets off an N²
 * mine, the Angel stands up again regenerating, and command passes to NERV.
 *
 * Server and client both read this pure timeline: the server moves the actor and the gunships and sends the
 * lines; the client points the camera and draws the missiles, flashes and blast (server particles cannot reach a
 * commander deep in the GeoFront). Ticks count from the prologue's start. The actor walks the last {@link #PATH}
 * blocks of the real Sachiel's approach and stops where the real one spawns, so the chapter picks up seamlessly.
 */
public final class SachielPrologueTimelineR66
{
    public static final int DURATION = 1640;
    /** Blocks the actor walks; it ends at the real Sachiel's spawn. */
    public static final double PATH = 400;
    public static final double WALK_SPEED = .34;
    /** The actor stands still through the N² blast. */
    public static final int HALT = 1040, RESUME = 1320;
    public static final int CRAFT_ARRIVE = 200, CRAFT_ON_STATION = 280, CRAFT_DEPART = 920, CRAFT_GONE = 1000;
    public static final int CRAFTS = 3, DOWNED = 1, BEAM = 600, CRASH = 660;
    public static final int MISSILE_FLIGHT = 14;
    public static final int N2_BLAST = 1080, SMOKE_UNTIL = 1400, REGEN_FROM = 1300, REGEN_UNTIL = 1440;
    /** From here the prologue has told the commander it is an Angel, so the chapter's alert skips its first two lines. */
    public static final int PATTERN_BLUE = 560;
    public static final int FADE = 14;

    public record Line(int tick, String speaker, String channel, String key) {}

    private static final String CMD = "radio.projectseele.channel.command", UN = "radio.projectseele.channel.un";
    private static final String AOBA = "hud.projectseele.chat.name.aoba", HYUGA = "hud.projectseele.chat.name.hyuga",
            FUYUTSUKI = "hud.projectseele.chat.name.fuyutsuki", MAYA = "hud.projectseele.chat.name.maya",
            GENDO = "hud.projectseele.chat.name.gendo", UN_COMMANDER = "hud.projectseele.chat.name.un_commander",
            UN_AIR = "hud.projectseele.chat.name.un_air_control", UN_STAFF = "hud.projectseele.chat.name.un_staff";

    public static final List<Line> LINES = List.of(
            new Line(0, AOBA, CMD, "radio.projectseele.prologue.0"),
            new Line(100, HYUGA, CMD, "radio.projectseele.prologue.1"),
            new Line(200, UN_COMMANDER, UN, "radio.projectseele.prologue.2"),
            new Line(300, UN_AIR, UN, "radio.projectseele.prologue.3"),
            new Line(400, UN_STAFF, UN, "radio.projectseele.prologue.4"),
            new Line(480, FUYUTSUKI, CMD, "radio.projectseele.prologue.5"),
            new Line(PATTERN_BLUE, AOBA, CMD, "radio.projectseele.prologue.6"),
            new Line(640, HYUGA, CMD, "radio.projectseele.prologue.7"),
            new Line(720, UN_COMMANDER, UN, "radio.projectseele.prologue.8"),
            new Line(830, UN_STAFF, UN, "radio.projectseele.prologue.9"),
            new Line(920, UN_COMMANDER, UN, "radio.projectseele.prologue.10"),
            new Line(1010, UN_AIR, UN, "radio.projectseele.prologue.11"),
            new Line(1090, HYUGA, CMD, "radio.projectseele.prologue.12"),
            new Line(1180, UN_STAFF, UN, "radio.projectseele.prologue.13"),
            new Line(1260, AOBA, CMD, "radio.projectseele.prologue.14"),
            new Line(1340, MAYA, CMD, "radio.projectseele.prologue.15"),
            new Line(1420, UN_COMMANDER, UN, "radio.projectseele.prologue.16"),
            new Line(1500, GENDO, CMD, "radio.projectseele.prologue.17"),
            new Line(1570, FUYUTSUKI, CMD, "radio.projectseele.prologue.18"));

    private SachielPrologueTimelineR66() {}

    /** Whether the prologue plays at this chapter start: Sachiel, on the surface route, never seen in this world. */
    public static boolean shouldPlay(String chapter, boolean surfaceRoute, boolean seen)
    {
        return "sachiel".equals(chapter) && surfaceRoute && !seen;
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

    /** Blocks walked by {@code tick}, capped at {@link #PATH}. */
    public static double walked(double tick)
    {
        double moving = Math.min(tick, HALT) + Math.max(0, tick - RESUME);
        return Math.min(PATH, Math.max(0, moving) * WALK_SPEED);
    }

    /** Horizontal point on the path: {@code end} minus the distance still to walk along {@code dir}. */
    public static Vec3 pathPoint(Vec3 end, Vec3 dir, double tick)
    {
        return end.subtract(dir.scale(PATH - walked(tick)));
    }

    public static Vec3 lateral(Vec3 dir)
    {
        return new Vec3(-dir.z, 0, dir.x);
    }

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private static double smooth(double x)
    {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** Gunship {@code i}'s hover point over the actor at {@code actor}; {@code dir} points from the Angel to the city. */
    public static Vec3 craftStation(int i, double tick, Vec3 actor, Vec3 dir)
    {
        Vec3 side = lateral(dir);
        return actor.add(dir.scale(115 + 12 * i)).add(side.scale(-55 + 55 * i + 10 * Math.sin((tick + 40 * i) * .035)))
                .add(UP.scale(52 + 7 * i + 3 * Math.sin((tick + 17 * i) * .05)));
    }

    /** Gunship {@code i}'s position, or null while it does not exist (before arrival, after leaving or crashing). */
    public static Vec3 craftPosition(int i, double tick, Vec3 actor, Vec3 dir, double groundY)
    {
        if (tick < CRAFT_ARRIVE) return null;
        if (i == DOWNED && tick >= CRASH) return null;
        if (tick >= CRAFT_GONE) return null;
        Vec3 side = lateral(dir);
        if (tick < CRAFT_ON_STATION)
        {
            Vec3 from = actor.add(dir.scale(420)).add(side.scale(-60 + 60 * i)).add(UP.scale(95));
            return from.lerp(craftStation(i, tick, actor, dir), smooth((tick - CRAFT_ARRIVE) / (double) (CRAFT_ON_STATION - CRAFT_ARRIVE)));
        }
        if (i == DOWNED && tick >= BEAM)
        {
            Vec3 hit = craftStation(i, BEAM, actor, dir);
            double fall = (tick - BEAM) / (double) (CRASH - BEAM);
            return new Vec3(hit.x + dir.x * 25 * fall, hit.y + (groundY - hit.y) * fall * fall, hit.z + dir.z * 25 * fall);
        }
        if (tick >= CRAFT_DEPART)
        {
            Vec3 away = actor.add(dir.scale(480)).add(side.scale(-80 + 80 * i)).add(UP.scale(110));
            return craftStation(i, CRAFT_DEPART, actor, dir).lerp(away, smooth((tick - CRAFT_DEPART) / (double) (CRAFT_GONE - CRAFT_DEPART)));
        }
        return craftStation(i, tick, actor, dir);
    }

    /** Ticks at which gunship {@code i} launches a missile. */
    public static boolean fires(int i, int tick)
    {
        if (tick >= 300 && tick < 400) return (tick - 300 - 4 * i) % 12 == 0 && tick - 300 - 4 * i >= 0;
        if (i != DOWNED && tick >= 700 && tick < 820) return (tick - 700 - 3 * i) % 10 == 0 && tick - 700 - 3 * i >= 0;
        return false;
    }

    /** Where a missile meets the field: on a sphere round the Angel's chest, facing the gunship. */
    public static Vec3 fieldImpact(Vec3 actor, Vec3 from)
    {
        Vec3 chest = actor.add(0, 32, 0);
        Vec3 toward = from.subtract(chest);
        return chest.add(toward.lengthSqr() < 1e-6 ? new Vec3(0, 0, 28) : toward.normalize().scale(28));
    }

    public record Shot(Vec3 position, Vec3 target) {}

    /**
     * The camera at {@code tick}. {@code actor} is the actor's feet now, {@code blastActor} its feet at the N² blast
     * (the far shot holds still through the blast so the cross does not drag the camera with it).
     */
    public static Shot shot(double tick, Vec3 actor, Vec3 blastActor, Vec3 dir)
    {
        Vec3 side = lateral(dir);
        if (tick < 200)
        {
            double k = smooth(tick / 200);
            return new Shot(actor.add(dir.scale(170 - 30 * k)).add(side.scale(40)).add(UP.scale(70 - 10 * k)), actor.add(UP.scale(30)));
        }
        if (tick < 420) return new Shot(actor.add(dir.scale(175)).add(side.scale(-60)).add(UP.scale(62)), actor.add(UP.scale(32)));
        if (tick < 560) return new Shot(actor.add(dir.scale(75)).add(side.scale(35)).add(UP.scale(12)), actor.add(UP.scale(38)));
        if (tick < 700) return new Shot(actor.add(side.scale(170)).add(dir.scale(70)).add(UP.scale(45)), actor.add(dir.scale(80)).add(UP.scale(45)));
        if (tick < 920) return new Shot(actor.add(dir.scale(210)).add(side.scale(90)).add(UP.scale(95)), actor.add(UP.scale(28)));
        if (tick < N2_BLAST) return new Shot(actor.add(dir.scale(380)).add(side.scale(130)).add(UP.scale(120)), actor.add(UP.scale(60)));
        if (tick < 1260) return new Shot(blastActor.add(dir.scale(380)).add(side.scale(130)).add(UP.scale(120)), blastActor.add(UP.scale(90)));
        if (tick < 1420) return new Shot(actor.add(dir.scale(120)).add(side.scale(-50)).add(UP.scale(30)), actor.add(UP.scale(40)));
        double k = smooth((tick - 1420) / (double) (DURATION - 1420));
        return new Shot(actor.add(dir.scale(95 - 40 * k)).add(UP.scale(25 + 10 * k)), actor.add(UP.scale(48)));
    }

    /** Letterbox strength 0..1: in over the first ticks, out over the last. */
    public static float letterbox(double tick)
    {
        return (float) (smooth(tick / FADE) * (1 - smooth((tick - (DURATION - 2 * FADE)) / (2 * FADE))));
    }
}
