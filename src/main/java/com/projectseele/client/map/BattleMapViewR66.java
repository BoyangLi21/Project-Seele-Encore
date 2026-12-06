package com.projectseele.client.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleBroadcastR66.Contact;

/**
 * The NERV command room's wireframe battle map (R66, episode 1): the ground round the battle as an orange
 * wireframe with contour lines, a yellow sector grid laid over it, a white lattice round the surveyed block, and the
 * Angel and every Unit marked with their names and state.
 *
 * <p>Pure: the frame, the projections and the painting take plain data, so the screen layout can be checked
 * without a game. Two views: {@link #OBLIQUE} looks down on the terrain from the south at an angle, for the main
 * screen; {@link #PLAN} looks straight down, for a screen whose live broadcast is lost.</p>
 */
public final class BattleMapViewR66
{
    public static final int OBLIQUE = 0, PLAN = 1;
    /** Tokyo-3 when no Angel is reported. */
    public static final double DEFAULT_X = 30.0D, DEFAULT_Z = 220.0D, DEFAULT_RADIUS = 720.0D;
    public static final double MIN_RADIUS = 320.0D, MAX_RADIUS = 2400.0D;
    /**
     * Contacts farther than this from the primary Angel do not stretch the frame; they are listed instead. Reaches
     * from Ramiel over the city to the guns on Yashima (2,100 blocks), so that operation fits one map.
     */
    static final double FRAME_REACH = 2600.0D;

    public static final int BACK = MonitorRasterR66.abgr(4, 6, 9);
    public static final int SCAN = MonitorRasterR66.abgr(8, 10, 13);
    public static final int ORANGE = MonitorRasterR66.abgr(255, 128, 22);
    public static final int CONTOUR = MonitorRasterR66.abgr(255, 172, 60);
    public static final int INDEX_CONTOUR = MonitorRasterR66.abgr(255, 214, 128);
    public static final int YELLOW = MonitorRasterR66.abgr(255, 228, 60);
    public static final int WHITE = MonitorRasterR66.abgr(228, 234, 238);
    public static final int WATER = MonitorRasterR66.abgr(40, 150, 172);
    public static final int RED = MonitorRasterR66.abgr(255, 46, 38);
    public static final int AMBER = MonitorRasterR66.abgr(246, 160, 32);
    public static final int DIM = MonitorRasterR66.abgr(120, 82, 40);
    public static final int PLATE = MonitorRasterR66.abgr(6, 8, 10);
    static final int[] UNIT = {MonitorRasterR66.abgr(255, 160, 52), MonitorRasterR66.abgr(176, 92, 255),
            MonitorRasterR66.abgr(255, 76, 92)};

    private BattleMapViewR66() {}

    /** The square of ground on the map: centre, half side, and whether it is the GeoFront floor. */
    public record Frame(double x, double z, double radius, boolean underground, double floor) {}

    public interface Terrain
    {
        /** NaN where unknown. */
        double height(double x, double z);

        boolean water(double x, double z);
    }

    /** What the map's caption says beyond the contacts. */
    public record Caption(boolean fallback, String broadcast) {}

    /** Frames the primary Angel with every contact on its level within reach; Tokyo-3 when there is none. */
    public static Frame frame(List<Contact> contacts)
    {
        Contact primary = BattleBroadcastR66.primary(contacts);
        if (primary == null) return new Frame(DEFAULT_X, DEFAULT_Z, DEFAULT_RADIUS, false, 0.0D);
        boolean under = primary.underground();
        double minX = primary.x(), maxX = primary.x(), minZ = primary.z(), maxZ = primary.z();
        for (Contact c : contacts)
        {
            if (c.underground() != under
                    || BattleBroadcastR66.horizontal(c.x() - primary.x(), c.z() - primary.z()) > FRAME_REACH) continue;
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z());
        }
        double half = Math.max(maxX - minX, maxZ - minZ) * 0.5D;
        double radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, half * 1.25D + 140.0D));
        return new Frame((minX + maxX) * 0.5D, (minZ + maxZ) * 0.5D, radius, under, under ? primary.y() : 0.0D);
    }

    /** One easing step from the shown frame toward the wanted one; a change of level cuts. */
    public static Frame ease(Frame shown, Frame wanted, double k)
    {
        if (shown == null || shown.underground() != wanted.underground() || k >= 1) return wanted;
        double f = Math.max(0, k);
        double radius = Math.exp(Math.log(shown.radius()) + (Math.log(wanted.radius()) - Math.log(shown.radius())) * f);
        return new Frame(shown.x() + (wanted.x() - shown.x()) * f, shown.z() + (wanted.z() - shown.z()) * f, radius,
                wanted.underground(), shown.floor() + (wanted.floor() - shown.floor()) * f);
    }

    /** World to raster. {@code out} receives x, y and a depth from 0 (near) to 1 (far). */
    public interface Projector
    {
        boolean project(double x, double y, double z, double[] out);
    }

    /** A perspective camera south of the frame, looking north and down at {@code elevation} degrees. */
    public static final class Oblique implements Projector
    {
        private final double cx, cz, base, exaggeration, sin, cos, distance;
        private double scale, offsetX, offsetY, nearDepth, farDepth;

        public Oblique(Frame frame, double base, double top, double exaggeration, double elevation,
                       int left, int topEdge, int right, int bottom)
        {
            this.cx = frame.x();
            this.cz = frame.z();
            this.base = base;
            this.exaggeration = exaggeration;
            this.sin = Math.sin(Math.toRadians(elevation));
            this.cos = Math.cos(Math.toRadians(elevation));
            this.distance = frame.radius() * 2.6D;
            double r = frame.radius(), lift = Math.max(0, (top - base) * exaggeration);
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            this.nearDepth = Double.MAX_VALUE;
            this.farDepth = -Double.MAX_VALUE;
            for (int corner = 0; corner < 8; corner++)
            {
                double lx = (corner & 1) == 0 ? -r : r, lz = (corner & 2) == 0 ? -r : r, ly = (corner & 4) == 0 ? 0 : lift;
                double[] n = normalised(lx, ly, lz);
                minX = Math.min(minX, n[0]);
                maxX = Math.max(maxX, n[0]);
                minY = Math.min(minY, n[1]);
                maxY = Math.max(maxY, n[1]);
                this.nearDepth = Math.min(this.nearDepth, n[2]);
                this.farDepth = Math.max(this.farDepth, n[2]);
            }
            double w = right - left, h = bottom - topEdge;
            this.scale = Math.min(w / (maxX - minX), h / (maxY - minY));
            this.offsetX = left + (w - this.scale * (maxX - minX)) * 0.5D - minX * this.scale;
            this.offsetY = topEdge + (h - this.scale * (maxY - minY)) * 0.5D + maxY * this.scale;
        }

        private double[] normalised(double lx, double ly, double lz)
        {
            double vx = lx, vy = ly - this.distance * this.sin, vz = lz - this.distance * this.cos;
            double up = this.cos * vy - this.sin * vz, forward = -this.sin * vy - this.cos * vz;
            return new double[] {vx / forward, up / forward, forward};
        }

        @Override
        public boolean project(double x, double y, double z, double[] out)
        {
            double[] n = normalised(x - this.cx, (y - this.base) * this.exaggeration, z - this.cz);
            if (n[2] <= this.distance * 0.05D) return false;
            out[0] = this.offsetX + n[0] * this.scale;
            out[1] = this.offsetY - n[1] * this.scale;
            out[2] = Math.max(0, Math.min(1, (n[2] - this.nearDepth) / Math.max(1e-6, this.farDepth - this.nearDepth)));
            return true;
        }
    }

    /** Straight down, north up. */
    public static final class Plan implements Projector
    {
        private final double cx, cz, scale, centreX, centreY;

        public Plan(Frame frame, int left, int top, int right, int bottom)
        {
            this.cx = frame.x();
            this.cz = frame.z();
            this.scale = Math.min(right - left, bottom - top) / (2.0D * frame.radius());
            this.centreX = (left + right) * 0.5D;
            this.centreY = (top + bottom) * 0.5D;
        }

        @Override
        public boolean project(double x, double y, double z, double[] out)
        {
            out[0] = this.centreX + (x - this.cx) * this.scale;
            out[1] = this.centreY + (z - this.cz) * this.scale;
            out[2] = 0;
            return true;
        }
    }

    /** Heights of the frame on an n x n grid of cells (n + 1 samples a side); NaN where unknown. */
    static double[] sample(Frame frame, Terrain terrain, int n, boolean[] water)
    {
        double[] heights = new double[(n + 1) * (n + 1)];
        double step = 2 * frame.radius() / n;
        for (int j = 0; j <= n; j++)
        {
            for (int i = 0; i <= n; i++)
            {
                double x = frame.x() - frame.radius() + i * step, z = frame.z() - frame.radius() + j * step;
                int at = j * (n + 1) + i;
                if (frame.underground())
                {
                    heights[at] = frame.floor();
                    continue;
                }
                heights[at] = terrain.height(x, z);
                water[at] = terrain.water(x, z);
            }
        }
        return heights;
    }

    /** Contour interval: the smallest of the usual steps that keeps the relief within ten lines. */
    static int contourInterval(double span)
    {
        for (int step : new int[] {5, 10, 20, 25, 50, 100})
        {
            if (span / step <= 10.0D) return step;
        }
        return 200;
    }

    /** Sector grid spacing: four to nine lines across the frame. */
    static int gridSpacing(double radius)
    {
        for (int step : new int[] {64, 128, 256, 512, 1024})
        {
            if (2 * radius / step <= 9.0D) return step;
        }
        return 2048;
    }

    /** Relief stretched so a flat city still reads as ground and a mountain does not fill the screen. */
    static double exaggeration(double radius, double span)
    {
        return Math.max(1.0D, Math.min(3.0D, radius * 0.3D / Math.max(1.0D, span)));
    }

    /** Paints a whole map into the raster. {@code millis} drives the marker pulse only. */
    public static void paint(MonitorRasterR66 r, int style, Frame frame, Terrain terrain, List<Contact> contacts,
                             Caption caption, long millis)
    {
        r.fill(BACK);
        for (int y = 0; y < r.height; y += 3) r.fillRect(0, y, r.width, 1, SCAN);
        boolean oblique = style == OBLIQUE;
        int n = oblique ? 44 : 56;
        boolean[] water = new boolean[(n + 1) * (n + 1)];
        double[] heights = sample(frame, terrain, n, water);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE, sum = 0;
        int known = 0;
        for (double h : heights)
        {
            if (Double.isNaN(h)) continue;
            min = Math.min(min, h);
            max = Math.max(max, h);
            sum += h;
            known++;
        }
        double base = known == 0 ? (frame.underground() ? frame.floor() : 80.0D) : sum / known;
        if (known == 0)
        {
            min = max = base;
        }
        // Unknown ground (beyond the survey) is drawn as a flat lattice at the mean.
        for (int i = 0; i < heights.length; i++) if (Double.isNaN(heights[i])) heights[i] = base;
        int headerBottom = oblique ? 72 : 34, footerTop = oblique ? r.height - 118 : r.height - 10;
        double exaggeration = exaggeration(frame.radius(), max - min);
        Projector p = oblique
                ? new Oblique(frame, min, max, exaggeration, 50.0D, 18, headerBottom + 6, r.width - 18, footerTop - 6)
                : new Plan(frame, 12, headerBottom + 4, r.width - 12, footerTop);
        double step = 2 * frame.radius() / n;
        drawMesh(r, p, frame, heights, water, n, step, oblique);
        drawContours(r, p, frame, heights, n, step, max - min, oblique);
        drawGrid(r, p, frame, terrain, base, oblique);
        drawLattice(r, p, frame, min, max, oblique);
        List<Contact> listed = drawContacts(r, p, frame, terrain, base, contacts, millis);
        drawCaption(r, style, frame, contacts, listed, caption, headerBottom, footerTop);
    }

    private static double ground(Frame frame, Terrain terrain, double base, double x, double z)
    {
        if (frame.underground()) return frame.floor();
        double h = terrain.height(x, z);
        return Double.isNaN(h) ? base : h;
    }

    private static int cue(int colour, double depth, boolean oblique, double near, double far)
    {
        return oblique ? MonitorRasterR66.dim(colour, near + (far - near) * depth) : MonitorRasterR66.dim(colour, near);
    }

    private static void drawMesh(MonitorRasterR66 r, Projector p, Frame frame, double[] heights, boolean[] water,
                                 int n, double step, boolean oblique)
    {
        double[] a = new double[3], b = new double[3];
        double x0 = frame.x() - frame.radius(), z0 = frame.z() - frame.radius();
        for (int j = 0; j <= n; j++)
        {
            for (int i = 0; i <= n; i++)
            {
                int at = j * (n + 1) + i;
                if (!p.project(x0 + i * step, heights[at], z0 + j * step, a)) continue;
                for (int dir = 0; dir < 2; dir++)
                {
                    int ni = i + (dir == 0 ? 1 : 0), nj = j + (dir == 1 ? 1 : 0);
                    if (ni > n || nj > n) continue;
                    int other = nj * (n + 1) + ni;
                    if (!p.project(x0 + ni * step, heights[other], z0 + nj * step, b)) continue;
                    boolean wet = water[at] && water[other];
                    int colour = cue(wet ? WATER : ORANGE, (a[2] + b[2]) * 0.5D, oblique, oblique ? 0.92D : 0.30D, 0.30D);
                    r.line(a[0], a[1], b[0], b[1], colour);
                }
            }
        }
    }

    /** Marching squares over the sampled grid, each line at its own height. */
    private static void drawContours(MonitorRasterR66 r, Projector p, Frame frame, double[] heights, int n,
                                     double step, double span, boolean oblique)
    {
        if (frame.underground() || span < 4) return;
        int interval = contourInterval(span);
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double h : heights)
        {
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        double x0 = frame.x() - frame.radius(), z0 = frame.z() - frame.radius();
        double[] a = new double[3], b = new double[3];
        for (double level = Math.ceil(lo / interval) * interval; level <= hi; level += interval)
        {
            boolean index = Math.round(level / interval) % 5 == 0;
            int colour = index ? INDEX_CONTOUR : CONTOUR;
            for (int j = 0; j < n; j++)
            {
                for (int i = 0; i < n; i++)
                {
                    double h00 = heights[j * (n + 1) + i], h10 = heights[j * (n + 1) + i + 1];
                    double h01 = heights[(j + 1) * (n + 1) + i], h11 = heights[(j + 1) * (n + 1) + i + 1];
                    double[][] crossings = new double[4][];
                    int found = 0;
                    double cx = x0 + i * step, cz = z0 + j * step;
                    double[] e;
                    if ((e = cross(h00, h10, level, cx, cz, cx + step, cz)) != null) crossings[found++] = e;
                    if ((e = cross(h10, h11, level, cx + step, cz, cx + step, cz + step)) != null) crossings[found++] = e;
                    if ((e = cross(h11, h01, level, cx + step, cz + step, cx, cz + step)) != null) crossings[found++] = e;
                    if ((e = cross(h01, h00, level, cx, cz + step, cx, cz)) != null) crossings[found++] = e;
                    for (int k = 0; k + 1 < found; k += 2)
                    {
                        if (!p.project(crossings[k][0], level, crossings[k][1], a)
                                || !p.project(crossings[k + 1][0], level, crossings[k + 1][1], b)) continue;
                        r.line(a[0], a[1], b[0], b[1], cue(colour, (a[2] + b[2]) * 0.5D, oblique,
                                oblique ? 1.0D : 0.85D, 0.42D));
                    }
                }
            }
        }
    }

    private static double[] cross(double ha, double hb, double level, double xa, double za, double xb, double zb)
    {
        if ((ha < level) == (hb < level) || ha == hb) return null;
        double t = (level - ha) / (hb - ha);
        return new double[] {xa + (xb - xa) * t, za + (zb - za) * t};
    }

    /** The yellow sector grid, laid over the ground so it follows the hills. */
    private static void drawGrid(MonitorRasterR66 r, Projector p, Frame frame, Terrain terrain, double base,
                                 boolean oblique)
    {
        int spacing = gridSpacing(frame.radius());
        double lo = frame.x() - frame.radius(), hi = frame.x() + frame.radius();
        double loZ = frame.z() - frame.radius(), hiZ = frame.z() + frame.radius();
        double[] a = new double[3], b = new double[3];
        int samples = 32;
        for (int axis = 0; axis < 2; axis++)
        {
            double from = axis == 0 ? lo : loZ, to = axis == 0 ? hi : hiZ;
            for (double line = Math.ceil(from / spacing) * spacing; line <= to; line += spacing)
            {
                boolean prior = false;
                for (int s = 0; s <= samples; s++)
                {
                    double t = (axis == 0 ? loZ : lo) + (axis == 0 ? hiZ - loZ : hi - lo) * s / samples;
                    double x = axis == 0 ? line : t, z = axis == 0 ? t : line;
                    boolean ok = p.project(x, ground(frame, terrain, base, x, z) + 2, z, b);
                    if (ok && prior)
                    {
                        r.line(a[0], a[1], b[0], b[1], cue(YELLOW, (a[2] + b[2]) * 0.5D, oblique, 0.95D, 0.45D));
                    }
                    double[] swap = a;
                    a = b;
                    b = swap;
                    prior = ok;
                }
            }
        }
    }

    /** The white lattice: the surveyed block's floor outline, corner posts, a dashed roof, and the screen border. */
    private static void drawLattice(MonitorRasterR66 r, Projector p, Frame frame, double min, double max,
                                    boolean oblique)
    {
        double rr = frame.radius();
        double[][] corners = {{-rr, -rr}, {rr, -rr}, {rr, rr}, {-rr, rr}};
        double floor = frame.underground() ? frame.floor() : min, roof = Math.max(max, floor + 1) + (oblique ? 6 : 0);
        double[] a = new double[3], b = new double[3];
        for (int k = 0; k < 4; k++)
        {
            double[] c = corners[k], d = corners[(k + 1) % 4];
            if (p.project(frame.x() + c[0], floor, frame.z() + c[1], a)
                    && p.project(frame.x() + d[0], floor, frame.z() + d[1], b)) r.line(a[0], a[1], b[0], b[1], WHITE);
            if (!oblique) continue;
            if (p.project(frame.x() + c[0], roof, frame.z() + c[1], a)
                    && p.project(frame.x() + d[0], roof, frame.z() + d[1], b))
                r.dashedLine(a[0], a[1], b[0], b[1], MonitorRasterR66.dim(WHITE, 0.6D), 6, 5);
            if (p.project(frame.x() + c[0], floor, frame.z() + c[1], a)
                    && p.project(frame.x() + c[0], roof, frame.z() + c[1], b)) r.line(a[0], a[1], b[0], b[1], WHITE);
        }
        // Lattice ticks along the floor outline at every grid line.
        int spacing = gridSpacing(rr);
        for (double t = Math.ceil((frame.x() - rr) / spacing) * spacing; t <= frame.x() + rr; t += spacing)
        {
            for (double side : new double[] {-rr, rr})
            {
                if (oblique && p.project(t, floor, frame.z() + side, a) && p.project(t, floor + rr * 0.04D, frame.z() + side, b))
                    r.line(a[0], a[1], b[0], b[1], WHITE);
            }
        }
        r.rect(2, 2, r.width - 4, r.height - 4, MonitorRasterR66.dim(WHITE, 0.55D));
        int arm = Math.max(14, r.width / 18);
        int[][] brackets = {{4, 4, 1, 1}, {r.width - 5, 4, -1, 1}, {4, r.height - 5, 1, -1}, {r.width - 5, r.height - 5, -1, -1}};
        for (int[] q : brackets)
        {
            for (int w = 0; w < 2; w++)
            {
                r.line(q[0], q[1] + w * q[3], q[0] + arm * q[2], q[1] + w * q[3], WHITE);
                r.line(q[0] + w * q[2], q[1], q[0] + w * q[2], q[1] + arm * q[3], WHITE);
            }
        }
    }

    /** Marks every contact on the frame's level and returns the ones listed below the map instead. */
    private static List<Contact> drawContacts(MonitorRasterR66 r, Projector p, Frame frame, Terrain terrain,
                                              double base, List<Contact> contacts, long millis)
    {
        List<Contact> listed = new ArrayList<>();
        List<int[]> placed = new ArrayList<>();
        Contact primary = BattleBroadcastR66.primary(contacts);
        double[] g = new double[3], body = new double[3];
        double pulse = 0.5D + 0.5D * Math.sin(millis / 1000.0D * Math.PI * 2 / 1.2D);
        if (primary != null && primary.underground() == frame.underground())
        {
            for (double ring : new double[] {100, 200, 400})
            {
                if (ring > frame.radius() * 0.9D) break;
                drawRing(r, p, frame, terrain, base, primary.x(), primary.z(), ring, MonitorRasterR66.dim(RED, 0.45D));
            }
        }
        // Units first, so the Angel's marker and label sit on top.
        List<Contact> order = new ArrayList<>(contacts);
        order.sort((x, y) -> Integer.compare(y.kind(), x.kind()));
        for (Contact c : order)
        {
            boolean inside = Math.abs(c.x() - frame.x()) <= frame.radius() && Math.abs(c.z() - frame.z()) <= frame.radius();
            if (c.underground() != frame.underground() || !inside)
            {
                listed.add(c);
                continue;
            }
            double groundY = ground(frame, terrain, base, c.x(), c.z());
            if (!p.project(c.x(), groundY, c.z(), g) || !p.project(c.x(), Math.max(groundY, c.centreY()), c.z(), body))
            {
                listed.add(c);
                continue;
            }
            boolean angel = c.kind() == BattleBroadcastR66.KIND_ANGEL;
            int colour = angel ? RED : UNIT[Math.floorMod(c.index(), UNIT.length)];
            r.dashedLine(g[0], g[1], body[0], body[1], MonitorRasterR66.dim(colour, 0.8D), 3, 2);
            if (angel)
            {
                double ring = 6 + 5 * pulse;
                r.circle(g[0], g[1], ring, MonitorRasterR66.dim(RED, 0.5D + 0.5D * pulse));
                triangle(r, body[0], body[1], 10, true, RED);
                if (c == primary)
                {
                    bracket(r, body[0], body[1], 16, MonitorRasterR66.dim(WHITE, 0.6D + 0.4D * pulse));
                }
            }
            else
            {
                r.circle(g[0], g[1], 4, MonitorRasterR66.dim(colour, 0.7D));
                triangle(r, body[0], body[1], 8, false, colour);
                r.fillRect((int) body[0] - 1, (int) body[1] - 1, 3, 3, WHITE);
            }
            String text = c.name() + " " + percent(c.health());
            placeLabel(r, placed, (int) Math.round(body[0]), (int) Math.round(body[1]), text, colour);
        }
        return listed;
    }

    private static void drawRing(MonitorRasterR66 r, Projector p, Frame frame, Terrain terrain, double base,
                                 double x, double z, double radius, int colour)
    {
        double[] a = new double[3], b = new double[3];
        int segments = 48;
        boolean prior = false;
        for (int s = 0; s <= segments; s++)
        {
            double angle = s * Math.PI * 2 / segments;
            double px = x + Math.cos(angle) * radius, pz = z + Math.sin(angle) * radius;
            boolean ok = p.project(px, ground(frame, terrain, base, px, pz) + 2, pz, b);
            if (ok && prior && (s & 1) == 0) r.line(a[0], a[1], b[0], b[1], colour);
            double[] swap = a;
            a = b;
            b = swap;
            prior = ok;
        }
    }

    private static void triangle(MonitorRasterR66 r, double x, double y, double size, boolean down, int colour)
    {
        double s = down ? 1 : -1;
        double tipY = y + s * size * 0.5D, backY = y - s * size * 0.6D;
        for (int k = 0; k < 3; k++)
        {
            double inset = k * size * 0.18D;
            r.line(x, tipY - s * inset, x - size + inset * 1.6D, backY + s * inset * 0.5D, colour);
            r.line(x, tipY - s * inset, x + size - inset * 1.6D, backY + s * inset * 0.5D, colour);
            r.line(x - size + inset * 1.6D, backY + s * inset * 0.5D, x + size - inset * 1.6D, backY + s * inset * 0.5D,
                    colour);
        }
    }

    private static void bracket(MonitorRasterR66 r, double x, double y, double size, int colour)
    {
        double a = size * 0.45D;
        for (int sx = -1; sx <= 1; sx += 2)
        {
            for (int sy = -1; sy <= 1; sy += 2)
            {
                r.line(x + sx * size, y + sy * size, x + sx * (size - a), y + sy * size, colour);
                r.line(x + sx * size, y + sy * size, x + sx * size, y + sy * (size - a), colour);
            }
        }
    }

    /** Beside the marker, in the first of four places that does not cover an earlier label. */
    private static void placeLabel(MonitorRasterR66 r, List<int[]> placed, int x, int y, String text, int colour)
    {
        int scale = 2, w = MonitorRasterR66.textWidth(text, scale) + 2 * scale, h = 9 * scale;
        int[][] tries = {{14, -22}, {14, 6}, {-14 - w, -22}, {-14 - w, 6}};
        int[] chosen = null;
        for (int[] t : tries)
        {
            int[] box = {x + t[0], y + t[1], w, h};
            box[0] = Math.max(4, Math.min(r.width - 4 - w, box[0]));
            box[1] = Math.max(4, Math.min(r.height - 4 - h, box[1]));
            boolean clear = true;
            for (int[] o : placed)
            {
                if (box[0] < o[0] + o[2] && o[0] < box[0] + box[2] && box[1] < o[1] + o[3] && o[1] < box[1] + box[3])
                {
                    clear = false;
                    break;
                }
            }
            if (chosen == null || clear) chosen = box;
            if (clear) break;
        }
        placed.add(chosen);
        r.line(x, y, chosen[0] < x ? chosen[0] + w : chosen[0], chosen[1] + h / 2.0D, MonitorRasterR66.dim(colour, 0.6D));
        r.label(chosen[0] + scale, chosen[1] + scale, text, scale, colour, PLATE);
    }

    static String percent(float health)
    {
        if (!Float.isFinite(health)) return "--";
        return Math.round(Math.max(0, Math.min(1, health)) * 100) + "%";
    }

    private static void drawCaption(MonitorRasterR66 r, int style, Frame frame, List<Contact> contacts,
                                    List<Contact> listed, Caption caption, int headerBottom, int footerTop)
    {
        Contact primary = BattleBroadcastR66.primary(contacts);
        String pattern = primary == null ? "NO PATTERN - STANDBY" : "PATTERN BLUE  " + primary.name();
        int patternColour = primary == null ? DIM : RED;
        String place = frame.underground() ? "GEOFRONT" : "TOKYO-3 / HAKONE";
        if (style == OBLIQUE)
        {
            // A raster narrower than the main map's (the reserve hall's corner screen) takes a smaller title, and
            // its lines are cut to its width.
            boolean narrow = r.width < NARROW;
            int columns = columns(r.width);
            r.text(16, narrow ? 16 : 12, "MAGI TACTICAL MAP", narrow ? 2 : 3, AMBER);
            r.text(16, 44, clip(pattern, columns), 2, patternColour);
            r.fillRect(16, headerBottom - 4, r.width - 32, 2, MonitorRasterR66.dim(AMBER, 0.6D));
            r.fillRect(16, footerTop, r.width - 32, 2, MonitorRasterR66.dim(AMBER, 0.6D));
            int y = footerTop + 10, row = 0;
            String where = String.format(Locale.ROOT, "%s  X%+d Z%+d  %dM", place, Math.round(frame.x()),
                    Math.round(frame.z()), Math.round(frame.radius() * 2));
            r.text(16, y, clip(where, columns), 2, DIM);
            y += 18;
            List<Contact> rows = new ArrayList<>(contacts);
            rows.sort((a, b) -> a.kind() != b.kind() ? Integer.compare(a.kind(), b.kind()) : Integer.compare(a.index(), b.index()));
            for (Contact c : rows)
            {
                if (row >= 5) break;
                int colour = c.kind() == BattleBroadcastR66.KIND_ANGEL ? RED : UNIT[Math.floorMod(c.index(), UNIT.length)];
                String off = listed.contains(c) ? (c.underground() ? " [GEOFRONT]" : " [OFF MAP]") : "";
                r.text(16, y, clip(c.name() + "  " + c.status() + off, columns), 2, colour);
                y += 18;
                row++;
            }
            if (caption != null && caption.broadcast() != null)
            {
                String said = narrow ? clip(caption.broadcast(), (r.width - 16 - NARROW_TITLE_END - 12 + 2) / 12) : caption.broadcast();
                int w = MonitorRasterR66.textWidth(said, 2);
                r.text(r.width - 16 - w, 18, said, 2, caption.broadcast().startsWith("LIVE") ? RED : DIM);
            }
        }
        else
        {
            boolean lost = caption != null && caption.fallback();
            r.text(12, 10, lost ? "LIVE BROADCAST LOST" : "MAGI PLAN TRACK", 2, lost ? RED : AMBER);
            // The plan is the fallback for a lost broadcast: what it is tracking reads on the right, as large.
            String right = primary == null ? place : clip(primary.name() + "  " + percent(primary.health()), 22);
            r.text(r.width - 12 - MonitorRasterR66.textWidth(right, 2), 10, right, 2, primary == null ? AMBER : patternColour);
            int bar = scaleBar(frame.radius());
            double pixels = bar * Math.min(r.width - 24, footerTop - headerBottom - 4) / (2.0D * frame.radius());
            int y = footerTop - 12;
            r.fillRect(16, y, (int) pixels, 2, WHITE);
            r.fillRect(16, y - 4, 2, 6, WHITE);
            r.fillRect(16 + (int) pixels - 2, y - 4, 2, 6, WHITE);
            r.label(22 + (int) pixels, y - 6, bar + "M", 1, WHITE, PLATE);
        }
    }

    /**
     * The captions a news camera burns into its picture: a red LIVE tag and the camera's name top left, the local
     * time top right, the subject and its distance bottom left. Each sits on a dark plate over the picture.
     */
    public static void stampBroadcast(MonitorRasterR66 r, String camera, String subject, String clock)
    {
        int s = Math.max(1, r.width / 320), pad = 6 * s, plateH = 9 * s;
        int live = MonitorRasterR66.textWidth("LIVE", s) + 4 * s;
        r.fillRect(pad, pad, live, plateH, RED);
        r.text(pad + 2 * s, pad + s, "LIVE", s, WHITE);
        if (camera != null && !camera.isEmpty()) r.label(pad + live + 4 * s, pad + s, camera, s, WHITE, PLATE);
        if (clock != null && !clock.isEmpty())
            r.label(r.width - pad - MonitorRasterR66.textWidth(clock, s) - s, pad + s, clock, s, WHITE, PLATE);
        if (subject != null && !subject.isEmpty()) r.label(pad + s, r.height - pad - plateH + s, subject, s, AMBER, PLATE);
    }

    static int scaleBar(double radius)
    {
        int best = 100;
        for (int length : new int[] {100, 200, 500, 1000})
        {
            if (length <= radius * 0.5D) best = length;
        }
        return best;
    }

    /** Rasters narrower than this draw the oblique map's caption small (drawCaption). */
    public static final int NARROW = 480;
    /** Where a narrow raster's title ends, at x 16 in scale 2. */
    static final int NARROW_TITLE_END = 16 + 17 * 12 - 2;

    /** Characters of scale-2 text a caption line holds between margins of 16: 40 on the main map's 512. */
    static int columns(int width)
    {
        return Math.min(40, (width - 32 + 2) / 12);
    }

    static String clip(String text, int columns)
    {
        return text.length() <= columns ? text : text.substring(0, columns);
    }
}
