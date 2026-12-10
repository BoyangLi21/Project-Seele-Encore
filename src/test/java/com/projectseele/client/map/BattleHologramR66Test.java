package com.projectseele.client.map;

import java.util.List;

import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleBroadcastR66.Contact;

/** Run with AllChecks: the MAGI hologram's framing, orientation, geometry, markers and captions (R66). */
public final class BattleHologramR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static final BattleMapViewR66.Terrain HILLS = new BattleMapViewR66.Terrain()
    {
        @Override
        public double height(double x, double z)
        {
            return 80 + 60 * Math.sin(x / 140.0) * Math.cos(z / 190.0);
        }

        @Override
        public boolean water(double x, double z)
        {
            return false;
        }
    };

    private static Contact angel(double x, double z)
    {
        return new Contact(BattleBroadcastR66.KIND_ANGEL, 0, x, 80, z, 60F, 0.83F, BattleBroadcastR66.PRIMARY,
                "SACHIEL", "HP 83%  AT FIELD");
    }

    private static Contact unit(int variant, double x, double y, double z, String status)
    {
        return new Contact(BattleBroadcastR66.KIND_UNIT, variant, x, y, z, 48F, 0.85F, 0, "EVA-0" + variant, status);
    }

    public static void main(String[] args)
    {
        // Framing: the long side runs north-south, every contact on the Angel's level fits.
        BattleHologramR66.Frame idle = BattleHologramR66.frame(List.of());
        check(Math.abs(idle.halfZ() / idle.halfX() - BattleHologramR66.ASPECT) < 1e-9, "The frame has the hologram's shape");
        Contact sachiel = angel(60, 180);
        Contact unit00 = unit(0, -40, 81, 330, "DEPLOYED  HP 100%  INT 3:17");
        Contact unit01 = unit(1, 150, 81, 1100, "DEPLOYED  HP 85%  INT 2:57");
        Contact caged = unit(2, -11.5, -1155, 328, "NO POWER  HP 100%");
        List<Contact> battle = List.of(sachiel, unit00, unit01, caged);
        BattleHologramR66.Frame frame = BattleHologramR66.frame(battle);
        check(!frame.underground() && frame.halfX() >= BattleHologramR66.MIN_HALF, "A surface frame, at least the minimum");
        for (Contact c : List.of(sachiel, unit00, unit01))
            check(Math.abs(c.x() - frame.x()) <= frame.halfX() && Math.abs(c.z() - frame.z()) <= frame.halfZ(),
                    "Every surface contact fits: " + c.name());
        check(!BattleHologramR66.needsRebuild(frame, frame), "The same ground is not rebuilt");
        check(!BattleHologramR66.needsRebuild(frame, new BattleHologramR66.Frame(frame.x() + frame.halfX() * 0.1, frame.z(),
                frame.halfX(), frame.halfZ(), false, 0)), "A small drift keeps the built ground");
        check(BattleHologramR66.needsRebuild(frame, new BattleHologramR66.Frame(frame.x() + frame.halfX() * 0.2, frame.z(),
                frame.halfX(), frame.halfZ(), false, 0)), "A fifth of the width away rebuilds");
        check(BattleHologramR66.needsRebuild(frame, new BattleHologramR66.Frame(frame.x(), frame.z(), frame.halfX() * 1.3,
                frame.halfZ() * 1.3, false, 0)), "Zooming out a third rebuilds");
        check(BattleHologramR66.needsRebuild(null, frame) && BattleHologramR66.needsRebuild(frame,
                new BattleHologramR66.Frame(30, 300, 320, 498, true, -460)), "Nothing built, or a change of level, rebuilds");

        // Orientation: east to the operators' right, north away from them, relief out of the plane toward them.
        BattleHologramR66.Built built = BattleHologramR66.build(frame, HILLS);
        BattleHologramR66.Mapping m = built.mapping();
        check(m.u(frame.x() + 100) > m.u(frame.x()), "East is +u");
        check(Math.abs(m.v(frame.z() + frame.halfZ())) < 1e-9 && Math.abs(m.v(frame.z() - frame.halfZ())
                - BattleHologramR66.LENGTH) < 1e-6, "South edge at the near end, north edge at the far end");
        check(Math.abs(m.u(frame.x() + frame.halfX()) - BattleHologramR66.WIDTH / 2) < 1e-9, "The east edge is the right edge");
        double[] near = BattleHologramR66.room(0, 0, 0), right = BattleHologramR66.room(1, 0, 0);
        double[] far = BattleHologramR66.room(0, BattleHologramR66.LENGTH, 0), up = BattleHologramR66.room(0, 0, 1);
        check(near[0] == BattleHologramR66.NEAR_X && near[1] == BattleHologramR66.NEAR_Y && near[2] == BattleHologramR66.NEAR_Z,
                "Local zero is the near edge centre");
        check(right[0] < near[0], "The operators face +Z, so their right is -X");
        double rise = Math.toDegrees(Math.atan2(far[1] - near[1], far[2] - near[2]));
        check(Math.abs(rise - BattleHologramR66.TILT) < 1e-6 && far[2] > near[2], "The plane reclines away from the operators");
        check(up[1] > near[1] && up[2] < near[2], "Relief rises up and toward the operators");
        double[][] axes = BattleHologramR66.axes();
        double[] cross = {axes[0][1] * axes[1][2] - axes[0][2] * axes[1][1], axes[0][2] * axes[1][0] - axes[0][0] * axes[1][2],
                axes[0][0] * axes[1][1] - axes[0][1] * axes[1][0]};
        check(Math.abs(cross[0] - axes[2][0]) + Math.abs(cross[1] - axes[2][1]) + Math.abs(cross[2] - axes[2][2]) < 1e-9,
                "u, v, h form a right-handed frame, so the flat ribbons face the operators");

        // Static geometry: bounded, inside the plate and its relief, every kind of line present.
        BattleHologramR66.Lines lines = built.lines();
        check(lines.count > 2000 && lines.count < 12000, "A few thousand static lines: " + lines.count);
        check(built.relief() <= BattleHologramR66.RELIEF + 1e-9 && built.relief() > 1, "Relief within the cap: " + built.relief());
        boolean orange = false, yellow = false, white = false, contour = false;
        for (int i = 0; i < lines.count; i++)
        {
            for (int k = 0; k < 6; k++) check(Float.isFinite(lines.points[i * 6 + k]), "Finite line points");
            for (int e = 0; e < 2; e++)
            {
                float u = lines.points[i * 6 + e * 3], v = lines.points[i * 6 + e * 3 + 1], h = lines.points[i * 6 + e * 3 + 2];
                check(Math.abs(u) <= BattleHologramR66.WIDTH / 2 + 0.4 && v >= -0.4 && v <= BattleHologramR66.LENGTH + 0.4
                        && h >= 0 && h <= built.relief() + 0.7, "Line inside the hologram's box: " + u + "," + v + "," + h);
            }
            int c = lines.colours[i];
            int r = MonitorRasterR66.red(c), g = MonitorRasterR66.green(c), b = MonitorRasterR66.blue(c);
            orange |= r > 100 && g < r * 0.6 && b < 40;
            yellow |= r > 200 && g > 180 && b < 80;
            white |= r > 200 && g > 200 && b > 200;
            contour |= c == BattleMapViewR66.CONTOUR || c == BattleMapViewR66.INDEX_CONTOUR;
        }
        check(orange && yellow && white && contour, "Orange mesh, contours, yellow grid and white lattice all drawn");
        BattleHologramR66.Built flat = BattleHologramR66.build(new BattleHologramR66.Frame(30, 300, 320, 498, true, -460), HILLS);
        check(flat.relief() == 0 && flat.lines().count > 1000, "A GeoFront hologram is a flat lattice at the floor");

        // Markers: an octahedron for the Angel, tetrahedra for the Units on the hologram, nothing for the caged one.
        BattleHologramR66.Lines marks = BattleHologramR66.markers(m, HILLS, battle, 0.0);
        BattleHologramR66.Mark angelMark = BattleHologramR66.mark(m, HILLS, sachiel);
        check(angelMark != null && angelMark.body() > angelMark.ground(), "The Angel floats over its ground");
        check(BattleHologramR66.mark(m, HILLS, caged) == null, "The caged Unit is not on the surface hologram");
        int red = 0, purple = 0, orangeUnit = 0, crimson = 0;
        for (int i = 0; i < marks.count; i++)
        {
            int c = marks.colours[i];
            if (c == BattleMapViewR66.RED) red++;
            if (c == BattleMapViewR66.UNIT[1]) purple++;
            if (c == BattleMapViewR66.UNIT[0]) orangeUnit++;
            if (c == BattleMapViewR66.UNIT[2]) crimson++;
        }
        check(red == 12, "Twelve octahedron edges for the Angel: " + red);
        check(purple == 6 && orangeUnit == 6, "Six tetrahedron edges for each Unit on the hologram");
        check(crimson == 0, "No marker for the Unit in its cage");
        check(BattleHologramR66.markers(m, HILLS, List.of(), 0).count == 0, "No contacts, no markers");

        // Captions: title and pattern on the left with the Angel, the Units on the right, short lines.
        List<BattleHologramR66.Caption> captions = BattleHologramR66.captions(m, HILLS, battle, "LIVE HELI-1");
        check(captions.get(0).column() == 0 && captions.get(0).row() == 0 && captions.get(0).text().equals("TACTICAL MAP"),
                "The title heads the left panel");
        check(captions.stream().anyMatch(c -> c.column() == 0 && c.text().equals("PATTERN BLUE")), "The pattern line");
        check(captions.stream().anyMatch(c -> c.column() == 0 && c.text().equals("SACHIEL 83%"))
                && captions.stream().anyMatch(c -> c.column() == 0 && c.text().equals(" AT FIELD")), "The Angel's two lines");
        check(captions.stream().anyMatch(c -> c.column() == 1 && c.text().equals("EVA-00 85% 3:17"))
                && captions.stream().anyMatch(c -> c.column() == 1 && c.text().equals(" DEPLOYED")), "A Unit's two lines");
        check(captions.stream().anyMatch(c -> c.column() == 1 && c.text().equals(" NO POWER GEOFRONT")),
                "A Unit off the hologram says where it is");
        check(captions.stream().anyMatch(c -> c.column() == 0 && c.text().equals("LIVE HELI-1")
                && c.colour() == BattleMapViewR66.RED), "The broadcast's state, red while live");
        for (BattleHologramR66.Caption c : captions)
            check(c.text().length() <= (c.column() == 1 ? BattleHologramR66.UNIT_COLUMNS : BattleHologramR66.CAPTION_COLUMNS), "Caption fits its panel: " + c.text());
        check(BattleHologramR66.rowTop(0) == 0 && BattleHologramR66.rowTop(1) == 15 && BattleHologramR66.rowTop(2) == 25,
                "The title takes a row and a half");
        check(BattleHologramR66.captions(m, HILLS, List.of(), null).stream()
                .anyMatch(c -> c.text().equals("NO PATTERN")), "No Angel: no pattern");
        check(BattleHologramR66.label(sachiel).equals("SACHIEL 83%"), "Marker label: name and health");
        System.out.println("BattleHologramR66Test: " + checks + " checks passed.");
    }
}
