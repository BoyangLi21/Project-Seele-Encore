package com.projectseele.entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Run with AllChecks: R66 umbilical phase F. An Angel attack's volume cuts the cable where it crosses it outside the
 * Unit's own hull; a blow on the body alone does not. Swept volumes are tested as a row of small boxes. Every Angel
 * with a damage volume hands it to the cut test.
 */
public final class AngelCableCutsR66Test
{
    private static final Path JAVA = Path.of("src/main/java/com/projectseele");
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** A Unit standing at x 50 on the street, its plug's ground 6 blocks behind it toward the socket. */
    private static final AABB STANDING = new AABB(41.5, 64, -8.5, 58.5, 124, 8.5);
    private static final Vec3 PLUG_GROUND = new Vec3(44, 64, 0);

    public static void main(String[] args) throws Exception
    {
        decision();
        preCheck();
        volumes();
        perAttack();
        wiring();
        System.out.println("AngelCableCutsR66Test: " + checks + " checks passed.");
    }

    private static UmbilicalTrailR66 street()
    {
        var trail = new UmbilicalTrailR66();
        trail.reset(0, 64, 0);
        trail.offer(40, 64, 0);
        return trail;
    }

    private static boolean cuts(UmbilicalTrailR66 trail, AABB box, AABB hull, Vec3 plugGround, double[] at)
    {
        return EvaUmbilicalR66.near(trail, box, hull) && EvaUmbilicalR66.crosses(trail, box, plugGround, hull, at);
    }

    private static boolean cutsAny(UmbilicalTrailR66 trail, AABB[] boxes)
    {
        for (AABB box : boxes) if (cuts(trail, box, STANDING, PLUG_GROUND, null)) return true;
        return false;
    }

    private static void decision()
    {
        var trail = street();
        double[] at = new double[3];
        check(cuts(trail, new AABB(18, 60, -3, 22, 70, 3), STANDING, PLUG_GROUND, at), "A blade across the street cuts the cable");
        check(at[0] >= 18 && at[0] <= 22 && Math.abs(at[1] - 64) < 1e-9, "where it crosses: " + Arrays.toString(at));
        check(!cuts(trail, new AABB(18, 60, 10, 22, 70, 14), STANDING, PLUG_GROUND, null), "A blade beside it does not");

        // A blow on the body: the box holds the hull, the plug's drop and the end of the last stretch, nothing more.
        AABB body = new AABB(42, 70, -6, 58, 120, 6);
        check(!cuts(trail, body, STANDING, PLUG_GROUND, null), "A blow on the Unit's body does not cut its cable");
        check(trail.crossing(body.minX, body.minY, body.minZ, body.maxX, body.maxY, body.maxZ, 44, 64, 0, 44, 111.2, 0, null),
                "though the same box meets the drop to the plug, which runs inside the hull");
        AABB feet = new AABB(42, 60, -6, 58, 70, 6);
        check(!cuts(trail, feet, STANDING, PLUG_GROUND, null), "A stamp at its feet, inside the hull, does not either");

        // The same blow carried on behind the Unit over the street cuts where it leaves the hull.
        check(cuts(trail, new AABB(30, 60, -3, 58, 120, 3), STANDING, PLUG_GROUND, at), "A sweep from the body back over the street cuts");
        check(at[0] >= 30 && at[0] < STANDING.minX && Math.abs(at[1] - 64) < 1e-9, "outside the hull: " + Arrays.toString(at));
        check(cuts(trail, new AABB(40.5, 60, -3, 43, 70, 3), STANDING, PLUG_GROUND, at) && at[0] < STANDING.minX,
                "The last stretch counts up to the hull's side: " + Arrays.toString(at));

        // In the air the drop to the plug hangs below the hull to the ground, and that part is cable to cut.
        AABB jumping = STANDING.move(0, 16, 0);
        check(cuts(trail, new AABB(42, 66, -2, 46, 78, 2), jumping, PLUG_GROUND, at) && at[1] >= 66 && at[1] <= 78,
                "Under a Unit in the air the hanging cable is cut: " + Arrays.toString(at));
        check(!cuts(trail, new AABB(42, 66, -2, 46, 78, 2), STANDING, PLUG_GROUND, null), "The same box inside a standing Unit is not");

        // A prone Unit's plug is no higher than its hull: a sweep over it meets no cable.
        AABB prone = new AABB(26, 64, -24, 74, 81, 24);
        check(!cuts(trail, new AABB(40, 85, -3, 48, 95, 3), prone, PLUG_GROUND, null), "A whip over a prone Unit's back cuts nothing");

        var empty = new UmbilicalTrailR66();
        check(!cuts(empty, new AABB(-1000, -1000, -1000, 1000, 1000, 1000), STANDING, PLUG_GROUND, null), "No trail, nothing to cut");
    }

    private static void preCheck()
    {
        var trail = street();
        check(!EvaUmbilicalR66.near(trail, new AABB(200, 60, 200, 210, 70, 210), STANDING), "A box far from the cable fails the first test");
        check(!EvaUmbilicalR66.near(trail, new AABB(0, 200, -3, 40, 210, 3), STANDING), "So does one high over it");
        check(EvaUmbilicalR66.near(trail, new AABB(18, 60, -3, 22, 70, 3), STANDING), "A box over the street passes");
        check(EvaUmbilicalR66.near(trail, new AABB(45, 100, -1, 46, 101, 1), STANDING), "A box at the Unit passes (the drop to the plug is there)");
        check(EvaUmbilicalR66.near(trail, new AABB(41, 0, -1, 43, 10, 1), STANDING), "A box under the Unit passes (the plug's ground may lie lower)");
        check(!EvaUmbilicalR66.near(trail, new AABB(18, 60, 60, 22, 70, 64), STANDING), "A box off to the side does not");
        trail.offer(40, 64, 62);
        check(EvaUmbilicalR66.near(trail, new AABB(18, 60, 60, 22, 70, 64), STANDING), "After the cable bends that way it does");
        var copy = new UmbilicalTrailR66();
        copy.unpack(0, 64, 0, trail.pack());
        check(copy.near(39, 63, 61, 41, 65, 63), "A trail read back from a save knows its bounds");
        for (int pass = 0; pass < 5; pass++) trail.pull(0, 64, 0, (x, z) -> 64);
        check(!trail.near(18, 60, 60, 22, 70, 64), "Pulled back to the socket, the bounds shrink with it");
    }

    private static void volumes()
    {
        var trail = street();
        // A beam from high up to the ground: a row of small boxes the full length, ends included.
        Vec3 from = new Vec3(0, 200, 0), to = new Vec3(100, 64, 0);
        AABB[] beam = AngelCableCutsR66.pieces(from, to, from, to, 2.2);
        check(beam.length == (int) Math.ceil(from.distanceTo(to) / 4.4), "Pieces no longer than twice the radius: " + beam.length);
        check(beam[0].contains(from) && beam[beam.length - 1].contains(to), "The row reaches both ends");
        for (AABB box : beam) check(box.getXsize() <= 100.0 / beam.length + 4.4 + 1e-9 && box.getYsize() <= 136.0 / beam.length + 4.4 + 1e-9,
                "Each piece is small: " + box);
        check(AngelCableCutsR66.pieces(new Vec3(0, 0, 0), new Vec3(10000, 0, 0), new Vec3(0, 0, 0), new Vec3(10000, 0, 0), 1).length
                == AngelCableCutsR66.MAX_PIECES, "A volume is never more than 128 boxes");
        check(AngelCableCutsR66.pieces(new Vec3(5, 5, 5), new Vec3(5, 5, 5), new Vec3(5, 5, 5), new Vec3(5, 5, 5), 1).length == 1,
                "A point is one box");

        // Ramiel's beam: high over the cable it cuts nothing; where it meets the ground on the street it cuts.
        check(!cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(20, 222, 0), new Vec3(20, 100, 0), new Vec3(20, 222, 0), new Vec3(20, 100, 0), 2.2)),
                "A beam that stops over the cable does not cut it");
        check(cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(20, 222, 60), new Vec3(20, 64, 0), new Vec3(20, 222, 60), new Vec3(20, 64, 0), 2.2)),
                "A beam that burns into the street on the cable cuts it");
        check(!cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(20, 222, 60), new Vec3(20, 64, 8), new Vec3(20, 222, 60), new Vec3(20, 64, 8), 2.2)),
                "One that lands eight blocks beside it does not");
        // A diagonal beam whose single box would hold the cable, passing twenty blocks over it.
        Vec3 a = new Vec3(0, 64, -20), b = new Vec3(40, 104, 20);
        check(trail.crosses(-2.2, 61.8, -22.2, 42.2, 106.2, 22.2, 44, 64, 0, 44, 111, 0), "(its one box would meet the cable)");
        check(!cutsAny(trail, AngelCableCutsR66.pieces(a, b, a, b, 2.2)), "the row of pieces does not");

        // Shamshel's whip swung across the street between two samples cuts; swung beside it, it does not.
        check(cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(10, 64.5, -6), new Vec3(22, 64.5, -6), new Vec3(10, 64.5, 6), new Vec3(22, 64.5, 6), .7)),
                "A whip swept across the street cuts the cable");
        check(!cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(10, 64.5, 4), new Vec3(22, 64.5, 4), new Vec3(10, 64.5, 10), new Vec3(22, 64.5, 10), .7)),
                "A whip swept beside it does not");
        check(!cutsAny(trail, AngelCableCutsR66.pieces(new Vec3(10, 70, -6), new Vec3(22, 70, -6), new Vec3(10, 70, 6), new Vec3(22, 70, 6), .7)),
                "Nor one swept six blocks over it");

        // A blast box round an impact on the street, and the same blast at a Unit's head.
        double r = 12;
        check(cutsAny(trail, new AABB[] {AABB.ofSize(new Vec3(20, 64, 9), r * 2, r * 2, r * 2)}), "A blast on the street beside the cable cuts it");
        check(!cutsAny(trail, new AABB[] {AABB.ofSize(new Vec3(50, 119, 0), r * 2, r * 2, r * 2)}), "A blast on the Unit's head does not");
    }

    private static void perAttack()
    {
        var cuts = new AngelCableCutsR66("Test");
        UUID unit = UUID.randomUUID();
        Set<UUID> cut = cuts.attack(1).cutThisAttack();
        cut.add(unit);
        check(cuts.attack(1).cutThisAttack().contains(unit), "Within one attack a Unit cut once is remembered");
        check(!cuts.attack(2).cutThisAttack().contains(unit), "The next attack may cut it again (after it plugged back in)");
    }

    private static String read(String file) throws Exception
    {
        return Files.readString(JAVA.resolve(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** From the method's signature to the end of its body (Allman braces, four-space members). */
    private static String method(String source, String signature)
    {
        int at = source.indexOf(signature);
        check(at >= 0, "found " + signature);
        int end = source.indexOf("\n    }\n", at);
        return source.substring(at, end < 0 ? source.length() : end);
    }

    private static void wiring() throws Exception
    {
        String shamshel = read("entity/ShamshelEntity.java");
        String sweep = method(shamshel, "private void tickSweep()");
        check(sweep.contains("boolean whipLive=") && sweep.contains("ServerLevel cableLevel=whipLive&&"), "Shamshel tests cables only while a whip is live");
        check(sweep.contains("swept(cableLevel,\"whip\",previous.get(i-1),previous.get(i),from,end,WHIP_RADIUS)"),
                "Shamshel's whip hands its swept segment, clipped at walls, to the cut");
        check(sweep.contains("swept(cableLevel,\"ground whip\""), "and so does the plate sweep");

        String sachiel = read("entity/SachielEntity.java");
        String strike = method(sachiel, "private void tickStrike()");
        check(strike.contains("ServerLevel cableLevel=strikeLive&&"), "Sachiel tests cables only in a strike's live window");
        check(strike.contains("cableCuts.attack(strikeChoice).beam(cableLevel,strikeName(mode),start,wall.getLocation(),STRIKE_RADIUS)"),
                "Sachiel's hand and arm lance hand their contact segment to the cut, hit or miss");
        check(strike.contains("if(!striking||strikeHit)continue;"), "and the damage still stops at the first hit");

        String ramiel = read("entity/RamielEntity.java");
        String fire = method(ramiel, "private void fireBeam(");
        check(fire.contains("cuts.beam(cableLevel, \"beam\", from, end, AngelCableCutsR66.RAMIEL_BEAM_RADIUS)"), "Ramiel's beam path cuts");
        check(fire.contains("if (blast) cuts.box(cableLevel, \"beam blast\""), "and its blast, when it has one");
        String drill = ramiel.substring(ramiel.indexOf("static class DrillAttackGoal"));
        check(drill.contains("drillCableCuts.attack(this.drillCount).box(serverLevel, \"drill\", column)"), "Ramiel's drill column cuts while it drills");

        String zeruel = read("entity/ZeruelEntity.java");
        check(method(zeruel, "private void paperArmSweep(").contains("box(server,\"arm sweep\",zone)"), "Zeruel's arm sweep zone cuts");
        String eye = method(zeruel, "private void eyeBeam(");
        check(eye.contains("cuts.beam(server,\"eye beam\",from,impact,") && eye.contains("cuts.box(server,\"eye beam blast\""), "Zeruel's eye beam and blast cut");

        String gaghiel = read("entity/GaghielEntity.java");
        check(method(gaghiel, "private void contactSegment(").contains("cableCuts.attack(server.getGameTime()-entityData.get(AGE))"),
                "Gaghiel's jaws and fins cut along their swept segment");

        String plate = read("world/SurfaceAngelAssaultR52.java");
        check(method(plate, "private static void contact(").contains("cableCutsR66().attack(level.getGameTime()).beam(level,\"armour beam\""),
                "Sachiel's armour beam cuts along its drawn path");

        // Every Angel with a damage volume is wired; Israfel's blows land on its target alone (vanilla melee).
        Pattern angel = Pattern.compile("class\\s+(\\w+)\\s+extends\\s+[\\w.]+\\s+implements\\s+[^{]*\\bAngel\\b");
        Set<String> volumeless = Set.of("IsrafelEntity");
        int angels = 0;
        try (var files = Files.list(JAVA.resolve("entity")))
        {
            for (Path file : files.toList())
            {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                var m = angel.matcher(source);
                if (!m.find()) continue;
                angels++;
                String name = m.group(1);
                if (volumeless.contains(name)) check(!source.contains("AngelCableCutsR66"), name + " is listed as having no volume");
                else check(source.contains("new AngelCableCutsR66(\""), name + " hands its attacks to the cable cut");
            }
        }
        check(angels >= 6, "All the Angels were scanned: " + angels);

        String link = read("entity/EvaUmbilicalR66.java");
        check(link.contains("\"R66 cable cut by {} {}: unit {}"), "One log line a cut, naming the Angel and the attack");
        check(method(link, "private void set(").contains("PLUGGED.add(this)") && method(link, "void removed()").contains("PLUGGED.remove(this)"),
                "Plugged cables are kept in their own set, so attacks never scan the level's entities");
        check(method(link, "boolean crosses(ServerLevel level, AABB box)").contains("if (!near(trail, box, hull)) return false;"),
                "The bounds test comes before any ground read");
    }
}
