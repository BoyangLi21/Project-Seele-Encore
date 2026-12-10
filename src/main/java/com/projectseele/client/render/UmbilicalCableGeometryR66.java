package com.projectseele.client.render;

import com.projectseele.entity.UmbilicalTrailR66;

/**
 * R66 shape of one umbilical cable (UMBILICAL_AUDIT_R66 4.3, 4.4): a single run of nodes from the socket's outlet to
 * the plug's tail, which the renderer turns into an eight-sided tube. Three spans share their joints:
 * <ul>
 * <li>socket span, 4 nodes: out of the pylon and down to the ground;</li>
 * <li>ground span, at most 40 nodes: along the server's trail, keeping its corners, lying on the ground;</li>
 * <li>hanging span, 8 nodes: from the ground behind the Unit up to the plug, a Verlet chain stepped once a game tick
 * and pinned at the plug's tail and measured tangent, so it swings when the Unit turns or runs.</li>
 * </ul>
 * Pure arithmetic over preallocated arrays: no GL, no world (the ground comes through {@link UmbilicalTrailR66.Ground}),
 * nothing allocated per build, and the same inputs give the same nodes. A cable that leaves the Unit becomes dead
 * ({@link #kill}): it keeps its last shape, its hanging span falls flat over {@link #FALL_TICKS}, and a cut opens a gap.
 */
public final class UmbilicalCableGeometryR66
{
    public static final int SIDES = 8, SOCKET_NODES = 4, GROUND_NODES = 40, HANGING_NODES = 8;
    /** A live cable; the three spans share two joints. */
    public static final int LIVE_NODES = SOCKET_NODES + GROUND_NODES + HANGING_NODES - 2;
    /** A cut adds the two ends where the cable parted. */
    public static final int MAX_NODES = LIVE_NODES + 2;
    /** Each end cap is an octagon of three quads. */
    public static final int CAP_VERTICES = 12;
    public static final int VERTEX_BUDGET = 1664;
    public static final double RADIUS = .55;
    /** The sixteen texels of the rib texture repeat every this many blocks along the cable. */
    public static final double RIB = 1.5;
    /** A cable on the ground lies with its centre this far over the top of the ground (an octagon of radius .55 rests at .51). */
    public static final double LIFT = .52;
    /** The cable leaves the plug's tail straight along the measured tangent for this far (R48 port profile). */
    public static final double EXIT = 2.2;
    /** A dead cable's hanging span reaches the ground in this many ticks. */
    public static final int FALL_TICKS = 20;
    /** Ground nodes are at most this far apart while the budget allows. */
    static final double SPACING = 6;
    /** The ground span starts this far from the socket's foot, clear of the pylon. */
    static final double SOCKET_CLEAR = 2;
    /** A node over a narrow dip hangs at most this share of its distance to its neighbours below them. */
    static final double DIP = .2;
    /** The cable is routed round the Unit's feet when the straight way would pass this close to its centre. */
    static final double FOOTPRINT_MARGIN = 1, FLANK_OUT = 4, FLANK_BACK = 2;
    static final double SLACK = 1.1, GRAVITY = .3, DAMPING = .86;
    static final int ITERATIONS = 8, SETTLE_ITERATIONS = 24, CATCH_UP = 3;
    /** The gap a cut leaves, in blocks along the cable. */
    static final double CUT_GAP = 1.6;
    private static final int SIM = HANGING_NODES - 1, COLLAR_NODES = 3;

    // The run of nodes, socket end first, and the frame the tube is built on at each node.
    final double[] x = new double[MAX_NODES], y = new double[MAX_NODES], z = new double[MAX_NODES];
    final double[] radius = new double[MAX_NODES], along = new double[MAX_NODES];
    final double[] tx = new double[MAX_NODES], ty = new double[MAX_NODES], tz = new double[MAX_NODES];
    final double[] nx = new double[MAX_NODES], ny = new double[MAX_NODES], nz = new double[MAX_NODES];
    final double[] bx = new double[MAX_NODES], by = new double[MAX_NODES], bz = new double[MAX_NODES];
    int count;
    /** The segment from node {@code gap} to the next one is not drawn: a cut cable parted there. -1 for none. */
    int gap = -1;
    boolean capStart, capEnd;

    private double tailX, tailY, tailZ, dirX, dirY = -1, dirZ;
    private boolean collar;
    private double mountX, mountY, mountZ;
    private double groundX, groundY, groundZ, rearX, rearZ = 1, centreX, centreZ, halfWidth;
    /** The hanging span stays at least this far behind the Unit's centre: behind the plane of its back. */
    private double back;
    private double outletX, outletY, outletZ;

    // Hanging chain, plug side first: [0] the end of the plug's straight exit (pinned), [1..5] free, [6] on the ground (pinned).
    private final double[] hx = new double[SIM], hy = new double[SIM], hz = new double[SIM];
    private final double[] ox = new double[SIM], oy = new double[SIM], oz = new double[SIM];
    /** The chain's two pins at the tick before and at the last tick: x, y, z of the exit, then of the ground end. */
    private final double[] pins = new double[12];
    private long tick = Long.MIN_VALUE;

    // Ground path: the trail's points, a node round the Unit's feet if needed, the touchdown; and their nodes.
    private final double[] px = new double[UmbilicalTrailR66.CAP + 2], py = new double[UmbilicalTrailR66.CAP + 2],
            pz = new double[UmbilicalTrailR66.CAP + 2];
    private final int[] extra = new int[UmbilicalTrailR66.CAP + 2];
    private final double[] gx = new double[GROUND_NODES], gy = new double[GROUND_NODES], gz = new double[GROUND_NODES];

    // Dead cable: where each node falls from and lands (the same for nodes already on the ground).
    private boolean dead, landed;
    private final double[] fx = new double[MAX_NODES], fy = new double[MAX_NODES], fz = new double[MAX_NODES];
    private final double[] toX = new double[MAX_NODES], toY = new double[MAX_NODES], toZ = new double[MAX_NODES];
    private int cutNode = -1;

    // ----- inputs -----

    /** The plug's tail and the direction the cable leaves it, from the Unit's attachment frame. */
    public UmbilicalCableGeometryR66 plug(double x, double y, double z, double dx, double dy, double dz)
    {
        tailX = x; tailY = y; tailZ = z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length > 1e-9)
        {
            dirX = dx / length; dirY = dy / length; dirZ = dz / length;
        }
        return this;
    }

    /**
     * A body without the supplied plug mesh gets a plain collar instead: from the armour face ({@code mount}) out to
     * just past the tail, along the direction given to {@link #plug}.
     */
    public UmbilicalCableGeometryR66 collar(boolean on, double mountX, double mountY, double mountZ)
    {
        collar = on;
        this.mountX = mountX; this.mountY = mountY; this.mountZ = mountZ;
        return this;
    }

    /** The Unit: the ground under its plug, its horizontal rear, its centre and half its width. */
    public UmbilicalCableGeometryR66 body(double groundX, double groundY, double groundZ, double rearX, double rearZ,
            double centreX, double centreZ, double halfWidth)
    {
        this.groundX = groundX; this.groundY = groundY; this.groundZ = groundZ;
        double length = Math.sqrt(rearX * rearX + rearZ * rearZ);
        if (length > 1e-9)
        {
            this.rearX = rearX / length; this.rearZ = rearZ / length;
        }
        this.centreX = centreX; this.centreZ = centreZ; this.halfWidth = halfWidth;
        return this;
    }

    /** Where the cable comes out of the socket. */
    public UmbilicalCableGeometryR66 outlet(double x, double y, double z)
    {
        outletX = x; outletY = y; outletZ = z;
        return this;
    }

    public int count() { return count; }
    public boolean dead() { return dead; }
    public double x(int i) { return x[i]; }
    public double y(int i) { return y[i]; }
    public double z(int i) { return z[i]; }

    /** Vertices the renderer emits for the current nodes: single-sided quads round each drawn segment, and the caps. */
    public int vertices()
    {
        if (count < 2) return 0;
        int segments = count - 1 - (gap >= 0 ? 1 : 0);
        int caps = (capStart ? 1 : 0) + (capEnd ? 1 : 0) + (gap >= 0 ? 2 : 0);
        return segments * SIDES * 4 + caps * CAP_VERTICES;
    }

    /** Forgets the hanging chain's motion: the next build lays it out at rest. */
    public void resetMotion() { tick = Long.MIN_VALUE; }

    /** Takes over another cable's last shape and the Unit's facing, to keep it as a dead cable. */
    public void copyFrom(UmbilicalCableGeometryR66 other)
    {
        count = other.count;
        System.arraycopy(other.x, 0, x, 0, count);
        System.arraycopy(other.y, 0, y, 0, count);
        System.arraycopy(other.z, 0, z, 0, count);
        System.arraycopy(other.radius, 0, radius, 0, count);
        collar = other.collar;
        rearX = other.rearX;
        rearZ = other.rearZ;
        groundY = other.groundY;
        dead = false;
        gap = -1;
        cutNode = -1;
        capStart = other.capStart;
        capEnd = other.capEnd;
        finish();
    }

    // ----- the live cable -----

    /**
     * Builds the live cable along {@code trail} (its first point is the socket's foot). The hanging chain is stepped
     * for every game tick since the last build (at most {@link #CATCH_UP}; after a longer gap it is laid out at rest)
     * and drawn {@code partial} of the way into the current tick.
     */
    public int build(UmbilicalTrailR66 trail, UmbilicalTrailR66.Ground ground, long gameTime, float partial)
    {
        dead = false;
        gap = -1;
        cutNode = -1;
        capStart = true;
        capEnd = false;
        count = 0;
        if (trail.size() == 0) return 0;
        int budget = GROUND_NODES - (collar ? COLLAR_NODES : 0);
        int last = trail.size() - 1;

        // Touchdown behind the Unit, further out the higher the plug, never past the socket.
        double height = Math.max(0, tailY - groundY);
        double toSocket = Math.hypot(trail.x(0) - groundX, trail.z(0) - groundZ);
        double reach = Math.min(clamp(height * .3, 2, 14), toSocket * .6);
        double ux = groundX + rearX * reach, uz = groundZ + rearZ * reach;
        back = (groundX - centreX) * rearX + (groundZ - centreZ) * rearZ + RADIUS;

        int m = 0;
        for (int i = 0; i <= last; i++)
        {
            px[m] = trail.x(i); py[m] = trail.y(i); pz[m] = trail.z(i);
            m++;
        }
        // Points under the hanging span are where it already lies.
        while (m > 1 && Math.hypot(px[m - 1] - groundX, pz[m - 1] - groundZ) < reach) m--;
        double lastX = px[m - 1], lastZ = pz[m - 1];
        // Round the Unit's feet when the cable's way lies in front of it.
        int flank = -1;
        double rightX = -rearZ, rightZ = rearX;
        if ((lastX - centreX) * rearX + (lastZ - centreZ) * rearZ < 0
                && segmentNearCircle(ux, uz, lastX, lastZ, centreX, centreZ, halfWidth + FOOTPRINT_MARGIN))
        {
            double side = (lastX - centreX) * rightX + (lastZ - centreZ) * rightZ < 0 ? -1 : 1;
            px[m] = centreX + rightX * side * (halfWidth + FLANK_OUT) + rearX * FLANK_BACK;
            pz[m] = centreZ + rightZ * side * (halfWidth + FLANK_OUT) + rearZ * FLANK_BACK;
            py[m] = groundY;
            flank = m++;
        }
        px[m] = ux; py[m] = groundY; pz[m] = uz;
        m++;
        // Clear of the pylon's foot.
        double first = Math.sqrt(sq(px[1] - px[0], py[1] - py[0], pz[1] - pz[0]));
        if (first > 1e-6)
        {
            double t = Math.min(SOCKET_CLEAR, first * .5) / first;
            px[0] += (px[1] - px[0]) * t; py[0] += (py[1] - py[0]) * t; pz[0] += (pz[1] - pz[0]) * t;
        }
        // Too many corners for the budget: the ones whose loss moves the cable least go first; the flank and both ends stay.
        while (m > budget)
        {
            int cheapest = -1;
            double best = Double.MAX_VALUE;
            for (int i = 1; i < m - 1; i++)
            {
                if (i == flank) continue;
                double cost = dropCost(i);
                if (cost < best)
                {
                    best = cost;
                    cheapest = i;
                }
            }
            if (cheapest < 0) break;
            System.arraycopy(px, cheapest + 1, px, cheapest, m - cheapest - 1);
            System.arraycopy(py, cheapest + 1, py, cheapest, m - cheapest - 1);
            System.arraycopy(pz, cheapest + 1, pz, cheapest, m - cheapest - 1);
            if (flank > cheapest) flank--;
            m--;
        }
        // Spare nodes split the longest legs, until no piece is longer than SPACING.
        for (int i = 0; i < m - 1; i++) extra[i] = 0;
        for (int spare = budget - m; spare > 0; spare--)
        {
            int longest = -1;
            double piece = SPACING;
            for (int i = 0; i < m - 1; i++)
            {
                double length = Math.sqrt(sq(px[i + 1] - px[i], 0, pz[i + 1] - pz[i])) / (extra[i] + 1);
                if (length > piece)
                {
                    piece = length;
                    longest = i;
                }
            }
            if (longest < 0) break;
            extra[longest]++;
        }
        int g = 0;
        for (int i = 0; i < m; i++)
        {
            g = groundNode(g, px[i], py[i], pz[i], ground);
            if (i == m - 1) break;
            for (int k = 1; k <= extra[i]; k++)
            {
                double t = k / (double) (extra[i] + 1);
                g = groundNode(g, px[i] + (px[i + 1] - px[i]) * t, py[i] + (py[i + 1] - py[i]) * t,
                        pz[i] + (pz[i + 1] - pz[i]) * t, ground);
            }
        }
        // Over a narrow dip the cable sags a little instead of plunging in.
        for (int pass = 0; pass < 2; pass++)
            for (int i = 1; i < g - 1; i++)
            {
                double span = (Math.hypot(gx[i] - gx[i - 1], gz[i] - gz[i - 1]) + Math.hypot(gx[i + 1] - gx[i], gz[i + 1] - gz[i])) * .5;
                gy[i] = Math.max(gy[i], Math.min(gy[i - 1], gy[i + 1]) - DIP * span);
            }
        // The touchdown is wherever the ground span ended up.
        ux = gx[g - 1];
        uz = gz[g - 1];
        double uy = gy[g - 1];

        count = 0;
        socketSpan(ground, g);
        for (int i = 0; i < g; i++) put(gx[i], gy[i], gz[i], RADIUS);

        double ax = tailX + dirX * EXIT, ay = tailY + dirY * EXIT, az = tailZ + dirZ * EXIT;
        if (collar)
        {
            // The collar ends a little past the measured tail; the cable leaves from there.
            ax += dirX * .35; ay += dirY * .35; az += dirZ * .35;
        }
        hang(ground, gameTime, ax, ay, az, ux, uy, uz);
        double a = clamp(partial, 0, 1);
        double pax = lerp(pins[0], pins[6], a), pay = lerp(pins[1], pins[7], a), paz = lerp(pins[2], pins[8], a);
        double pex = lerp(pins[3], pins[9], a), pey = lerp(pins[4], pins[10], a), pez = lerp(pins[5], pins[11], a);
        for (int i = SIM - 2; i >= 1; i--)
        {
            double w = i / (double) (SIM - 1);
            double cx = lerp(ox[i], hx[i], a) + (ax - pax) * (1 - w) + (ux - pex) * w;
            double cy = lerp(oy[i], hy[i], a) + (ay - pay) * (1 - w) + (uy - pey) * w;
            double cz = lerp(oz[i], hz[i], a) + (az - paz) * (1 - w) + (uz - pez) * w;
            double behind = back - ((cx - centreX) * rearX + (cz - centreZ) * rearZ);
            if (behind > 0)
            {
                cx += rearX * behind;
                cz += rearZ * behind;
            }
            put(cx, Math.max(cy, snap(ground, cx, cz, groundY)), cz, RADIUS);
        }
        put(ax, ay, az, RADIUS);
        if (collar)
        {
            put(tailX + dirX * .35, tailY + dirY * .35, tailZ + dirZ * .35, RADIUS);
            put(tailX - dirX * .2, tailY - dirY * .2, tailZ - dirZ * .2, .62);
            put(mountX + dirX * .4, mountY + dirY * .4, mountZ + dirZ * .4, .8);
            put(mountX - dirX * .12, mountY - dirY * .12, mountZ - dirZ * .12, .85);
        }
        else put(tailX, tailY, tailZ, RADIUS);
        finish();
        return count;
    }

    private int groundNode(int g, double x, double y, double z, UmbilicalTrailR66.Ground ground)
    {
        if (g >= GROUND_NODES) return g;
        if (g > 0 && sq(x - gx[g - 1], 0, z - gz[g - 1]) < .0025) return g;
        gx[g] = x;
        gy[g] = snap(ground, x, z, y);
        gz[g] = z;
        return g + 1;
    }

    /** Out of the top of the pylon, then down onto the first ground node, meeting it along the ground. */
    private void socketSpan(UmbilicalTrailR66.Ground ground, int g)
    {
        double jx = gx[0], jy = gy[0], jz = gz[0];
        double dx = jx - outletX, dy = jy - outletY, dz = jz - outletZ;
        double k = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double flat = Math.hypot(dx, dz);
        double hx0 = flat < 1e-6 ? 0 : dx / flat, hz0 = flat < 1e-6 ? 0 : dz / flat;
        // Leaving the outlet upward and outward; arriving along the ground span.
        double m0x = hx0 * k * .5, m0y = k * .9, m0z = hz0 * k * .5;
        double ex = g > 1 ? gx[1] - jx : dx, ey = g > 1 ? gy[1] - jy : 0, ez = g > 1 ? gz[1] - jz : dz;
        double el = Math.sqrt(ex * ex + ey * ey + ez * ez);
        double m1x = el < 1e-6 ? 0 : ex / el * k, m1y = el < 1e-6 ? 0 : ey / el * k, m1z = el < 1e-6 ? 0 : ez / el * k;
        put(outletX, outletY, outletZ, RADIUS);
        for (int i = 1; i <= 2; i++)
        {
            double t = i / 3.0, t2 = t * t, t3 = t2 * t;
            double h00 = 2 * t3 - 3 * t2 + 1, h10 = t3 - 2 * t2 + t, h01 = -2 * t3 + 3 * t2, h11 = t3 - t2;
            double sx = h00 * outletX + h10 * m0x + h01 * jx + h11 * m1x;
            double sy = h00 * outletY + h10 * m0y + h01 * jy + h11 * m1y;
            double sz = h00 * outletZ + h10 * m0z + h01 * jz + h11 * m1z;
            put(sx, Math.max(sy, snap(ground, sx, sz, Math.min(outletY, jy))), sz, RADIUS);
        }
    }

    /** Steps the hanging chain to {@code gameTime} with its pins where they are now. */
    private void hang(UmbilicalTrailR66.Ground ground, long gameTime, double ax, double ay, double az,
            double ex, double ey, double ez)
    {
        long elapsed = gameTime - tick;
        if (tick == Long.MIN_VALUE || elapsed < 0 || elapsed > CATCH_UP)
        {
            settle(ground, ax, ay, az, ex, ey, ez);
            tick = gameTime;
            return;
        }
        for (; elapsed > 0; elapsed--) step(ground, ax, ay, az, ex, ey, ez);
        tick = gameTime;
    }

    private void settle(UmbilicalTrailR66.Ground ground, double ax, double ay, double az, double ex, double ey, double ez)
    {
        // A J laid out at rest: down from the exit, then along to the touchdown.
        double cx = lerp((ax + ex) * .5, ax, .8), cy = lerp((ay + ey) * .5, ey, .8), cz = lerp((az + ez) * .5, az, .8);
        for (int i = 0; i < SIM; i++)
        {
            double t = i / (double) (SIM - 1), u = 1 - t;
            hx[i] = u * u * ax + 2 * u * t * cx + t * t * ex;
            hy[i] = u * u * ay + 2 * u * t * cy + t * t * ey;
            hz[i] = u * u * az + 2 * u * t * cz + t * t * ez;
        }
        relax(ground, ax, ay, az, ex, ey, ez, SETTLE_ITERATIONS);
        for (int i = 0; i < SIM; i++)
        {
            ox[i] = hx[i]; oy[i] = hy[i]; oz[i] = hz[i];
        }
        pins[0] = pins[6] = ax; pins[1] = pins[7] = ay; pins[2] = pins[8] = az;
        pins[3] = pins[9] = ex; pins[4] = pins[10] = ey; pins[5] = pins[11] = ez;
    }

    private void step(UmbilicalTrailR66.Ground ground, double ax, double ay, double az, double ex, double ey, double ez)
    {
        System.arraycopy(pins, 6, pins, 0, 6);
        pins[6] = ax; pins[7] = ay; pins[8] = az;
        pins[9] = ex; pins[10] = ey; pins[11] = ez;
        for (int i = 1; i < SIM - 1; i++)
        {
            double vx = (hx[i] - ox[i]) * DAMPING, vy = (hy[i] - oy[i]) * DAMPING, vz = (hz[i] - oz[i]) * DAMPING;
            ox[i] = hx[i]; oy[i] = hy[i]; oz[i] = hz[i];
            hx[i] += vx;
            hy[i] += vy - GRAVITY;
            hz[i] += vz;
        }
        ox[0] = hx[0]; oy[0] = hy[0]; oz[0] = hz[0];
        ox[SIM - 1] = hx[SIM - 1]; oy[SIM - 1] = hy[SIM - 1]; oz[SIM - 1] = hz[SIM - 1];
        relax(ground, ax, ay, az, ex, ey, ez, ITERATIONS);
    }

    /** Distance constraints along the chain with both ends pinned, and the ground under every free node. */
    private void relax(UmbilicalTrailR66.Ground ground, double ax, double ay, double az, double ex, double ey, double ez, int iterations)
    {
        hx[0] = ax; hy[0] = ay; hz[0] = az;
        hx[SIM - 1] = ex; hy[SIM - 1] = ey; hz[SIM - 1] = ez;
        double rest = Math.sqrt(sq(ex - ax, ey - ay, ez - az)) * SLACK / (SIM - 1);
        for (int iteration = 0; iteration < iterations; iteration++)
        {
            for (int i = 0; i < SIM - 1; i++)
            {
                double dx = hx[i + 1] - hx[i], dy = hy[i + 1] - hy[i], dz = hz[i + 1] - hz[i];
                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d < 1e-9) continue;
                double wa = i == 0 ? 0 : 1, wb = i + 1 == SIM - 1 ? 0 : 1, w = wa + wb;
                if (w == 0) continue;
                double f = (d - rest) / d / w;
                hx[i] += dx * f * wa; hy[i] += dy * f * wa; hz[i] += dz * f * wa;
                hx[i + 1] -= dx * f * wb; hy[i + 1] -= dy * f * wb; hz[i + 1] -= dz * f * wb;
            }
            for (int i = 1; i < SIM - 1; i++)
            {
                double floor = snap(ground, hx[i], hz[i], groundY);
                if (hy[i] < floor) hy[i] = floor;
                double behind = back - ((hx[i] - centreX) * rearX + (hz[i] - centreZ) * rearZ);
                if (behind > 0)
                {
                    hx[i] += rearX * behind;
                    hz[i] += rearZ * behind;
                }
            }
        }
    }

    // ----- the carrier rack's lead -----

    /**
     * The carrier rack's own short lead: out of the plug along its tangent, then one sagging span to the rack's reel.
     * The sag never drops more than .55 below the lower end (CarrierRearGuideMotionR53 checks this envelope).
     */
    public int buildRack(double reelX, double reelY, double reelZ)
    {
        dead = false;
        gap = -1;
        cutNode = -1;
        capStart = true;
        capEnd = false;
        count = 0;
        double ax = tailX + dirX * EXIT, ay = tailY + dirY * EXIT, az = tailZ + dirZ * EXIT;
        if (collar)
        {
            ax += dirX * .35; ay += dirY * .35; az += dirZ * .35;
        }
        double span = Math.sqrt(sq(reelX - ax, reelY - ay, reelZ - az));
        double sag = span < 4 ? 0 : Math.min(16, span * .1), floor = Math.min(ay, reelY) - .55;
        int pieces = 10;
        for (int i = 0; i < pieces; i++)
        {
            double t = 1 - i / (double) pieces;
            put(lerp(ax, reelX, t), Math.max(floor, lerp(ay, reelY, t) - Math.sin(Math.PI * t) * sag), lerp(az, reelZ, t), RADIUS);
        }
        put(ax, ay, az, RADIUS);
        if (collar)
        {
            put(tailX + dirX * .35, tailY + dirY * .35, tailZ + dirZ * .35, RADIUS);
            put(tailX - dirX * .2, tailY - dirY * .2, tailZ - dirZ * .2, .62);
            put(mountX + dirX * .4, mountY + dirY * .4, mountZ + dirZ * .4, .8);
            put(mountX - dirX * .12, mountY - dirY * .12, mountZ - dirZ * .12, .85);
        }
        else put(tailX, tailY, tailZ, RADIUS);
        finish();
        return count;
    }

    // ----- the dead cable -----

    /**
     * The cable has left the Unit: keep the shape last built, drop the plug collar, and let the hanging span fall
     * flat behind where the Unit stood. With a cut point (NaN for none) the cable opens a gap there.
     *
     * @return the node the cable parted at (its end on the socket side), or -1
     */
    public int kill(double cutX, double cutY, double cutZ, UmbilicalTrailR66.Ground ground)
    {
        if (count < 2) return -1;
        dead = true;
        landed = false;
        // The supplied plug mesh is hidden once disconnected; so is the plain collar.
        if (collar) count -= COLLAR_NODES;
        // The ground end of the hanging span is the touchdown, the last ground node; everything after it falls.
        int touchdown = Math.max(0, count - HANGING_NODES);
        double baseX = x[touchdown], baseY = y[touchdown], baseZ = z[touchdown];
        double travelled = 0;
        for (int i = 0; i < count; i++)
        {
            fx[i] = toX[i] = x[i];
            fy[i] = toY[i] = y[i];
            fz[i] = toZ[i] = z[i];
            if (i <= touchdown) continue;
            travelled += Math.sqrt(sq(x[i] - x[i - 1], y[i] - y[i - 1], z[i] - z[i - 1]));
            // Laid out straight back from the touchdown, as long as it hung.
            toX[i] = baseX + rearX * travelled;
            toZ[i] = baseZ + rearZ * travelled;
            toY[i] = snap(ground, toX[i], toZ[i], baseY - LIFT);
        }
        gap = -1;
        cutNode = -1;
        capStart = true;
        capEnd = true;
        if (!Double.isNaN(cutX)) openGap(cutX, cutY, cutZ);
        finish();
        return cutNode;
    }

    /** Splits the node run round the point nearest to the cut, leaving {@link #CUT_GAP} undrawn. */
    private void openGap(double cx, double cy, double cz)
    {
        int best = 0;
        double bestT = 0, bestD = Double.MAX_VALUE;
        for (int i = 0; i < count - 1; i++)
        {
            double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i];
            double l2 = dx * dx + dy * dy + dz * dz;
            double t = l2 < 1e-12 ? 0 : clamp(((cx - x[i]) * dx + (cy - y[i]) * dy + (cz - z[i]) * dz) / l2, 0, 1);
            double d = sq(x[i] + dx * t - cx, y[i] + dy * t - cy, z[i] + dz * t - cz);
            if (d < bestD)
            {
                bestD = d;
                best = i;
                bestT = t;
            }
        }
        double s = along[best] + (along[best + 1] - along[best]) * bestT;
        double total = along[count - 1];
        double from = s - CUT_GAP * .5, to = s + CUT_GAP * .5;
        if (to >= total)
        {
            // Parted at the plug: the run simply ends short of it.
            int a = insertAt(Math.max(0, from));
            if (a > 0) count = a + 1;
            cutNode = count - 1;
            return;
        }
        if (from <= 0)
        {
            // Parted at the socket: the run starts past it.
            int b = insertAt(to);
            if (b > 0) shift(b, -b);
            cutNode = 0;
            return;
        }
        int a = insertAt(from);
        int b = a < 0 ? -1 : insertAt(to);
        if (b <= a) return;
        // Nothing between the two ends is drawn.
        if (b > a + 1) shift(b, a + 1 - b);
        gap = a;
        cutNode = a;
    }

    /** Inserts a node at distance {@code s} along the run, its start and landing point in between; returns its index. */
    private int insertAt(double s)
    {
        if (count >= MAX_NODES || count < 2) return -1;
        int i = 0;
        while (i < count - 2 && along[i + 1] < s) i++;
        double piece = along[i + 1] - along[i];
        double t = piece < 1e-9 ? 0 : clamp((s - along[i]) / piece, 0, 1);
        double nxp = lerp(x[i], x[i + 1], t), nyp = lerp(y[i], y[i + 1], t), nzp = lerp(z[i], z[i + 1], t);
        double nr = lerp(radius[i], radius[i + 1], t);
        double sfx = lerp(fx[i], fx[i + 1], t), sfy = lerp(fy[i], fy[i + 1], t), sfz = lerp(fz[i], fz[i + 1], t);
        double stx = lerp(toX[i], toX[i + 1], t), sty = lerp(toY[i], toY[i + 1], t), stz = lerp(toZ[i], toZ[i + 1], t);
        shift(i + 1, 1);
        int at = i + 1;
        x[at] = nxp; y[at] = nyp; z[at] = nzp; radius[at] = nr; along[at] = s;
        fx[at] = sfx; fy[at] = sfy; fz[at] = sfz;
        toX[at] = stx; toY[at] = sty; toZ[at] = stz;
        return at;
    }

    /** Moves the nodes from {@code from} on by {@code by} places: positive opens room, negative closes it up. */
    private void shift(int from, int by)
    {
        int length = count - from;
        move(x, from, by, length); move(y, from, by, length); move(z, from, by, length);
        move(radius, from, by, length); move(along, from, by, length);
        move(fx, from, by, length); move(fy, from, by, length); move(fz, from, by, length);
        move(toX, from, by, length); move(toY, from, by, length); move(toZ, from, by, length);
        count += by;
    }

    private static void move(double[] array, int from, int by, int length)
    {
        System.arraycopy(array, from, array, from + by, length);
    }

    /** Moves a dead cable's falling nodes to where they are {@code age} ticks after it died. */
    public void fall(float age)
    {
        if (!dead || landed) return;
        double t = clamp(age / FALL_TICKS, 0, 1);
        double down = t * t, across = t * t * (3 - 2 * t);
        for (int i = 0; i < count; i++)
        {
            x[i] = lerp(fx[i], toX[i], across);
            y[i] = lerp(fy[i], toY[i], down);
            z[i] = lerp(fz[i], toZ[i], across);
        }
        frames();
        landed = t >= 1;
    }

    /** Where a dead cable parted (the end on the socket side), or -1 for a cable that came off whole. */
    public int cutNode() { return cutNode; }

    // ----- shared -----

    private void put(double px, double py, double pz, double r)
    {
        if (count >= MAX_NODES) return;
        x[count] = px; y[count] = py; z[count] = pz; radius[count] = r;
        count++;
    }

    private void finish()
    {
        along[0] = 0;
        for (int i = 1; i < count; i++) along[i] = along[i - 1] + Math.sqrt(sq(x[i] - x[i - 1], y[i] - y[i - 1], z[i] - z[i - 1]));
        frames();
    }

    /** A frame at every node carried along the cable (parallel transport), so the tube does not twist. */
    private void frames()
    {
        double ptx = 1, pty = 0, ptz = 0;
        for (int i = 0; i < count; i++)
        {
            int a = i == 0 ? 0 : i - 1, b = i == count - 1 ? i : i + 1;
            double dx = x[b] - x[a], dy = y[b] - y[a], dz = z[b] - z[a];
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l < 1e-9)
            {
                dx = ptx; dy = pty; dz = ptz;
            }
            else
            {
                dx /= l; dy /= l; dz /= l;
            }
            tx[i] = dx; ty[i] = dy; tz[i] = dz;
            ptx = dx; pty = dy; ptz = dz;
            double rx, ry, rz;
            if (i == 0)
            {
                rx = 0; ry = 1; rz = 0;
            }
            else
            {
                rx = nx[i - 1]; ry = ny[i - 1]; rz = nz[i - 1];
            }
            double d = rx * dx + ry * dy + rz * dz;
            rx -= dx * d; ry -= dy * d; rz -= dz * d;
            double rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
            if (rl < 1e-4)
            {
                // Along the vertical (or folded back): start the frame again from a horizontal axis.
                rx = 1 - dx * dx; ry = -dx * dy; rz = -dx * dz;
                rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
                if (rl < 1e-4)
                {
                    rx = -dz * dx; ry = -dz * dy; rz = 1 - dz * dz;
                    rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
                }
            }
            nx[i] = rx / rl; ny[i] = ry / rl; nz[i] = rz / rl;
            bx[i] = dy * nz[i] - dz * ny[i];
            by[i] = dz * nx[i] - dx * nz[i];
            bz[i] = dx * ny[i] - dy * nx[i];
        }
    }

    /**
     * Where a cable lies at a column: on top of the ground, or at the trail's own height where the column is unknown
     * or covered (a roof or bridge over the way the Unit walked).
     */
    static double snap(UmbilicalTrailR66.Ground ground, double x, double z, double reference)
    {
        double top = ground.top((int) Math.floor(x), (int) Math.floor(z));
        return (top <= reference + UmbilicalTrailR66.RISE ? top : reference) + LIFT;
    }

    /**
     * What dropping path point {@code i} costs: how far the cable would move off it, weighted up by the length of the
     * leg left in its place, so the drops spread along the cable instead of merging into one long unsampled leg.
     */
    private double dropCost(int i)
    {
        double dx = px[i + 1] - px[i - 1], dy = py[i + 1] - py[i - 1], dz = pz[i + 1] - pz[i - 1];
        double l2 = dx * dx + dy * dy + dz * dz;
        double t = l2 < 1e-12 ? 0 : clamp(((px[i] - px[i - 1]) * dx + (py[i] - py[i - 1]) * dy + (pz[i] - pz[i - 1]) * dz) / l2, 0, 1);
        double off = Math.sqrt(sq(px[i - 1] + dx * t - px[i], py[i - 1] + dy * t - py[i], pz[i - 1] + dz * t - pz[i]));
        double leg = Math.sqrt(l2) / (2 * SPACING);
        return (off + .05) * (1 + leg * leg);
    }

    static boolean segmentNearCircle(double ax, double az, double bx, double bz, double cx, double cz, double r)
    {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 < 1e-12 ? 0 : clamp(((cx - ax) * dx + (cz - az) * dz) / l2, 0, 1);
        double ex = ax + dx * t - cx, ez = az + dz * t - cz;
        return ex * ex + ez * ez < r * r;
    }

    private static double sq(double x, double y, double z) { return x * x + y * y + z * z; }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }
}
