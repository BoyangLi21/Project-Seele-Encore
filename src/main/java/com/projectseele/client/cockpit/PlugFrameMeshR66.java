package com.projectseele.client.cockpit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.joml.Vector3f;

/**
 * R66: the plug's display and the frame it is held in, as the pilot sees them once the wall is on.
 * <p>
 * The display is not one smooth wall: it is a set of irregular panes about the seat, five to eight sides each, and
 * between them the structure that holds them, beams with depth (a face, two bevels catching the light of the picture,
 * their sides receding), plates and bolts where they meet, and struts from the seat's side consoles out to the
 * frame that carry the yokes. Through every pane the outside is seen; that is the game's own picture, the panes are
 * holes in the frame. One pane, the forward one, is large enough that no beam ever crosses the aim, however the
 * plug turns against the view (PlugDisplayLayoutR66's pitch and yaw at their limits); the beams are thin near it and
 * heavier towards the edges. Along the display's lower rim, under the seat, runs a band of colour, orange through
 * yellow to green.
 * <p>
 * Everything is built once here, in the plug's own space (CockpitMeshR64's frame), from this file's numbers alone:
 * no model and no texture. The game turns it with the plug. PlugFrameMeshR66Test holds the forward pane clear of
 * the aim and every pane closed.
 */
public final class PlugFrameMeshR66
{
    /** The frame's front face (blocks from the eye). */
    public static final float RADIUS = 1.6F;

    /** The corners of the panes, in the plug's degrees: yaw to the right, elevation up. */
    static final float[][] NODES = {
            // The forward pane: A B D E F G I J.
            {-36, 10}, {-33, 35}, {18, 37}, {38, 27}, {37, -14}, {33, -45}, {-26, -46}, {-39, -37},
            // The ring about it: K L M N O P Q QR R S T U V W.
            {-62, 14}, {-57, 40}, {-40, 60}, {-10, 66}, {20, 63}, {48, 50}, {64, 22}, {68, 0}, {62, -18}, {55, -50},
            {25, -66}, {-15, -68}, {-45, -60}, {-63, -28},
            // The outer ring and the two poles: X Y Z AA BB2 BB CC DD EE FF.
            {-90, 35}, {-92, -8}, {-85, -48}, {-75, 68}, {70, 68}, {90, 30}, {92, -12}, {86, -50}, {0, 88}, {0, -88},
    };
    private static final int A = 0, B = 1, D = 2, E = 3, F = 4, G = 5, I = 6, J = 7, K = 8, L = 9, M = 10, N = 11, O = 12,
            P = 13, Q = 14, QR = 15, R = 16, S = 17, T = 18, U = 19, V = 20, W = 21, X = 22, Y = 23, Z = 24, AA = 25,
            BB2 = 26, BB = 27, CC = 28, DD = 29, EE = 30, FF = 31;

    /** The panes, each its corners in order. The first is the forward pane. */
    public static final int[][] PANES = {
            {A, B, D, E, F, G, I, J},
            {A, K, L, M, B},
            {B, M, N, O, D},
            {D, O, P, Q, E},
            {E, Q, QR, R, F},
            {F, R, S, T, G},
            {G, T, U, V, I},
            {I, V, W, K, A, J},
            {K, Y, X, L},
            {L, X, AA, M},
            {M, AA, EE, N},
            {N, EE, BB2, P, O},
            {P, BB2, BB, Q},
            {Q, BB, CC, R, QR},
            {R, CC, DD, S},
            {S, DD, FF, U, T},
            {U, FF, Z, V},
            {V, Z, Y, K, W},
    };

    /** Colours: the beams' metal, their bevels, the plates, the bolts, the seams on a face, the light at a pane's edge. */
    private static final float[] METAL = {.10F, .108F, .122F}, BEVEL = {.21F, .22F, .24F}, PLATE = {.13F, .14F, .155F},
            BOLT = {.40F, .42F, .44F}, SEAM = {.035F, .038F, .045F}, RIM = {1F, .62F, .26F};
    /** Where the picture's light comes from: ahead and above. */
    private static final Vector3f SUN = new Vector3f(.25F, .8F, -.55F).normalize();
    /** The lower rim's band, from its upper edge to its lower: orange, amber, yellow, yellow-green, green. */
    private static final float[][] SPECTRUM = {{1F, .45F, .10F}, {1F, .66F, .12F}, {.98F, .86F, .20F}, {.62F, .86F, .22F}, {.28F, .78F, .26F}};

    /**
     * Opaque vertices, the light along the panes' edges (drawn adding light) and the rim's band (drawn over the
     * picture): seven floats each (x y z r g b a), four to a quad.
     */
    public float[] solid = new float[7 * 4 * 1024], clear = new float[7 * 4 * 512], band = new float[7 * 4 * 256];
    public int solidCount, clearCount, bandCount;

    private final Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f(), n = new Vector3f();

    /** The direction of a node, a unit vector in the plug's space. */
    public static Vector3f direction(float yaw, float elevation, Vector3f out)
    {
        double y = Math.toRadians(yaw), e = Math.toRadians(elevation);
        return out.set((float) (Math.cos(e) * Math.sin(y)), (float) Math.sin(e), (float) (-Math.cos(e) * Math.cos(y)));
    }

    /** Every beam, once: the pairs of corners the panes share or have alone. */
    public static List<int[]> edges()
    {
        Set<Long> seen = new LinkedHashSet<>();
        List<int[]> edges = new ArrayList<>();
        for (int[] pane : PANES)
            for (int i = 0; i < pane.length; i++)
            {
                int from = pane[i], to = pane[(i + 1) % pane.length];
                long key = (long) Math.min(from, to) << 32 | Math.max(from, to);
                if (seen.add(key)) edges.add(new int[]{from, to});
            }
        return edges;
    }

    /** How far from the plug's forward a direction is, degrees. */
    private static float offAxis(Vector3f direction)
    {
        return (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, -direction.z))));
    }

    /** Half a beam's width (blocks) where it is: thin near the forward pane's middle, heavier towards the edges. */
    public static float halfWidth(Vector3f direction)
    {
        float t = Math.max(0, Math.min(1, (offAxis(direction) - 25) / 50));
        t = t * t * (3 - 2 * t);
        return .017F + (.062F - .017F) * t;
    }

    /** The frame: build once. */
    public void build()
    {
        solidCount = clearCount = bandCount = 0;
        for (int[] edge : edges()) beam(edge[0], edge[1]);
        for (int node = 0; node < NODES.length; node++) plate(node);
        for (int side = -1; side <= 1; side += 2) struts(side);
        for (int[] pane : PANES) rim(pane);
        rainbow();
    }

    // ----- beams -----

    private void beam(int from, int to)
    {
        Vector3f p0 = direction(NODES[from][0], NODES[from][1], new Vector3f());
        Vector3f p1 = direction(NODES[to][0], NODES[to][1], new Vector3f());
        float angle = (float) Math.acos(Math.max(-1, Math.min(1, p0.dot(p1))));
        int steps = Math.max(1, (int) Math.ceil(Math.toDegrees(angle) / 5));
        Vector3f[] along = new Vector3f[steps + 1];
        for (int i = 0; i <= steps; i++) along[i] = slerp(p0, p1, angle, (float) i / steps, new Vector3f());
        for (int i = 0; i < steps; i++)
        {
            Vector3f q0 = along[i], q1 = along[i + 1];
            Vector3f tangent = new Vector3f(q1).sub(q0).normalize();
            Vector3f side0 = new Vector3f(q0).cross(tangent).normalize(), side1 = new Vector3f(q1).cross(tangent).normalize();
            float w0 = halfWidth(q0), w1 = halfWidth(q1);
            float depth0 = .07F + w0 * 2.2F, depth1 = .07F + w1 * 2.2F;
            // The face: a flat middle and two bevels running back to the sides; then the sides, back to the beam's depth.
            float[] across = {-1, -.62F, .62F, 1};
            float[] back = {.012F, 0, 0, .012F};
            for (int k = 0; k < 3; k++)
            {
                point(a, q0, side0, w0 * across[k], RADIUS + back[k]);
                point(b, q1, side1, w1 * across[k], RADIUS + back[k]);
                point(c, q1, side1, w1 * across[k + 1], RADIUS + back[k + 1]);
                point(d, q0, side0, w0 * across[k + 1], RADIUS + back[k + 1]);
                face(k == 1 ? METAL : BEVEL, k == 1 ? 0 : 1);
            }
            for (int s = -1; s <= 1; s += 2)
            {
                point(a, q0, side0, w0 * s, RADIUS + .012F);
                point(b, q1, side1, w1 * s, RADIUS + .012F);
                point(c, q1, side1, w1 * s, RADIUS + depth1);
                point(d, q0, side0, w0 * s, RADIUS + depth0);
                face(METAL, 2);
            }
            // A seam across the face every other step, so that the beam reads as plates bolted end to end.
            if ((i & 1) == 1)
            {
                float lift = -.002F;
                point(a, q0, side0, -w0 * .6F, RADIUS + lift);
                point(b, q0, side0, w0 * .6F, RADIUS + lift);
                Vector3f ahead = slerpTowards(q0, q1, .08F);
                point(c, ahead, side0, w0 * .6F, RADIUS + lift);
                point(d, ahead, side0, -w0 * .6F, RADIUS + lift);
                flat(SEAM, 1);
            }
        }
    }

    /** A point on a beam: along the direction, out to the side by so much, at that distance from the eye. */
    private static void point(Vector3f out, Vector3f direction, Vector3f side, float offset, float radius)
    {
        out.set(direction).mul(radius).add(side.x * offset, side.y * offset, side.z * offset);
    }

    private static Vector3f slerp(Vector3f p0, Vector3f p1, float angle, float t, Vector3f out)
    {
        if (angle < 1e-4F) return out.set(p0);
        float s = (float) Math.sin(angle), w0 = (float) Math.sin((1 - t) * angle) / s, w1 = (float) Math.sin(t * angle) / s;
        return out.set(p0).mul(w0).add(p1.x * w1, p1.y * w1, p1.z * w1).normalize();
    }

    private static Vector3f slerpTowards(Vector3f from, Vector3f to, float share)
    {
        return new Vector3f(from).lerp(to, share).normalize();
    }

    // ----- plates and bolts where the beams meet -----

    private void plate(int node)
    {
        Vector3f at = direction(NODES[node][0], NODES[node][1], new Vector3f());
        Vector3f east = new Vector3f(0, 1, 0).cross(at);
        if (east.lengthSquared() < 1e-6F) east.set(1, 0, 0);
        east.normalize();
        Vector3f north = new Vector3f(at).cross(east).normalize();
        float size = halfWidth(at) * 1.9F, radius = RADIUS - .006F;
        int sides = 6;
        Vector3f middle = new Vector3f(at).mul(radius);
        for (int i = 0; i < sides; i++)
        {
            // An irregular hexagon: every other corner drawn in, turned by the node's own number.
            float t0 = (float) (Math.PI * 2 * i / sides + node * .7), t1 = (float) (Math.PI * 2 * (i + 1) / sides + node * .7);
            float r0 = size * ((i & 1) == 0 ? 1 : .82F), r1 = size * (((i + 1) & 1) == 0 ? 1 : .82F);
            on(a, middle, east, north, r0 * (float) Math.cos(t0), r0 * (float) Math.sin(t0));
            on(b, middle, east, north, r1 * (float) Math.cos(t1), r1 * (float) Math.sin(t1));
            c.set(middle); d.set(middle);
            flat(PLATE, 1);
            // A bolt at every other corner.
            if ((i & 1) == 0)
            {
                float bolt = size * .11F, bx = r0 * .72F * (float) Math.cos(t0), by = r0 * .72F * (float) Math.sin(t0);
                Vector3f lifted = new Vector3f(at).mul(radius - .002F);
                on(a, lifted, east, north, bx - bolt, by - bolt);
                on(b, lifted, east, north, bx + bolt, by - bolt);
                on(c, lifted, east, north, bx + bolt, by + bolt);
                on(d, lifted, east, north, bx - bolt, by + bolt);
                flat(BOLT, 3);
            }
        }
    }

    private static void on(Vector3f out, Vector3f middle, Vector3f east, Vector3f north, float x, float y)
    {
        out.set(middle).add(east.x * x + north.x * y, east.y * x + north.y * y, east.z * x + north.z * y);
    }

    // ----- the struts that carry the seat and the yokes -----

    private void struts(int side)
    {
        // From the side console under each yoke (CockpitMeshR64.seat) out to the frame, low at the side, and from
        // under the seat out to the frame below: the seat hangs in the frame, it does not stand on a floor.
        Vector3f console = new Vector3f(side * .64F, -.74F, -.38F), seat = new Vector3f(side * .26F, -1.02F, -.30F);
        Vector3f wallSide = direction(side * 50, -50, new Vector3f()).mul(RADIUS + .05F);
        Vector3f wallLow = direction(side * 34, -72, new Vector3f()).mul(RADIUS + .05F);
        strut(console, wallSide, .030F);
        strut(seat, wallLow, .036F);
        strut(console, seat, .024F);
    }

    /** A square strut from one point to another, shaded by the picture's light. */
    private void strut(Vector3f from, Vector3f to, float half)
    {
        Vector3f axis = new Vector3f(to).sub(from);
        float length = axis.length();
        if (length < 1e-4F) return;
        axis.div(length);
        Vector3f u = new Vector3f(0, 1, 0).cross(axis);
        if (u.lengthSquared() < 1e-6F) u.set(1, 0, 0);
        u.normalize();
        Vector3f v = new Vector3f(axis).cross(u).normalize();
        float[][] corner = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int f = 0; f < 4; f++)
        {
            float[] c0 = corner[f], c1 = corner[(f + 1) % 4];
            a.set(from).add(u.x * c0[0] * half + v.x * c0[1] * half, u.y * c0[0] * half + v.y * c0[1] * half, u.z * c0[0] * half + v.z * c0[1] * half);
            b.set(from).add(u.x * c1[0] * half + v.x * c1[1] * half, u.y * c1[0] * half + v.y * c1[1] * half, u.z * c1[0] * half + v.z * c1[1] * half);
            c.set(b).add(axis.x * length, axis.y * length, axis.z * length);
            d.set(a).add(axis.x * length, axis.y * length, axis.z * length);
            face(f == 0 ? BEVEL : METAL, 2);
        }
    }

    // ----- the light along a pane's edge -----

    /** A faint strip of the display's own light just inside each beam, fading towards the pane's middle. */
    private void rim(int[] pane)
    {
        Vector3f middle = new Vector3f();
        for (int node : pane) middle.add(direction(NODES[node][0], NODES[node][1], new Vector3f()));
        middle.normalize();
        for (int i = 0; i < pane.length; i++)
        {
            Vector3f p0 = direction(NODES[pane[i]][0], NODES[pane[i]][1], new Vector3f());
            Vector3f p1 = direction(NODES[pane[(i + 1) % pane.length]][0], NODES[pane[(i + 1) % pane.length]][1], new Vector3f());
            float angle = (float) Math.acos(Math.max(-1, Math.min(1, p0.dot(p1))));
            int steps = Math.max(1, (int) Math.ceil(Math.toDegrees(angle) / 6));
            for (int k = 0; k < steps; k++)
            {
                Vector3f q0 = slerp(p0, p1, angle, (float) k / steps, new Vector3f()), q1 = slerp(p0, p1, angle, (float) (k + 1) / steps, new Vector3f());
                // Inwards: from the beam's edge towards the pane's middle.
                Vector3f in0 = inward(q0, middle, halfWidth(q0) + .004F), in1 = inward(q1, middle, halfWidth(q1) + .004F);
                Vector3f deep0 = inward(q0, middle, halfWidth(q0) + .05F), deep1 = inward(q1, middle, halfWidth(q1) + .05F);
                float r = RADIUS + .03F;
                a.set(in0).mul(r); b.set(in1).mul(r); c.set(deep1).mul(r); d.set(deep0).mul(r);
                glow(a, b, c, d, RIM, .16F, 0);
            }
        }
    }

    /** A direction moved by so many blocks (at the frame's distance) from a pane's edge towards its middle. */
    private static Vector3f inward(Vector3f edge, Vector3f middle, float blocks)
    {
        Vector3f towards = new Vector3f(middle).sub(new Vector3f(edge).mul(edge.dot(middle)));
        if (towards.lengthSquared() < 1e-8F) return new Vector3f(edge);
        towards.normalize().mul(blocks / RADIUS);
        return new Vector3f(edge).add(towards).normalize();
    }

    // ----- the band along the lower rim -----

    private void rainbow()
    {
        // Under the seat, to the right of it and round towards the side: its upper edge orange, its lower green,
        // fading out at both ends. Behind the beams' faces, so that they pass in front of it.
        int steps = 28, bands = SPECTRUM.length;
        float from = 12, to = 74, thick = 3.4F, r = RADIUS + .04F;
        for (int i = 0; i < steps; i++)
        {
            float y0 = from + (to - from) * i / steps, y1 = from + (to - from) * (i + 1) / steps;
            float e0 = rimElevation(y0, from, to), e1 = rimElevation(y1, from, to);
            float f0 = fade(i, steps), f1 = fade(i + 1, steps);
            for (int k = 0; k < bands; k++)
            {
                float top = thick * k / bands, bottom = thick * (k + 1) / bands;
                direction(y0, e0 - top, a).mul(r); direction(y1, e1 - top, b).mul(r);
                direction(y1, e1 - bottom, c).mul(r); direction(y0, e0 - bottom, d).mul(r);
                float[] colour = SPECTRUM[k];
                float alpha = .78F * Math.min(f0, f1);
                if (bandCount + 28 > band.length) band = Arrays.copyOf(band, band.length * 2);
                bandCount = put(band, bandCount, a, colour[0], colour[1], colour[2], alpha);
                bandCount = put(band, bandCount, b, colour[0], colour[1], colour[2], alpha);
                bandCount = put(band, bandCount, c, colour[0], colour[1], colour[2], alpha);
                bandCount = put(band, bandCount, d, colour[0], colour[1], colour[2], alpha);
            }
        }
    }

    /** The band's upper edge: at its highest under the right yoke, falling away to either end. */
    static float rimElevation(float yaw, float from, float to)
    {
        float t = (yaw - (from + to) / 2) / ((to - from) / 2);
        return -31.5F - 9F * t * t;
    }

    private static float fade(int i, int steps)
    {
        float t = (float) i / steps;
        return Math.min(1, Math.min(t, 1 - t) * 5);
    }

    // ----- faces -----

    /**
     * The quad a b c d as the face of a solid seen from the eye: dropped when it is turned away, shaded by the
     * picture's light. light: 0 the beam's face, 1 a bevel (it catches the light, with a glint), 2 a side.
     */
    private void face(float[] colour, int light)
    {
        n.set(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
        Vector3f middle = new Vector3f(a).add(b).add(c).add(d).mul(.25F);
        if (n.dot(middle) > 0) n.negate();
        float lit = Math.max(0, n.dot(SUN)), sky = .5F + .5F * n.y;
        float shade = .55F + .25F * sky + .55F * lit;
        if (light == 2) shade *= .72F;
        float r = colour[0] * shade, g = colour[1] * shade, bl = colour[2] * shade;
        if (light == 1)
        {
            // The picture's light glancing off a bevel towards the eye: a little of the LCL's colour in it.
            Vector3f view = new Vector3f(middle).normalize().negate();
            Vector3f mirrored = new Vector3f(n).mul(2 * n.dot(SUN)).sub(SUN);
            float glint = (float) Math.pow(Math.max(0, mirrored.dot(view)), 10) * .55F + lit * .10F;
            r += glint * 1F; g += glint * .78F; bl += glint * .55F;
        }
        quad(true, a, b, c, d, Math.min(1, r), Math.min(1, g), Math.min(1, bl), 1);
    }

    /** A quad lying on a face (a seam, a plate, a bolt): its own colour; 3 lit by itself. */
    private void flat(float[] colour, int light)
    {
        float shade = light == 3 ? 1 : .9F;
        quad(true, a, b, c, d, colour[0] * shade, colour[1] * shade, colour[2] * shade, 1);
    }

    /** A see-through quad whose first edge (a b) has this alpha and whose second (c d) none. */
    private void glow(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float[] colour, float alpha, float far)
    {
        if (clearCount + 28 > clear.length) clear = Arrays.copyOf(clear, clear.length * 2);
        clearCount = put(clear, clearCount, p0, colour[0], colour[1], colour[2], alpha);
        clearCount = put(clear, clearCount, p1, colour[0], colour[1], colour[2], alpha);
        clearCount = put(clear, clearCount, p2, colour[0], colour[1], colour[2], far);
        clearCount = put(clear, clearCount, p3, colour[0], colour[1], colour[2], far);
    }

    private void quad(boolean opaque, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float r, float g, float bl, float alpha)
    {
        if (opaque)
        {
            if (solidCount + 28 > solid.length) solid = Arrays.copyOf(solid, solid.length * 2);
            solidCount = put(solid, solidCount, p0, r, g, bl, alpha);
            solidCount = put(solid, solidCount, p1, r, g, bl, alpha);
            solidCount = put(solid, solidCount, p2, r, g, bl, alpha);
            solidCount = put(solid, solidCount, p3, r, g, bl, alpha);
        }
        else
        {
            if (clearCount + 28 > clear.length) clear = Arrays.copyOf(clear, clear.length * 2);
            clearCount = put(clear, clearCount, p0, r, g, bl, alpha);
            clearCount = put(clear, clearCount, p1, r, g, bl, alpha);
            clearCount = put(clear, clearCount, p2, r, g, bl, alpha);
            clearCount = put(clear, clearCount, p3, r, g, bl, alpha);
        }
    }

    private static int put(float[] into, int at, Vector3f p, float r, float g, float bl, float alpha)
    {
        into[at] = p.x; into[at + 1] = p.y; into[at + 2] = p.z;
        into[at + 3] = r; into[at + 4] = g; into[at + 5] = bl; into[at + 6] = alpha;
        return at + 7;
    }

    // ----- the panes, for the boot -----

    /** A pane's middle, a unit vector in the plug's space. */
    public static Vector3f paneMiddle(int pane)
    {
        Vector3f middle = new Vector3f();
        for (int node : PANES[pane]) middle.add(direction(NODES[node][0], NODES[node][1], new Vector3f()));
        return middle.normalize();
    }

    /** A pane's corners, unit vectors in the plug's space, in order. */
    public static Vector3f[] paneCorners(int pane)
    {
        Vector3f[] corners = new Vector3f[PANES[pane].length];
        for (int i = 0; i < corners.length; i++) corners[i] = direction(NODES[PANES[pane][i]][0], NODES[PANES[pane][i]][1], new Vector3f());
        return corners;
    }

    /**
     * A pane filled, for the boot's covering of it: triangles from its middle to each edge, the edges divided so
     * that the fill lies on the sphere just behind the frame. Vertices x y z, three to a triangle, in the plug's space.
     */
    public static float[] paneFill(int pane, float radius)
    {
        Vector3f middle = paneMiddle(pane);
        Vector3f[] corners = paneCorners(pane);
        List<Float> out = new ArrayList<>();
        for (int i = 0; i < corners.length; i++)
        {
            Vector3f p0 = corners[i], p1 = corners[(i + 1) % corners.length];
            float angle = (float) Math.acos(Math.max(-1, Math.min(1, p0.dot(p1))));
            int steps = Math.max(1, (int) Math.ceil(Math.toDegrees(angle) / 8));
            for (int k = 0; k < steps; k++)
            {
                Vector3f q0 = slerp(p0, p1, angle, (float) k / steps, new Vector3f()).mul(radius);
                Vector3f q1 = slerp(p0, p1, angle, (float) (k + 1) / steps, new Vector3f()).mul(radius);
                Vector3f m = new Vector3f(middle).mul(radius);
                for (Vector3f v : new Vector3f[]{m, q0, q1}) { out.add(v.x); out.add(v.y); out.add(v.z); }
            }
        }
        float[] array = new float[out.size()];
        for (int i = 0; i < array.length; i++) array[i] = out.get(i);
        return array;
    }
}
