package com.projectseele.client;

import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Run with AllChecks: which far Tokyo-3 towers Distant Horizons draws and which the skyline's shells stand in for (R66, 12-02). */
public final class FarTowersR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(double[] box, double... expected)
    {
        for (int i = 0; i < 6; i++) if (Math.abs(box[i] - expected[i]) > 1e-9) return false;
        return true;
    }

    /** A DH 2.3.4 full-data point: id, height and bottom (from the build bottom). */
    private static long point(int id, int bottom, int height)
    {
        return (id & 0xffffffffL) | ((long) height << 32) | ((long) bottom << 44);
    }

    public static void main(String[] args)
    {
        // The GeoFront dimension: y -1344 to 320, so the street (81) is 1425 up and the build 1664 high. DH's first
        // point is the open air from one past the build top down to the highest block, as its own rows store it.
        int build = 1664, street = 81 + 1344;
        LongArrayList standing = LongArrayList.of(point(0, street + 60, build + 1 - street - 60), point(7, street, 60), point(3, street - 4, 4));
        check(FarTowersR66.solidTop(standing, build) == street + 60, "A standing tower's top is under the open air: " + FarTowersR66.solidTop(standing, build));
        LongArrayList lowered = LongArrayList.of(point(0, street + 1, build - street), point(9, street, 1), point(7, street - 60, 60));
        check(FarTowersR66.solidTop(lowered, build) == street + 1, "A lowered tower leaves only its shaft cap at the street");
        check(FarTowersR66.solidTop(LongArrayList.of(point(0, 0, build + 1)), build) == 0, "An empty column has no top");
        check(FarTowersR66.solidTop(new LongArrayList(), build) == 0 && FarTowersR66.solidTop(null, build) == 0, "No column, no top");
        check(FarTowersR66.solidTop(LongArrayList.of(point(7, 100, 20)), build) == 120, "A column without its open air tops at its first point");

        int roof = street + 60;
        check(FarTowersR66.observe(street + 60, roof) == FarTowersR66.STANDING, "DH at the surveyed roof: standing");
        check(FarTowersR66.observe(street + 56, roof) == FarTowersR66.STANDING, "Four blocks under the roof is still standing (slabs, parapet gaps)");
        check(FarTowersR66.observe(street + 55, roof) == FarTowersR66.ABSENT, "Five under is not");
        check(FarTowersR66.observe(street + 1, roof) == FarTowersR66.ABSENT, "A shaft cap is not the tower");

        byte[] cells = new byte[8];
        int[] tall = {1, 3, 5};
        check(!FarTowersR66.absent(cells, tall), "Never seen: DH is trusted");
        cells[1] = FarTowersR66.STANDING; cells[3] = FarTowersR66.STANDING;
        check(!FarTowersR66.absent(cells, tall), "Seen standing, one column not yet seen");
        cells[5] = FarTowersR66.ABSENT;
        check(FarTowersR66.absent(cells, tall), "One tall column seen without the tower: DH lacks it");
        cells[0] = FarTowersR66.ABSENT; cells[5] = FarTowersR66.STANDING;
        check(!FarTowersR66.absent(cells, tall), "Columns outside the tower's tall roof do not count");

        float[] raised = new float[100];
        check(FarTowersR66.atRest(raised, false), "Every tower up, nothing special: at rest");
        check(!FarTowersR66.atRest(raised, true), "An alert, the Yashima night or its restore is not rest");
        check(!FarTowersR66.atRest(null, false), "No city state yet is not rest");
        float[] moving = raised.clone(); moving[37] = .02F;
        check(!FarTowersR66.atRest(moving, false), "One tower starting down ends the rest");
        float[] unknown = raised.clone(); unknown[5] = -2F;
        check(!FarTowersR66.atRest(unknown, false), "A tower of unknown state ends the rest");

        check(FarTowersR66.dhDraws(true, true, false), "At rest, DH holding the tower: DH draws it");
        check(!FarTowersR66.dhDraws(true, false, false), "Not at rest: the shell");
        check(!FarTowersR66.dhDraws(true, true, true), "DH lacking the standing tower: the shell");
        check(!FarTowersR66.dhDraws(false, true, false), "Switched off: always the shell, as before");

        check(FarTowersR66.shell(false, false, 0, 0, 0, 100_000), "The shell while DH does not draw the tower");
        // 12-09: taken back at 10 s, rebuild asked at 20 s.
        check(FarTowersR66.shell(true, false, 10_000, 5_000, 9_000, 15_000), "Taken back, rebuild not yet asked: the shell");
        check(FarTowersR66.shell(true, false, 10_000, 20_000, 9_000, 200_000), "Rebuild asked, tower not read again: the shell, however long DH takes");
        check(FarTowersR66.shell(true, false, 10_000, 20_000, 60_000, 63_000), "Read again uncut a moment ago: the shell while the mesh is built");
        check(!FarTowersR66.shell(true, false, 10_000, 20_000, 60_000, 60_000 + FarTowersR66.QUIET_MILLIS), "Then DH alone");
        check(FarTowersR66.shell(true, false, 10_000, 70_000, 60_000, 80_000), "A later rebuild before the shell went: the shell until read once more");
        check(!FarTowersR66.shell(true, true, 10_000, 70_000, 60_000, 80_000), "Once the shell went, a later rebuild does not bring it back");
        check(!FarTowersR66.shell(true, true, 10_000, 20_000, 90_000, 91_000), "Nor does DH reading the tower again (owner 12-09 flicker)");
        check(FarTowersR66.shell(false, true, 10_000, 20_000, 90_000, 91_000), "DH no longer drawing it: the shell");

        // 12-08: 18 chunks are 288 blocks; the shells start at 230.4 of them, by the farthest corner, in a circle.
        check(FarTowersR66.pastNative(0, 0, 180, 180, 200, 200, 288), "On the diagonal, 283 blocks off and past the loaded circle's fade: shell");
        check(FarTowersR66.pastNative(0, 0, 215, -10, 235, 10, 288), "In the fade band: shell");
        check(!FarTowersR66.pastNative(0, 0, 200, -10, 220, 10, 288), "Native blocks whole: no shell");
        check(FarTowersR66.pastNative(500, 500, 180, 180, 200, 200, 288) && FarTowersR66.pastNative(-60, 0, 180, -10, 200, 10, 288), "From any side");

        // 12-10 coarse DH columns: a section's detail level is its low 7 bits, its columns 2^(detail-6) blocks across.
        check(FarTowersR66.columnWidth(6) == 1 && FarTowersR66.columnWidth(7) == 2 && FarTowersR66.columnWidth(10) == 16,
                "Detail 6 is one block a column, each level above doubles it");
        check(FarTowersR66.columnWidth((-12L << 40) | (7L << 8) | 9) == 8, "The section's place does not change the width");
        check(FarTowersR66.columnWidth(3) == 1 && FarTowersR66.columnWidth(60) == FarTowersR66.WIDEST, "Clamped both ways");
        // Tower 0's footprint: x -299..-281, z 211..229. Its west edge column at detail 1 starts at -300 and holds -299.
        check(FarTowersR66.touches(-300, 220, 2, -299, 211, -281, 229), "A two-block column whose corner is west of the tower still holds its edge");
        check(!FarTowersR66.touches(-302, 220, 2, -299, 211, -281, 229), "The column before it does not");
        check(FarTowersR66.touches(-290, 208, 4, -299, 211, -281, 229), "Nor only along x: the north edge too");
        check(FarTowersR66.touches(-284, 220, 4, -299, 211, -281, 229) && !FarTowersR66.touches(-280, 220, 4, -299, 211, -281, 229),
                "On the east edge the column starting inside counts, the next one is street");
        check(!FarTowersR66.touches(-320, 220, 16, -299, 211, -281, 229) && FarTowersR66.touches(-320, 192, 32, -299, 211, -281, 229),
                "A wide column counts once it reaches the footprint");
        check(FarTowersR66.touches(-299, 211, 1, -299, 211, -281, 229) && !FarTowersR66.touches(-300, 211, 1, -299, 211, -281, 229),
                "One-block columns are the footprint itself, as before");

        // CityShellsDhR66 (12-03): each surveyed face is a slab one block deep behind it, set back from the face.
        double[] east = CityShellsDhR66.slab(0, 10, 2, 3, 4, 5, .06);
        check(near(east, 9, 3, 2, 9.94, 8, 6), "An east face's slab lies west of its plane: " + java.util.Arrays.toString(east));
        double[] west = CityShellsDhR66.slab(1, 10, 2, 3, 4, 5, .06);
        check(near(west, 10.06, 3, 2, 11, 8, 6), "A west face's slab lies east of its plane: " + java.util.Arrays.toString(west));
        double[] south = CityShellsDhR66.slab(2, 10, 2, 3, 4, 5, .06);
        check(near(south, 2, 3, 9, 6, 8, 9.94), "A south face's slab lies north of its plane: " + java.util.Arrays.toString(south));
        double[] north = CityShellsDhR66.slab(3, 10, 2, 3, 4, 5, .06);
        check(near(north, 2, 3, 10.06, 6, 8, 11), "A north face's slab lies south of its plane: " + java.util.Arrays.toString(north));
        double[] top = CityShellsDhR66.slab(4, 50, 2, 3, 4, 5, .06);
        check(near(top, 2, 49, 3, 6, 49.94, 8), "A roof's slab lies under it: " + java.util.Arrays.toString(top));
        check(CityShellsDhR66.newFrame(7) && !CityShellsDhR66.newFrame(7) && CityShellsDhR66.newFrame(8), "Towers are placed once a frame");
        // 12-09 far lids (FarLidsR66): Tokyo-3's middle shaft at (30, -35), lid block y 80; GeoFront build bottom -1344.
        int lidY = 80 + 1344, min = -1344;
        Object map = new Object();
        LongArrayList rim = LongArrayList.of(point(0, lidY + 1, build - lidY), point(5, lidY - 3, 4), point(8, 0, lidY - 3));
        check(FarLidsR66.cover(map, 30, -60, rim, min) == rim, "A street column next to the lid is left alone");
        LongArrayList shaft = LongArrayList.of(point(0, 200, build + 1 - 200), point(8, 0, 200));
        LongArrayList lidded = FarLidsR66.cover(map, 30, -35, shaft, min);
        check(lidded.size() == 4, "The shaft's air is split round a lid: " + lidded.size());
        check((int) lidded.getLong(1) == 5 && ((lidded.getLong(1) >>> 44) & 4095) == lidY && ((lidded.getLong(1) >>> 32) & 4095) == 1,
                "One block of the street's block at the lid's height");
        check(((lidded.getLong(0) >>> 44) & 4095) == lidY + 1 && ((lidded.getLong(2) >>> 44) & 4095) == 200
                && ((lidded.getLong(2) >>> 32) & 4095) == lidY - 200, "Air above and below the lid keeps the rest of the shaft");
        int covered = 0;
        for (long q : lidded) covered += (int) (q >>> 32) & 4095;
        check(covered == build + 1, "The split column still spans the build: " + covered);
        check(FarLidsR66.cover(new Object(), 30, -35, shaft, min).size() == 4
                && (int) FarLidsR66.cover(new Object(), 30, -35, shaft, min).getLong(1) == 8, "Without a street block known, the shaft floor's block");
        LongArrayList shut = LongArrayList.of(point(0, lidY + 1, build - lidY), point(9, lidY, 1), point(8, 0, lidY));
        check(FarLidsR66.cover(map, 30, -35, shut, min) == shut, "A column already solid at the lid is left alone");
        check(!FarLidsR66.near(30, 300) && FarLidsR66.near(30, -35) && FarLidsR66.near(-1250, -1520), "Only the lids' surroundings are looked at");
        System.out.println("FarTowersR66Test: " + checks + " checks passed.");
    }
}
