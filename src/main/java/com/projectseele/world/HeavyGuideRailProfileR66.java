package com.projectseele.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * How the upright launch guide rails are drawn (R66): beside a 60 m Unit the declared 0.6 m head and 0.2 m web
 * read as two thin black lines. The drawn section becomes a heavy rail: the same head in light steel, a thick
 * dark web, and a broad back flange. Only the picture changes. The head, which the rack's guide shoes wrap, keeps
 * its exact facets; everything added lies behind the head, inside the shoes' lips and clear of the shaft walls.
 * The declared steel used by the server and every check is not touched.
 *
 * <p>Section, measured from the running face of the head (b, towards the web) and across it (w):
 * head b 0..0.12, |w| 0.3 (declared); shoe lips reach b 0.16 at |w| 0.21 and more; heavy web b 0.12..0.47,
 * |w| 0.17; back flange b 0.47..0.80, |w| 0.45. The nearest shaft wall at the street exits is 0.5 m to the side
 * of the rail centre and 1.29 m behind the running face.
 */
public final class HeavyGuideRailProfileR66
{
    public static final double WEB_HALF = .17, FLANGE_HALF = .45, FLANGE_DEPTH = .33;
    public static final double[] HEAD_RGB = {.72, .75, .79}, WEB_RGB = {.20, .23, .26}, FLANGE_RGB = {.56, .60, .64};
    private static final double HEAD_WIDTH = .6, HEAD_THICK = .12, WEB_WIDTH = .2, WEB_DEPTH = .35, TOLERANCE = .03;

    private HeavyGuideRailProfileR66() {}

    /** An oriented box: centre, three unit axes and full extents along them. */
    public record Box(Vec3 centre, Vec3[] axes, double[] extents) {}

    /** The box spanned by 18-stride triangles (xyz, rgb) placed by frame, or null when they are not one box. */
    public static Box box(double[] rgb, RigidTransform frame)
    {
        if (rgb == null || rgb.length == 0 || rgb.length % 18 != 0) return null;
        var points = new ArrayList<Vec3>();
        var axes = new ArrayList<Vec3>();
        for (int i = 0; i < rgb.length; i += 18)
        {
            var a = frame.transformPoint(new Vec3(rgb[i], rgb[i + 1], rgb[i + 2]));
            var b = frame.transformPoint(new Vec3(rgb[i + 6], rgb[i + 7], rgb[i + 8]));
            var c = frame.transformPoint(new Vec3(rgb[i + 12], rgb[i + 13], rgb[i + 14]));
            points.add(a); points.add(b); points.add(c);
            var normal = b.subtract(a).cross(c.subtract(a));
            if (normal.lengthSqr() < 1e-14) continue;
            normal = normal.normalize();
            boolean known = false;
            for (var axis : axes) if (Math.abs(axis.dot(normal)) > .999) { known = true; break; }
            if (!known) axes.add(normal);
        }
        if (axes.size() != 3) return null;
        for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) if (Math.abs(axes.get(i).dot(axes.get(j))) > .01) return null;
        var centre = Vec3.ZERO;
        double[] extents = new double[3];
        for (int k = 0; k < 3; k++)
        {
            double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
            for (var p : points) { double d = p.dot(axes.get(k)); lo = Math.min(lo, d); hi = Math.max(hi, d); }
            extents[k] = hi - lo;
            centre = centre.add(axes.get(k).scale((lo + hi) / 2));
        }
        return new Box(centre, axes.toArray(Vec3[]::new), extents);
    }

    /**
     * World-space triangles (18-stride, rgb 0..1) of the heavy web and back flange for one declared head/web pair,
     * or null when the pair is not the declared rail section (it is then drawn as declared).
     */
    public static double[] section(double[] headRgb, RigidTransform headFrame, double[] webRgb, RigidTransform webFrame)
    {
        var head = box(headRgb, headFrame);var web = box(webRgb, webFrame);
        if (head == null || web == null) return null;
        Vec3 along = null, across = null, depth = null;double length = 0, webDepth = 0;
        for (int i = 0; i < 3; i++)
        {
            int match = -1;
            for (int j = 0; j < 3; j++) if (Math.abs(head.axes()[i].dot(web.axes()[j])) > .999) match = j;
            if (match < 0) return null;
            double h = head.extents()[i], w = web.extents()[match];
            if (Math.abs(h - HEAD_WIDTH) < TOLERANCE && Math.abs(w - WEB_WIDTH) < TOLERANCE) across = head.axes()[i];
            else if (Math.abs(h - HEAD_THICK) < TOLERANCE && Math.abs(w - WEB_DEPTH) < TOLERANCE) { depth = head.axes()[i]; webDepth = w; }
            // On a bend the web, a quarter metre behind the head, is a little shorter or longer than it.
            else if (Math.abs(h - w) < .01 + .05 * h) { along = head.axes()[i]; length = h; }
        }
        if (along == null || across == null || depth == null) return null;
        var offset = web.centre().subtract(head.centre());
        double back = offset.dot(depth);
        if (back < 0) { depth = depth.scale(-1); back = -back; }
        // The web only says which side of the head is its back: on twisting runs the declared web of the same
        // index sits a little along the rail from its head. The section itself is built on the head.
        if (back < .1 || back > .4 || offset.length() > 1) return null;
        var c = head.centre();double rear = HEAD_THICK / 2, half = length / 2 + .01;
        var out = new ArrayList<Double>(24 * 9 * 2);
        addBox(out, c.add(depth.scale(rear + webDepth / 2)), across, along, depth, WEB_HALF, half, webDepth / 2, WEB_RGB);
        addBox(out, c.add(depth.scale(rear + webDepth + FLANGE_DEPTH / 2)), across, along, depth, FLANGE_HALF, half, FLANGE_DEPTH / 2, FLANGE_RGB);
        double[] result = new double[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    /** A copy of 18-stride triangles with every vertex colour replaced. */
    public static double[] recolour(double[] rgb, double[] colour)
    {
        double[] copy = rgb.clone();
        for (int i = 0; i < copy.length; i += 6) { copy[i + 3] = colour[0]; copy[i + 4] = colour[1]; copy[i + 5] = colour[2]; }
        return copy;
    }

    /** An upright steel post between two corners, as triangles with their colour (x y z r g b per vertex). */
    public static double[] post(double x0, double y0, double z0, double x1, double y1, double z1, double[] colour)
    {
        var out = new ArrayList<Double>();
        addBox(out, new Vec3((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1),
                (x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2, colour);
        double[] rgb = new double[out.size()];
        for (int i = 0; i < rgb.length; i++) rgb[i] = out.get(i);
        return rgb;
    }

    /** Twelve triangles of an oriented box, each wound so its normal faces out. */
    static void addBox(List<Double> out, Vec3 centre, Vec3 u, Vec3 v, Vec3 n, double hu, double hv, double hn, double[] colour)
    {
        Vec3[] axes = {u.scale(hu), v.scale(hv), n.scale(hn)};
        for (int k = 0; k < 3; k++)
        {
            Vec3 p = axes[(k + 1) % 3], q = axes[(k + 2) % 3];
            for (int s : new int[] {-1, 1})
            {
                Vec3 f = centre.add(axes[k].scale(s));
                Vec3 a = f.subtract(p).subtract(q), b = f.add(p).subtract(q), c = f.add(p).add(q), d = f.subtract(p).add(q);
                boolean outward = p.cross(q).dot(axes[k].scale(s)) > 0;
                if (outward) { tri(out, a, b, c, colour); tri(out, a, c, d, colour); }
                else { tri(out, a, c, b, colour); tri(out, a, d, c, colour); }
            }
        }
    }

    private static void tri(List<Double> out, Vec3 a, Vec3 b, Vec3 c, double[] colour)
    {
        for (var p : new Vec3[] {a, b, c})
        {
            out.add(p.x); out.add(p.y); out.add(p.z);
            out.add(colour[0]); out.add(colour[1]); out.add(colour[2]);
        }
    }
}
