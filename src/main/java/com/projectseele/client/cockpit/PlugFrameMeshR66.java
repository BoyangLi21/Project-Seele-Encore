package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.joml.Vector3f;

/**
 * R66: the cage the plug's display is held in, and the consoles on it, as the pilot sees them once the wall is on.
 * <p>
 * The pilot sits in a tube. Its wall is the display, in large panes; between the panes is the cage that holds them:
 * three rings round the tube, each a zigzag (its corners stand forward and back by turns), joined by four beams
 * from ring to ring, so that every pane but the forward one is a hexagon and every joint has three beams. The same
 * left and right. The far ring is the forward pane's edge, some twenty-nine degrees out from the aim to either side
 * and fifteen above; from its four diagonal corners the beams come back towards the pilot, out to the picture's
 * corners, and the second ring stands at the picture's edge: nothing crosses the middle, and everything that is
 * drawn runs into depth. The tube's axis is below the eye, so that the forward pane reaches further down than up.
 * No beam lies on the middle line ahead of the second ring, above or below: looking down, the aim crosses the far
 * ring once and is then in the lower pane.
 * <p>
 * The beams are girders, not lines: a face towards the pilot, two bevels that catch the picture's light, sides going
 * out to the wall, heavier the nearer they are; where three meet there is a plate with a bolt towards each. On the
 * cage hang the consoles (PlugConsolesR66): a casing round each screen, a bezel up to its lip, arms to the nearest
 * corners of the second ring. Along the lower rim, under the seat, runs a band of colour.
 * <p>
 * Everything is built once here, in the plug's own space (the eye at the origin, -Z ahead, +Y up), from this file's
 * numbers alone: no model and no texture. The game turns it with the plug. PlugFrameMeshR66Test holds it the same
 * left and right, every pane closed, and the forward pane clear of the aim for a level look.
 */
public final class PlugFrameMeshR66
{
    /** How far ahead the forward pane is (blocks): what the boot takes for the panes' distance. */
    public static final float RADIUS = 2.5F;
    /** Corners round a ring: one every forty-five degrees from the top, clockwise as the pilot sees them. */
    static final int ROUND = 8;
    /** The rings, from the far one: its middle's z, how far its corners stand to either side of that, its half width and half height (blocks). */
    static final float[][] RINGS = {{-2.50F, .25F, 1.55F, .90F}, {-1.35F, .22F, 1.66F, 1.02F}, {-.20F, .22F, 1.70F, 1.06F}};
    /** The tube's axis, below the eye (blocks). */
    static final float AXIS = -.18F;
    /** How square the tube's section is (2 an ellipse). */
    private static final float SQUARE = 2.6F;

    /** The cage's corners: ring * ROUND + place round it. */
    public static final Vector3f[] NODES = nodes();
    /**
     * The panes, each its corners in order. 0 is the forward pane; 1 to 4 the hexagons about it (above, right, below,
     * left); 5 to 8 the hexagons behind those (upper right, lower right, lower left, upper left).
     */
    public static final int[][] PANES = panes();

    /** Colours: the beams' metal, their bevels, the plates, the bolts, the seams, the light at the forward pane's edge. */
    private static final float[] METAL = {.23F, .245F, .275F}, BEVEL = {.38F, .40F, .44F}, PLATE = {.27F, .285F, .315F},
            BOLT = {.56F, .58F, .61F}, SEAM = {.07F, .075F, .085F}, RIM = {1F, .62F, .26F};
    /** The consoles: their casing, its bezel, the dark glass of a screen, the lamp on a bezel, the arms. */
    private static final float[] CASE = {.16F, .17F, .19F}, BEZEL = {.31F, .325F, .355F}, GLASS = {.015F, .022F, .026F},
            LAMP = {1F, .62F, .20F}, ARM = {.25F, .265F, .29F};
    /** Where the picture's light comes from: ahead and above. */
    private static final Vector3f SUN = new Vector3f(.25F, .8F, -.55F).normalize();
    /** The lower rim's band, from its upper edge to its lower: orange, amber, yellow, yellow-green, green. */
    private static final float[][] SPECTRUM = {{1F, .45F, .10F}, {1F, .66F, .12F}, {.98F, .86F, .20F}, {.62F, .86F, .22F}, {.28F, .78F, .26F}};

    /**
     * Opaque vertices, the light along the forward pane's edge (drawn adding light) and the rim's band (drawn over
     * the picture): seven floats each (x y z r g b a), four to a quad.
     */
    public float[] solid = new float[7 * 4 * 1024], clear = new float[7 * 4 * 64], band = new float[7 * 4 * 64];
    public int solidCount, clearCount, bandCount;

    private final Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f(), n = new Vector3f();

    // ----- the cage's shape -----

    /** A corner that stands towards the pilot (a beam goes from it to the next ring back), not away. */
    static boolean near(int ring, int place)
    {
        return (place + ring & 1) == 1;
    }

    public static int node(int ring, int place)
    {
        return ring * ROUND + Math.floorMod(place, ROUND);
    }

    private static Vector3f[] nodes()
    {
        Vector3f[] nodes = new Vector3f[RINGS.length * ROUND];
        for (int ring = 0; ring < RINGS.length; ring++)
            for (int place = 0; place < ROUND; place++)
            {
                double angle = Math.toRadians(place * 360.0 / ROUND), sin = Math.sin(angle), cos = Math.cos(angle);
                float wide = RINGS[ring][2], high = RINGS[ring][3];
                double radius = Math.pow(Math.pow(Math.abs(sin) / wide, SQUARE) + Math.pow(Math.abs(cos) / high, SQUARE), -1.0 / SQUARE);
                nodes[ring * ROUND + place] = new Vector3f((float) (radius * sin), (float) (radius * cos) + AXIS,
                        RINGS[ring][0] + (near(ring, place) ? RINGS[ring][1] : -RINGS[ring][1]));
            }
        return nodes;
    }

    private static int[][] panes()
    {
        List<int[]> panes = new ArrayList<>();
        int[] forward = new int[ROUND];
        for (int place = 0; place < ROUND; place++) forward[place] = node(0, place);
        panes.add(forward);
        for (int ring = 0; ring + 1 < RINGS.length; ring++)
            // from the hexagon over the top (or the first to its right), clockwise
            for (int k = 0; k < ROUND / 2; k++)
            {
                int place = (ring == 0 ? ROUND - 1 : 0) + 2 * k;
                panes.add(new int[]{node(ring, place), node(ring, place + 1), node(ring, place + 2),
                        node(ring + 1, place + 2), node(ring + 1, place + 1), node(ring + 1, place)});
            }
        return panes.toArray(new int[0][]);
    }

    /** The way into the tube from a corner: square to its wall there (unit, no z). */
    public static Vector3f inward(int node)
    {
        float[] ring = RINGS[node / ROUND];
        float x = NODES[node].x, y = NODES[node].y - AXIS;
        float gx = Math.signum(x) * (float) Math.pow(Math.abs(x) / ring[2], SQUARE - 1) / ring[2];
        float gy = Math.signum(y) * (float) Math.pow(Math.abs(y) / ring[3], SQUARE - 1) / ring[3];
        return new Vector3f(-gx, -gy, 0).normalize();
    }

    /** The direction of a yaw and an elevation (degrees, to the right and up), a unit vector in the plug's space. */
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

    /** Half a beam's width (blocks) where it is: slighter far ahead, heavier towards the pilot. */
    public static float halfWidth(Vector3f at)
    {
        return Math.max(.040F, Math.min(.080F, .085F + .018F * at.z));
    }

    /** How far a beam goes out to the wall behind its face. */
    private static float deep(float halfWidth)
    {
        return .03F + 1.3F * halfWidth;
    }

    /** The cage and the consoles: build once. */
    public void build()
    {
        solidCount = clearCount = bandCount = 0;
        List<int[]> edges = edges();
        List<List<Integer>> joined = new ArrayList<>();
        for (int i = 0; i < NODES.length; i++) joined.add(new ArrayList<>());
        for (int[] edge : edges)
        {
            beam(edge[0], edge[1]);
            joined.get(edge[0]).add(edge[1]);
            joined.get(edge[1]).add(edge[0]);
        }
        for (int node = 0; node < NODES.length; node++) plate(node, joined.get(node));
        consoles();
        rims();
        rainbow();
    }

    // ----- beams -----

    /** v with its part along {@code along} (unit) taken out. */
    private static Vector3f square(Vector3f v, Vector3f along)
    {
        return v.fma(-v.dot(along), along);
    }

    /** A point of a beam's section: at p, so far to the side and so far in towards the tube's middle. */
    private static void corner(Vector3f out, Vector3f p, Vector3f side, Vector3f in, float across, float inward)
    {
        out.set(p).fma(across, side).fma(inward, in);
    }

    private void beam(int from, int to)
    {
        Vector3f p0 = NODES[from], p1 = NODES[to];
        Vector3f along = new Vector3f(p1).sub(p0).normalize();
        Vector3f in0 = square(inward(from), along).normalize(), in1 = square(inward(to), along).normalize();
        Vector3f side0 = new Vector3f(along).cross(in0).normalize(), side1 = new Vector3f(along).cross(in1).normalize();
        float w0 = halfWidth(p0), w1 = halfWidth(p1);
        // The face through the two corners, a bevel to either side of it going back, then the sides out to the wall.
        float[] across = {-1, -.6F, .6F, 1}, back = {.3F, 0, 0, .3F};
        for (int k = 0; k < 3; k++)
        {
            corner(a, p0, side0, in0, w0 * across[k], -w0 * back[k]);
            corner(b, p1, side1, in1, w1 * across[k], -w1 * back[k]);
            corner(c, p1, side1, in1, w1 * across[k + 1], -w1 * back[k + 1]);
            corner(d, p0, side0, in0, w0 * across[k + 1], -w0 * back[k + 1]);
            face(k == 1 ? METAL : BEVEL, k == 1 ? 0 : 1);
        }
        for (int s = -1; s <= 1; s += 2)
        {
            corner(a, p0, side0, in0, w0 * s, -w0 * .3F);
            corner(b, p1, side1, in1, w1 * s, -w1 * .3F);
            corner(c, p1, side1, in1, w1 * s, -deep(w1));
            corner(d, p0, side0, in0, w0 * s, -deep(w0));
            face(METAL, 2);
        }
        // Two seams across the face: the girder is lengths bolted end to end.
        for (float share : new float[]{.34F, .66F})
        {
            Vector3f p = new Vector3f(p0).lerp(p1, share), in = new Vector3f(in0).lerp(in1, share).normalize();
            Vector3f side = new Vector3f(along).cross(in).normalize();
            float w = w0 + (w1 - w0) * share, half = .006F + w * .05F;
            Vector3f q0 = new Vector3f(p).fma(-half, along), q1 = new Vector3f(p).fma(half, along);
            corner(a, q0, side, in, -w * .6F, .002F);
            corner(b, q0, side, in, w * .6F, .002F);
            corner(c, q1, side, in, w * .6F, .002F);
            corner(d, q1, side, in, -w * .6F, .002F);
            flat(SEAM, 1);
        }
    }

    // ----- plates and bolts where the beams meet -----

    private void plate(int node, List<Integer> joined)
    {
        Vector3f p = NODES[node], in = inward(node);
        float size = halfWidth(p) * 2.1F, lift = .012F;
        Vector3f e1 = square(new Vector3f(NODES[joined.get(0)]).sub(p), in).normalize(), e2 = new Vector3f(in).cross(e1).normalize();
        Vector3f[] ring = new Vector3f[6];
        for (int i = 0; i < 6; i++)
        {
            double angle = Math.toRadians(60 * i + 30);
            ring[i] = new Vector3f(p).fma(lift, in).fma(size * (float) Math.cos(angle), e1).fma(size * (float) Math.sin(angle), e2);
        }
        a.set(ring[0]); b.set(ring[1]); c.set(ring[2]); d.set(ring[3]);
        face(PLATE, 0);
        a.set(ring[3]); b.set(ring[4]); c.set(ring[5]); d.set(ring[0]);
        face(PLATE, 0);
        for (int i = 0; i < 6; i++)
        {
            a.set(ring[i]); b.set(ring[(i + 1) % 6]);
            c.set(b).fma(-lift * 2.5F, in); d.set(a).fma(-lift * 2.5F, in);
            face(PLATE, 2);
        }
        // A bolt towards each beam.
        for (int other : joined)
        {
            Vector3f to = square(new Vector3f(NODES[other]).sub(p), in).normalize(), side = new Vector3f(in).cross(to).normalize();
            Vector3f middle = new Vector3f(p).fma(lift + .003F, in).fma(size * .60F, to);
            float half = size * .13F;
            a.set(middle).fma(-half, to).fma(-half, side);
            b.set(middle).fma(half, to).fma(-half, side);
            c.set(middle).fma(half, to).fma(half, side);
            d.set(middle).fma(-half, to).fma(half, side);
            flat(BOLT, 1);
        }
    }

    // ----- the consoles: casings and arms -----

    private void consoles()
    {
        for (int id : new int[]{POWER, UNIT, COMMS, ALERTS, MAP}) casing(PlugConsolesR66.console(id));
        Vector3f from = new Vector3f();
        // The power hangs from the second ring's top corner, the warnings stand on its bottom corner: two rods each.
        for (float s : new float[]{.22F, .78F})
        {
            strut(PlugConsolesR66.point(POWER, s, -.14F, -.03F, from), NODES[node(1, 0)], .013F);
            strut(PlugConsolesR66.point(ALERTS, s, 1.30F, -.03F, from), NODES[node(1, 4)], .013F);
        }
        // The Unit's console on the second ring's lower left and left corners, the comms on its upper right and right.
        strut(PlugConsolesR66.point(UNIT, .35F, .5F, -.05F, from), NODES[node(1, 5)], .016F);
        strut(PlugConsolesR66.point(UNIT, .10F, .4F, -.05F, from), NODES[node(1, 6)], .013F);
        strut(PlugConsolesR66.point(COMMS, .65F, .5F, -.05F, from), NODES[node(1, 1)], .016F);
        strut(PlugConsolesR66.point(COMMS, .90F, .6F, -.05F, from), NODES[node(1, 2)], .013F);
        // The map as the comms, mirrored: on the upper left and left corners.
        strut(PlugConsolesR66.point(MAP, .35F, .5F, -.05F, from), NODES[node(1, 7)], .016F);
        strut(PlugConsolesR66.point(MAP, .10F, .6F, -.05F, from), NODES[node(1, 6)], .013F);
    }

    private void casing(PlugConsolesR66.Console console)
    {
        float hw = console.wide / 2, hh = console.high / 2, bezel = .016F, lip = .008F, deep = .05F;
        float[][] inner = {{-hw, hh}, {hw, hh}, {hw, -hh}, {-hw, -hh}};
        float[][] outer = {{-hw - bezel, hh + bezel}, {hw + bezel, hh + bezel}, {hw + bezel, -hh - bezel}, {-hw - bezel, -hh - bezel}};
        // The screen's dark glass, a hair behind the readout.
        on(a, console, inner[0], -.002F); on(b, console, inner[1], -.002F); on(c, console, inner[2], -.002F); on(d, console, inner[3], -.002F);
        flat(GLASS, 3);
        for (int i = 0; i < 4; i++)
        {
            int j = (i + 1) % 4;
            // The bezel, from the screen's edge up to the lip; then the casing's side, back from the lip.
            on(a, console, inner[i], 0); on(b, console, inner[j], 0); on(c, console, outer[j], lip); on(d, console, outer[i], lip);
            face(BEZEL, 1);
            on(a, console, outer[i], lip); on(b, console, outer[j], lip); on(c, console, outer[j], -deep); on(d, console, outer[i], -deep);
            face(CASE, 2);
        }
        // Its back, seen where the cabin turns far against the view.
        on(a, console, outer[0], -deep); on(b, console, outer[1], -deep); on(c, console, outer[2], -deep); on(d, console, outer[3], -deep);
        face(CASE, 2);
        // A lamp on the bezel's lower left.
        float y = -hh - bezel * .5F;
        on(a, console, new float[]{-hw + .010F, y + .004F}, lip * .5F + .001F);
        on(b, console, new float[]{-hw + .034F, y + .004F}, lip * .5F + .001F);
        on(c, console, new float[]{-hw + .034F, y - .004F}, lip * .5F + .001F);
        on(d, console, new float[]{-hw + .010F, y - .004F}, lip * .5F + .001F);
        flat(LAMP, 3);
    }

    /** A point of a console: so far right and up of its screen's middle, so far out towards the pilot. */
    private static void on(Vector3f out, PlugConsolesR66.Console console, float[] xy, float towards)
    {
        out.set(console.centre).fma(xy[0], console.right).fma(xy[1], console.up).fma(towards, console.normal);
    }

    /** A square rod from one point to another. */
    private void strut(Vector3f from, Vector3f to, float half)
    {
        Vector3f along = new Vector3f(to).sub(from).normalize();
        Vector3f u = square(Math.abs(along.y) < .9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0), along).normalize();
        Vector3f v = new Vector3f(along).cross(u).normalize();
        Vector3f[][] sides = {{u, v}, {v, new Vector3f(u).negate()}, {new Vector3f(u).negate(), new Vector3f(v).negate()}, {new Vector3f(v).negate(), u}};
        for (Vector3f[] side : sides)
        {
            a.set(from).fma(half, side[0]).fma(half, side[1]);
            b.set(to).fma(half, side[0]).fma(half, side[1]);
            c.set(to).fma(half, side[0]).fma(-half, side[1]);
            d.set(from).fma(half, side[0]).fma(-half, side[1]);
            face(ARM, 0);
        }
    }

    // ----- the picture's light at the forward pane's edge -----

    private void rims()
    {
        for (int place = 0; place < ROUND; place++)
        {
            int from = node(0, place), to = node(0, place + 1);
            Vector3f p0 = NODES[from], p1 = NODES[to], in0 = inward(from), in1 = inward(to);
            Vector3f q0 = new Vector3f(p0).fma(halfWidth(p0) * .6F, in0), q1 = new Vector3f(p1).fma(halfWidth(p1) * .6F, in1);
            glow(q0, q1, new Vector3f(q1).fma(.10F, in1), new Vector3f(q0).fma(.10F, in0), RIM, .16F, 0);
        }
    }

    // ----- the band of colour along the lower rim -----

    /** The band's distance in from the wall, at its strip'th edge. */
    static float bandInward(int strip)
    {
        return .04F + .018F * strip;
    }

    private void rainbow()
    {
        for (int place = 3; place < 5; place++)
        {
            int from = node(1, place), to = node(1, place + 1);
            Vector3f p0 = NODES[from], p1 = NODES[to], in0 = inward(from), in1 = inward(to);
            for (int strip = 0; strip < SPECTRUM.length; strip++)
            {
                float[] colour = SPECTRUM[strip];
                if (bandCount + 28 > band.length) band = Arrays.copyOf(band, band.length * 2);
                bandCount = put(band, bandCount, new Vector3f(p0).fma(bandInward(strip), in0), colour[0], colour[1], colour[2], .70F);
                bandCount = put(band, bandCount, new Vector3f(p1).fma(bandInward(strip), in1), colour[0], colour[1], colour[2], .70F);
                bandCount = put(band, bandCount, new Vector3f(p1).fma(bandInward(strip + 1), in1), colour[0], colour[1], colour[2], .70F);
                bandCount = put(band, bandCount, new Vector3f(p0).fma(bandInward(strip + 1), in0), colour[0], colour[1], colour[2], .70F);
            }
        }
    }

    // ----- faces -----

    /**
     * The quad a b c d as the face of a solid seen from the eye, shaded by the picture's light, a little lighter the
     * further ahead it is. light: 0 a face, 1 a bevel (it catches the light, with a glint), 2 a side.
     */
    private void face(float[] colour, int light)
    {
        n.set(b).sub(a).cross(new Vector3f(d).sub(a));
        if (n.lengthSquared() < 1e-12F) n.set(c).sub(b).cross(new Vector3f(a).sub(b));
        n.normalize();
        Vector3f middle = new Vector3f(a).add(b).add(c).add(d).mul(.25F);
        if (n.dot(middle) > 0) n.negate();
        float lit = Math.max(0, n.dot(SUN)), sky = .5F + .5F * n.y;
        float shade = (.50F + .28F * sky + .55F * lit) * (.80F - .116F * Math.max(-2.8F, Math.min(0, middle.z)));
        if (light == 2) shade *= .70F;
        float r = colour[0] * shade, g = colour[1] * shade, bl = colour[2] * shade;
        if (light == 1)
        {
            // The picture's light glancing off a bevel towards the eye: a little of the LCL's colour in it.
            Vector3f view = new Vector3f(middle).normalize().negate();
            Vector3f mirrored = new Vector3f(n).mul(2 * n.dot(SUN)).sub(SUN);
            float glint = (float) Math.pow(Math.max(0, mirrored.dot(view)), 10) * .50F + lit * .10F;
            r += glint * 1F; g += glint * .80F; bl += glint * .58F;
        }
        quad(a, b, c, d, Math.min(1, r), Math.min(1, g), Math.min(1, bl));
    }

    /** A quad lying on a face (a seam, a bolt, a screen's glass, a lamp): its own colour; 3 lit by itself. */
    private void flat(float[] colour, int light)
    {
        float shade = light == 3 ? 1 : .9F;
        quad(a, b, c, d, colour[0] * shade, colour[1] * shade, colour[2] * shade);
    }

    /** A see-through quad whose first edge (p0 p1) has this alpha and whose second (p2 p3) that. */
    private void glow(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float[] colour, float alpha, float far)
    {
        if (clearCount + 28 > clear.length) clear = Arrays.copyOf(clear, clear.length * 2);
        clearCount = put(clear, clearCount, p0, colour[0], colour[1], colour[2], alpha);
        clearCount = put(clear, clearCount, p1, colour[0], colour[1], colour[2], alpha);
        clearCount = put(clear, clearCount, p2, colour[0], colour[1], colour[2], far);
        clearCount = put(clear, clearCount, p3, colour[0], colour[1], colour[2], far);
    }

    private void quad(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float r, float g, float bl)
    {
        if (solidCount + 28 > solid.length) solid = Arrays.copyOf(solid, solid.length * 2);
        solidCount = put(solid, solidCount, p0, r, g, bl, 1);
        solidCount = put(solid, solidCount, p1, r, g, bl, 1);
        solidCount = put(solid, solidCount, p2, r, g, bl, 1);
        solidCount = put(solid, solidCount, p3, r, g, bl, 1);
    }

    private static int put(float[] into, int at, Vector3f p, float r, float g, float bl, float alpha)
    {
        into[at] = p.x; into[at + 1] = p.y; into[at + 2] = p.z;
        into[at + 3] = r; into[at + 4] = g; into[at + 5] = bl; into[at + 6] = alpha;
        return at + 7;
    }

    // ----- the panes, for the boot -----

    /** A pane's middle: the way to it from the eye, a unit vector in the plug's space. */
    public static Vector3f paneMiddle(int pane)
    {
        Vector3f middle = new Vector3f();
        for (int node : PANES[pane]) middle.add(NODES[node]);
        return middle.normalize();
    }

    /** A pane's corners, the ways to them from the eye: unit vectors in the plug's space, in order round it. */
    public static Vector3f[] paneCorners(int pane)
    {
        Vector3f[] corners = panePoints(pane);
        for (Vector3f corner : corners) corner.normalize();
        return corners;
    }

    /** A pane's corners where they are, in the plug's space (blocks), in order round it. */
    public static Vector3f[] panePoints(int pane)
    {
        Vector3f[] corners = new Vector3f[PANES[pane].length];
        for (int i = 0; i < corners.length; i++) corners[i] = new Vector3f(NODES[PANES[pane][i]]);
        return corners;
    }

    /**
     * A pane filled, for the boot's covering of it: triangles from its middle to each edge, so far out behind the
     * beams' faces. Vertices x y z, three to a triangle, in the plug's space.
     */
    public static float[] paneFill(int pane, float behind)
    {
        int[] nodes = PANES[pane];
        Vector3f[] at = new Vector3f[nodes.length];
        Vector3f middle = new Vector3f();
        for (int i = 0; i < nodes.length; i++)
        {
            at[i] = new Vector3f(NODES[nodes[i]]).fma(-behind, inward(nodes[i]));
            middle.add(at[i]);
        }
        middle.div(nodes.length);
        float[] out = new float[nodes.length * 9];
        for (int i = 0; i < nodes.length; i++)
        {
            Vector3f p0 = at[i], p1 = at[(i + 1) % nodes.length];
            int o = i * 9;
            out[o] = middle.x; out[o + 1] = middle.y; out[o + 2] = middle.z;
            out[o + 3] = p0.x; out[o + 4] = p0.y; out[o + 5] = p0.z;
            out[o + 6] = p1.x; out[o + 7] = p1.y; out[o + 8] = p1.z;
        }
        return out;
    }
}
