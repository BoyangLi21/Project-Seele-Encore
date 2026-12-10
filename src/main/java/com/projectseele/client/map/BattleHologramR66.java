package com.projectseele.client.map;

import java.util.List;

import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleBroadcastR66.Contact;

/**
 * The MAGI tactical map as a hologram standing in the S20 command room (R66, owner's layout of 2026-11-30): the
 * terrain of the battle projected into the air over the flat pilot-status table, reclined toward the main screen,
 * with no screen behind it. Only glowing lines and text.
 *
 * <p>Pure geometry in hologram-local coordinates: {@code u} across (to the operators' right, which is east),
 * {@code v} along the reclined plane away from the operators (north), {@code h} out of the plane (relief). The client
 * draws the static part once into a vertex buffer and adds the markers each frame.</p>
 */
public final class BattleHologramR66
{
    /**
     * Near edge centre, in the S20 frame before the headquarters offset (world y is 93 lower in this save): six
     * blocks over the flat board's near end, so the hologram floats clear of its table. Its far edge stays below the
     * broadcast's lower edge as seen from the operators' gallery.
     */
    public static final double NEAR_X = 28.0D, NEAR_Y = -431.5D, NEAR_Z = 314.5D;
    /** Recline above horizontal; the plane rises away from the operators. */
    public static final double TILT = 28.0D;
    public static final double WIDTH = 18.0D, LENGTH = 28.0D, ASPECT = LENGTH / WIDTH;
    /** Highest relief allowed out of the plane, in blocks. */
    public static final double RELIEF = 4.5D;
    public static final int CELLS_U = 34, CELLS_V = 53;
    /**
     * The two caption panels stand upright beside the hologram, facing the operators, over the side galleries:
     * left (the room's +X side) for the title, the pattern and the Angels, right for the Units. Top-left corners in
     * the S20 frame; text runs toward -X. The hall is open from x 7 to 49 at this height, but the MAGI screen and the
     * launch-route screen stand in front of its sides (CommandRoomR66): the left panel starts where the middle seats
     * see past the MAGI screen, the right one ends before the other.
     */
    public static final double[] CAPTION_X = {44.4D, 18.5D};
    public static final double CAPTION_Y = -421.0D, CAPTION_Z = 324.0D;
    public static final float CAPTION_SCALE = 0.07F;
    /** Longest line of the left panel: 18 characters at this scale are 7.5 blocks, what is left beside the hologram. */
    public static final int CAPTION_COLUMNS = 18;
    /** Longest line of the Units' panel: past 8 blocks or so the launch-route screen covers it from the upper deck. */
    public static final int UNIT_COLUMNS = 20;
    /** Width of a static line ribbon, by kind. */
    public static final float MESH_WIDTH = 0.06F, CONTOUR_WIDTH = 0.07F, GRID_WIDTH = 0.07F, LATTICE_WIDTH = 0.08F;

    public static final double MIN_HALF = 320.0D, MAX_HALF = 2400.0D;

    private BattleHologramR66() {}

    /** Ground shown on the hologram: centre, half extents (east-west, north-south), and the GeoFront floor. */
    public record Frame(double x, double z, double halfX, double halfZ, boolean underground, double floor) {}

    /** The primary Angel with everything on its level within reach; Tokyo-3 when there is no Angel. */
    public static Frame frame(List<Contact> contacts)
    {
        Contact primary = BattleBroadcastR66.primary(contacts);
        if (primary == null)
        {
            double half = 560.0D;
            return new Frame(BattleMapViewR66.DEFAULT_X, BattleMapViewR66.DEFAULT_Z, half, half * ASPECT, false, 0.0D);
        }
        boolean under = primary.underground();
        double minX = primary.x(), maxX = minX, minZ = primary.z(), maxZ = minZ;
        for (Contact c : contacts)
        {
            if (c.underground() != under || BattleBroadcastR66.horizontal(c.x() - primary.x(), c.z() - primary.z())
                    > BattleMapViewR66.FRAME_REACH) continue;
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z());
        }
        double need = Math.max((maxX - minX) * 0.5D, (maxZ - minZ) * 0.5D / ASPECT);
        double half = Math.max(MIN_HALF, Math.min(MAX_HALF, need * 1.25D + 140.0D));
        return new Frame((minX + maxX) * 0.5D, (minZ + maxZ) * 0.5D, half, half * ASPECT, under, under ? primary.y() : 0);
    }

    /** The static hologram is rebuilt only when the wanted ground has moved well away from the built one. */
    public static boolean needsRebuild(Frame built, Frame wanted)
    {
        if (built == null || built.underground() != wanted.underground()) return true;
        double ratio = wanted.halfX() / built.halfX();
        return Math.abs(wanted.x() - built.x()) > built.halfX() * 0.15D
                || Math.abs(wanted.z() - built.z()) > built.halfZ() * 0.15D
                || ratio > 1.25D || ratio < 0.8D
                || built.underground() && Math.abs(wanted.floor() - built.floor()) > 8.0D;
    }

    /** World to hologram-local, fixed for one built frame. */
    public record Mapping(Frame frame, double scale, double base, double exaggeration)
    {
        public double u(double x)
        {
            return (x - this.frame.x()) * this.scale;
        }

        public double v(double z)
        {
            return (this.frame.z() + this.frame.halfZ() - z) * this.scale;
        }

        public double h(double y)
        {
            return Math.max(0.0D, (y - this.base) * this.scale * this.exaggeration);
        }

        public boolean inside(double x, double z)
        {
            return Math.abs(x - this.frame.x()) <= this.frame.halfX() && Math.abs(z - this.frame.z()) <= this.frame.halfZ();
        }
    }

    /** A growing list of line segments in hologram-local coordinates, each with a colour (ABGR) and width. */
    public static final class Lines
    {
        public float[] points = new float[6 * 1024];
        public int[] colours = new int[1024];
        public float[] widths = new float[1024];
        public int count;

        public void add(double u0, double v0, double h0, double u1, double v1, double h1, int colour, float width)
        {
            if (this.count == this.colours.length)
            {
                this.points = java.util.Arrays.copyOf(this.points, this.points.length * 2);
                this.colours = java.util.Arrays.copyOf(this.colours, this.colours.length * 2);
                this.widths = java.util.Arrays.copyOf(this.widths, this.widths.length * 2);
            }
            int at = this.count * 6;
            this.points[at] = (float) u0;
            this.points[at + 1] = (float) v0;
            this.points[at + 2] = (float) h0;
            this.points[at + 3] = (float) u1;
            this.points[at + 4] = (float) v1;
            this.points[at + 5] = (float) h1;
            this.colours[this.count] = colour;
            this.widths[this.count] = width;
            this.count++;
        }
    }

    /** The static part and the mapping its markers must use. */
    public record Built(Mapping mapping, Lines lines, double relief) {}

    /** Terrain mesh, contours, sector grid and lattice for a frame. */
    public static Built build(Frame frame, BattleMapViewR66.Terrain terrain)
    {
        int nu = CELLS_U, nv = CELLS_V;
        double[] heights = new double[(nu + 1) * (nv + 1)];
        boolean[] water = new boolean[heights.length];
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int j = 0; j <= nv; j++)
        {
            for (int i = 0; i <= nu; i++)
            {
                int at = j * (nu + 1) + i;
                double x = frame.x() - frame.halfX() + 2 * frame.halfX() * i / nu;
                double z = frame.z() + frame.halfZ() - 2 * frame.halfZ() * j / nv;
                double h = frame.underground() ? frame.floor() : terrain.height(x, z);
                heights[at] = h;
                water[at] = !frame.underground() && terrain.water(x, z);
                if (!Double.isNaN(h))
                {
                    min = Math.min(min, h);
                    max = Math.max(max, h);
                }
            }
        }
        if (min > max) min = max = frame.underground() ? frame.floor() : 80.0D;
        for (int i = 0; i < heights.length; i++) if (Double.isNaN(heights[i])) heights[i] = min;
        double scale = WIDTH / (2 * frame.halfX());
        double span = max - min;
        double exaggeration = BattleMapViewR66.exaggeration(frame.halfX(), span);
        if (span * scale * exaggeration > RELIEF) exaggeration = RELIEF / (span * scale);
        Mapping m = new Mapping(frame, scale, min, exaggeration);
        double relief = span * scale * exaggeration;
        Lines lines = new Lines();
        double du = WIDTH / nu, dv = LENGTH / nv;
        // Terrain mesh: brighter on high ground, teal over water.
        for (int j = 0; j <= nv; j++)
        {
            for (int i = 0; i <= nu; i++)
            {
                int at = j * (nu + 1) + i;
                double u = -WIDTH / 2 + i * du, v = j * dv, h = m.h(heights[at]);
                if (i < nu) mesh(lines, m, heights, water, at, at + 1, u, v, h, u + du, v, relief);
                if (j < nv) mesh(lines, m, heights, water, at, at + nu + 1, u, v, h, u, v + dv, relief);
            }
        }
        contours(lines, m, heights, nu, nv, span);
        grid(lines, m, terrain, frame);
        lattice(lines, m, frame, relief);
        return new Built(m, lines, relief);
    }

    private static void mesh(Lines lines, Mapping m, double[] heights, boolean[] water, int a, int b,
                             double u0, double v0, double h0, double u1, double v1, double relief)
    {
        double h1 = m.h(heights[b]);
        boolean wet = water[a] && water[b];
        double lift = relief <= 0.01D ? 0.0D : Math.min(1.0D, (h0 + h1) * 0.5D / relief);
        int colour = wet ? MonitorRasterR66.dim(BattleMapViewR66.WATER, 0.85D)
                : MonitorRasterR66.dim(BattleMapViewR66.ORANGE, 0.45D + 0.45D * lift);
        lines.add(u0, v0, h0, u1, v1, h1, colour, MESH_WIDTH);
    }

    private static void contours(Lines lines, Mapping m, double[] heights, int nu, int nv, double span)
    {
        if (span < 4 || m.frame().underground()) return;
        int interval = BattleMapViewR66.contourInterval(span);
        double du = WIDTH / nu, dv = LENGTH / nv;
        double lo = m.base(), hi = m.base() + span;
        for (double level = Math.ceil(lo / interval) * interval; level <= hi; level += interval)
        {
            boolean index = Math.round(level / interval) % 5 == 0;
            int colour = index ? BattleMapViewR66.INDEX_CONTOUR : BattleMapViewR66.CONTOUR;
            float width = index ? CONTOUR_WIDTH * 1.3F : CONTOUR_WIDTH;
            double h = m.h(level) + 0.02D;
            double[] e = new double[8];
            for (int j = 0; j < nv; j++)
            {
                for (int i = 0; i < nu; i++)
                {
                    double h00 = heights[j * (nu + 1) + i], h10 = heights[j * (nu + 1) + i + 1];
                    double h01 = heights[(j + 1) * (nu + 1) + i], h11 = heights[(j + 1) * (nu + 1) + i + 1];
                    double u = -WIDTH / 2 + i * du, v = j * dv;
                    int found = 0;
                    found = cross(e, found, h00, h10, level, u, v, u + du, v);
                    found = cross(e, found, h10, h11, level, u + du, v, u + du, v + dv);
                    found = cross(e, found, h11, h01, level, u + du, v + dv, u, v + dv);
                    found = cross(e, found, h01, h00, level, u, v + dv, u, v);
                    for (int k = 0; k + 1 < found; k += 2)
                        lines.add(e[2 * k], e[2 * k + 1], h, e[2 * k + 2], e[2 * k + 3], h, colour, width);
                }
            }
        }
    }

    private static int cross(double[] out, int found, double ha, double hb, double level,
                             double ua, double va, double ub, double vb)
    {
        if (found >= 4 || (ha < level) == (hb < level) || ha == hb) return found;
        double t = (level - ha) / (hb - ha);
        out[2 * found] = ua + (ub - ua) * t;
        out[2 * found + 1] = va + (vb - va) * t;
        return found + 1;
    }

    /** Yellow sector grid laid on the ground, every 64 to 1024 blocks. */
    private static void grid(Lines lines, Mapping m, BattleMapViewR66.Terrain terrain, Frame frame)
    {
        int spacing = BattleMapViewR66.gridSpacing(frame.halfX());
        int samples = 48;
        for (int axis = 0; axis < 2; axis++)
        {
            double from = axis == 0 ? frame.x() - frame.halfX() : frame.z() - frame.halfZ();
            double to = axis == 0 ? frame.x() + frame.halfX() : frame.z() + frame.halfZ();
            for (double line = Math.ceil(from / spacing) * spacing; line <= to; line += spacing)
            {
                double pu = 0, pv = 0, ph = 0;
                for (int s = 0; s <= samples; s++)
                {
                    double t = (double) s / samples;
                    double x = axis == 0 ? line : frame.x() - frame.halfX() + 2 * frame.halfX() * t;
                    double z = axis == 0 ? frame.z() - frame.halfZ() + 2 * frame.halfZ() * t : line;
                    double g = ground(m, terrain, x, z);
                    double u = m.u(x), v = m.v(z), h = m.h(g) + 0.04D;
                    if (s > 0) lines.add(pu, pv, ph, u, v, h, MonitorRasterR66.dim(BattleMapViewR66.YELLOW, 0.9D), GRID_WIDTH);
                    pu = u;
                    pv = v;
                    ph = h;
                }
            }
        }
    }

    /** White lattice: the ground plate's outline, corner posts, a dashed roof and ticks at each grid line. */
    private static void lattice(Lines lines, Mapping m, Frame frame, double relief)
    {
        int white = BattleMapViewR66.WHITE;
        double w = WIDTH / 2, roof = relief + 0.6D;
        double[][] corners = {{-w, 0}, {w, 0}, {w, LENGTH}, {-w, LENGTH}};
        for (int k = 0; k < 4; k++)
        {
            double[] a = corners[k], b = corners[(k + 1) % 4];
            lines.add(a[0], a[1], 0, b[0], b[1], 0, white, LATTICE_WIDTH);
            lines.add(a[0], a[1], 0, a[0], a[1], roof, white, LATTICE_WIDTH);
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            int dashes = (int) Math.floor(length / 0.9D);
            for (int d = 0; d < dashes; d += 2)
            {
                double t0 = d / (double) dashes, t1 = (d + 1) / (double) dashes;
                lines.add(a[0] + (b[0] - a[0]) * t0, a[1] + (b[1] - a[1]) * t0, roof,
                        a[0] + (b[0] - a[0]) * t1, a[1] + (b[1] - a[1]) * t1, roof,
                        MonitorRasterR66.dim(white, 0.55D), LATTICE_WIDTH * 0.8F);
            }
        }
        int spacing = BattleMapViewR66.gridSpacing(frame.halfX());
        for (double x = Math.ceil((frame.x() - frame.halfX()) / spacing) * spacing; x <= frame.x() + frame.halfX(); x += spacing)
        {
            double u = m.u(x);
            lines.add(u, 0, 0, u, -0.35D, 0, white, LATTICE_WIDTH);
            lines.add(u, LENGTH, 0, u, LENGTH + 0.35D, 0, white, LATTICE_WIDTH);
        }
        for (double z = Math.ceil((frame.z() - frame.halfZ()) / spacing) * spacing; z <= frame.z() + frame.halfZ(); z += spacing)
        {
            double v = m.v(z);
            lines.add(-w, v, 0, -w - 0.35D, v, 0, white, LATTICE_WIDTH);
            lines.add(w, v, 0, w + 0.35D, v, 0, white, LATTICE_WIDTH);
        }
    }

    static double ground(Mapping m, BattleMapViewR66.Terrain terrain, double x, double z)
    {
        if (m.frame().underground()) return m.frame().floor();
        double h = terrain.height(x, z);
        return Double.isNaN(h) ? m.base() : h;
    }

    /** One contact's place on the hologram: where its ground is, where its marker floats, where its label goes. */
    public record Mark(Contact contact, double u, double v, double ground, double body) {}

    /** The marker position of a contact, or null when it is off the built ground or on the other level. */
    public static Mark mark(Mapping m, BattleMapViewR66.Terrain terrain, Contact c)
    {
        if (c.underground() != m.frame().underground() || !m.inside(c.x(), c.z())) return null;
        double g = m.h(ground(m, terrain, c.x(), c.z()));
        double body = Math.max(g, m.h(c.centreY())) + 0.7D;
        return new Mark(c, m.u(c.x()), m.v(c.z()), g, body);
    }

    /**
     * Markers for this frame: an octahedron for an Angel (pulsing ring on its ground, range rings at 100 and 200
     * blocks), a tetrahedron in its colour for a Unit, each with a dashed drop line to the ground.
     */
    public static Lines markers(Mapping m, BattleMapViewR66.Terrain terrain, List<Contact> contacts, double seconds)
    {
        Lines lines = new Lines();
        Contact primary = BattleBroadcastR66.primary(contacts);
        double pulse = 0.5D + 0.5D * Math.sin(seconds * Math.PI * 2 / 1.2D);
        for (Contact c : contacts)
        {
            Mark mark = mark(m, terrain, c);
            if (mark == null) continue;
            boolean angel = c.kind() == BattleBroadcastR66.KIND_ANGEL;
            int colour = angel ? BattleMapViewR66.RED : BattleMapViewR66.UNIT[Math.floorMod(c.index(), BattleMapViewR66.UNIT.length)];
            double u = mark.u(), v = mark.v(), g = mark.ground() + 0.03D, b = mark.body();
            for (double h = g; h < b - 0.15D; h += 0.3D)
                lines.add(u, v, h, u, v, Math.min(b - 0.1D, h + 0.15D), MonitorRasterR66.dim(colour, 0.8D), 0.04F);
            if (angel)
            {
                double size = 0.8D + (c == primary ? 0.12D * pulse : 0);
                octahedron(lines, u, v, b, size, colour);
                ring(lines, u, v, g, 0.3D + 0.3D * pulse, MonitorRasterR66.dim(colour, 0.5D + 0.5D * pulse), 24);
                if (c == primary)
                {
                    for (double radius : new double[] {100, 200})
                    {
                        if (radius > m.frame().halfX() * 0.9D) break;
                        drapedRing(lines, m, terrain, c.x(), c.z(), radius, MonitorRasterR66.dim(colour, 0.45D));
                    }
                }
            }
            else
            {
                tetrahedron(lines, u, v, b, 0.6D, colour);
                ring(lines, u, v, g, 0.22D, MonitorRasterR66.dim(colour, 0.7D), 16);
            }
        }
        return lines;
    }

    private static void octahedron(Lines lines, double u, double v, double h, double s, int colour)
    {
        double[][] p = {{u + s, v, h}, {u - s, v, h}, {u, v + s, h}, {u, v - s, h}, {u, v, h + s * 1.4D}, {u, v, h - s * 1.4D}};
        int[][] edges = {{0, 2}, {2, 1}, {1, 3}, {3, 0}, {4, 0}, {4, 1}, {4, 2}, {4, 3}, {5, 0}, {5, 1}, {5, 2}, {5, 3}};
        for (int[] e : edges)
            lines.add(p[e[0]][0], p[e[0]][1], p[e[0]][2], p[e[1]][0], p[e[1]][1], p[e[1]][2], colour, 0.07F);
    }

    private static void tetrahedron(Lines lines, double u, double v, double h, double s, int colour)
    {
        double[][] p = {{u, v, h + s * 1.3D}, {u + s, v - s * 0.58D, h - s * 0.4D}, {u - s, v - s * 0.58D, h - s * 0.4D},
                {u, v + s * 1.15D, h - s * 0.4D}};
        int[][] edges = {{0, 1}, {0, 2}, {0, 3}, {1, 2}, {2, 3}, {3, 1}};
        for (int[] e : edges)
            lines.add(p[e[0]][0], p[e[0]][1], p[e[0]][2], p[e[1]][0], p[e[1]][1], p[e[1]][2], colour, 0.07F);
    }

    private static void ring(Lines lines, double u, double v, double h, double radius, int colour, int segments)
    {
        for (int s = 0; s < segments; s++)
        {
            double a0 = s * Math.PI * 2 / segments, a1 = (s + 1) * Math.PI * 2 / segments;
            lines.add(u + Math.cos(a0) * radius, v + Math.sin(a0) * radius, h,
                    u + Math.cos(a1) * radius, v + Math.sin(a1) * radius, h, colour, 0.05F);
        }
    }

    private static void drapedRing(Lines lines, Mapping m, BattleMapViewR66.Terrain terrain, double x, double z,
                                   double radius, int colour)
    {
        int segments = 48;
        for (int s = 0; s < segments; s += 2)
        {
            double a0 = s * Math.PI * 2 / segments, a1 = (s + 1) * Math.PI * 2 / segments;
            double x0 = x + Math.cos(a0) * radius, z0 = z + Math.sin(a0) * radius;
            double x1 = x + Math.cos(a1) * radius, z1 = z + Math.sin(a1) * radius;
            if (!m.inside(x0, z0) || !m.inside(x1, z1)) continue;
            lines.add(m.u(x0), m.v(z0), m.h(ground(m, terrain, x0, z0)) + 0.06D,
                    m.u(x1), m.v(z1), m.h(ground(m, terrain, x1, z1)) + 0.06D, colour, 0.05F);
        }
    }

    /** The colour a contact is drawn in (ABGR). */
    public static int colour(Contact c)
    {
        return c.kind() == BattleBroadcastR66.KIND_ANGEL ? BattleMapViewR66.RED
                : BattleMapViewR66.UNIT[Math.floorMod(c.index(), BattleMapViewR66.UNIT.length)];
    }

    /** The label floating over a marker. */
    public static String label(Contact c)
    {
        return c.name() + " " + BattleMapViewR66.percent(c.health());
    }

    /**
     * One caption line: panel (0 left, 1 right), row, text, colour (ABGR) and size (1 for a normal line). Row
     * {@code r} of a panel starts {@link #rowTop} font pixels down.
     */
    public record Caption(int column, int row, String text, int colour, float size) {}

    /** An Angel in two short lines: name and health; then what else it reports, and where it is when off the hologram. */
    static List<String> angelLines(Contact c, boolean shown)
    {
        StringBuilder line = new StringBuilder();
        for (String part : c.status().split("  "))
        {
            if (part.isEmpty() || part.startsWith("HP")) continue;
            line.append(' ').append(part);
        }
        if (!shown) line.append(c.underground() ? " GEOFRONT" : " OFF MAP");
        String first = c.name() + " " + BattleMapViewR66.percent(c.health());
        return line.isEmpty() ? List.of(first) : List.of(first, line.toString());
    }

    /**
     * A Unit in two short lines, so the right panel ends before the launch-route screen that stands in front of the
     * hall's right side (CommandRoomR66): name, health and internal power time; then its state and, when it is not on
     * the hologram, where it is.
     */
    static List<String> unitLines(Contact c, boolean shown)
    {
        String[] parts = c.status().split("  ");
        StringBuilder first = new StringBuilder(c.name()).append(' ').append(BattleMapViewR66.percent(c.health()));
        StringBuilder second = new StringBuilder();
        for (int i = 0; i < parts.length; i++)
        {
            String part = parts[i];
            if (part.isEmpty() || part.startsWith("HP")) continue;
            if (part.startsWith("INT ")) first.append(' ').append(part.substring(4));
            else second.append(' ').append(part);
        }
        if (!shown) second.append(c.underground() ? " GEOFRONT" : " OFF MAP");
        return List.of(first.toString(), second.toString());
    }

    /** Font pixels from a panel's top to row {@code row}: the title is half again as tall as a line. */
    public static float rowTop(int row)
    {
        return row == 0 ? 0 : 15 + (row - 1) * 10;
    }

    /**
     * The two caption panels. Left: title, pattern, two Angels and their states, then where the hologram is and the
     * broadcast's state. Right: each Unit in two lines (unitLines), from the second row down.
     */
    public static List<Caption> captions(Mapping m, BattleMapViewR66.Terrain terrain, List<Contact> contacts,
                                         String broadcast)
    {
        List<Caption> rows = new java.util.ArrayList<>();
        Contact primary = BattleBroadcastR66.primary(contacts);
        rows.add(new Caption(0, 0, "TACTICAL MAP", BattleMapViewR66.AMBER, 1.5F));
        rows.add(new Caption(0, 1, primary == null ? "NO PATTERN" : "PATTERN BLUE",
                primary == null ? BattleMapViewR66.DIM : BattleMapViewR66.RED, 1));
        List<Contact> sorted = new java.util.ArrayList<>(contacts);
        sorted.sort((a, b) -> a.kind() != b.kind() ? Integer.compare(a.kind(), b.kind()) : Integer.compare(a.index(), b.index()));
        int left = 2, right = 1;
        for (Contact c : sorted)
        {
            boolean shown = mark(m, terrain, c) != null;
            if (c.kind() == BattleBroadcastR66.KIND_ANGEL)
            {
                if (left > 4) continue;
                for (String text : angelLines(c, shown)) rows.add(new Caption(0, left++, BattleMapViewR66.clip(text, CAPTION_COLUMNS), colour(c), 1));
            }
            else if (right < 6)
            {
                for (String text : unitLines(c, shown))
                    rows.add(new Caption(1, right++, BattleMapViewR66.clip(text, UNIT_COLUMNS), colour(c), 1));
            }
        }
        Frame f = m.frame();
        String at = String.format(java.util.Locale.ROOT, "X%+d Z%+d", Math.round(f.x()), Math.round(f.z()));
        String place = (f.underground() ? "GEOFRONT " : "TOKYO-3 ") + at;
        rows.add(new Caption(0, Math.max(left, 3) + 1, place.length() <= CAPTION_COLUMNS ? place : at, BattleMapViewR66.DIM, 1));
        if (broadcast != null)
            rows.add(new Caption(0, Math.max(left, 3) + 2, broadcast,
                    broadcast.startsWith("LIVE") ? BattleMapViewR66.RED : BattleMapViewR66.DIM, 1));
        return rows;
    }

    /** Hologram-local to the S20 frame (add the headquarters offset for the world). */
    public static double[] room(double u, double v, double h)
    {
        double s = Math.sin(Math.toRadians(TILT)), c = Math.cos(Math.toRadians(TILT));
        // u runs to the operators' right: they face +Z, so their right is -X.
        return new double[] {NEAR_X - u, NEAR_Y + v * s + h * c, NEAR_Z + v * c - h * s};
    }

    /** The hologram's axes in the room: u, v and the plane normal h. */
    public static double[][] axes()
    {
        double s = Math.sin(Math.toRadians(TILT)), c = Math.cos(Math.toRadians(TILT));
        return new double[][] {{-1, 0, 0}, {0, s, c}, {0, c, -s}};
    }
}
