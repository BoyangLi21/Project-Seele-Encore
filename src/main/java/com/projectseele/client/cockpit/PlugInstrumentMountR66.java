package com.projectseele.client.cockpit;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Vector3f;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.COMMS;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.POWER;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.UNIT;
import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Place;

/** Bevelled castings around the five instrument bays. Their glass and cases share a physical plane. */
final class PlugInstrumentMountR66
{
    private static final float[][] OUTLINE = {{.05F, 0}, {.95F, 0}, {1, .08F}, {1, .92F},
            {.95F, 1}, {.05F, 1}, {0, .92F}, {0, .08F}};

    static VertexBuffer build(Place[] wall, boolean glass)
    {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bay(b, wall[POWER], 0, glass);
        bay(b, wall[UNIT], -1, glass);
        bay(b, wall[UNIT].mirror(), 1, glass);
        bay(b, wall[COMMS], 1, glass);
        bay(b, wall[COMMS].mirror(), -1, glass);
        VertexBuffer result = new VertexBuffer(VertexBuffer.Usage.STATIC);
        result.bind();
        result.upload(b.end());
        VertexBuffer.unbind();
        return result;
    }

    private static void bay(BufferBuilder b, Place p, int side, boolean glass)
    {
        if (glass)
        {
            // A smoked anti-glare cover is visible even with the emitters off. It shares
            // the bevel's outline; the bright world is still visible through an idle bay.
            Vector3f centre = p.point(.5F, .5F, -.010F, new Vector3f());
            for (int i = 0; i < OUTLINE.length; i++)
            {
                float[] a = OUTLINE[i], e = OUTLINE[(i + 1) % OUTLINE.length];
                glassVertex(b, centre, .5F);
                glassVertex(b, corner(p, a, 1.04F, -.010F), a[1]);
                glassVertex(b, corner(p, e, 1.04F, -.010F), e[1]);
                glassVertex(b, centre, .5F);
            }
            return;
        }
        // Outer edges project toward the seat; the glass sits down in the chamfer.
        band(b, p, .985F, .002F, 1.07F, .012F, 0x596562, 0x242e31);
        band(b, p, 1.07F, .012F, 1.14F, .006F, 0x424c4a, 0x323a39);
        band(b, p, 1.14F, .006F, 1.19F, -.057F, 0x283130, 0x161e20);
        // Two ribs connect the casting to the canopy. The upper mount hangs from its crown.
        for (float along : new float[]{.19F, .81F})
        {
            float s = side == 0 ? along : side < 0 ? -.04F : 1.04F;
            float t = side == 0 ? -.04F : along;
            float outerS = s + side * .64F, outerT = side == 0 ? t - .88F : t;
            float ds = side == 0 ? .037F : 0, dt = side == 0 ? 0 : .055F;
            Vector3f a = p.point(s - ds, t - dt, -.030F, new Vector3f()), c = p.point(s + ds, t + dt, -.030F, new Vector3f());
            Vector3f e = p.point(outerS - ds, outerT - dt, -.26F, new Vector3f()), f = p.point(outerS + ds, outerT + dt, -.26F, new Vector3f());
            quad(b, a, c, f, e, 0x404a48);
            quad(b, c, p.point(s + ds, t + dt, -.061F, new Vector3f()), p.point(outerS + ds, outerT + dt, -.30F, new Vector3f()), f, 0x202829);
        }
    }

    private static void glassVertex(BufferBuilder b, Vector3f v, float down)
    {
        b.vertex(v.x, v.y, v.z).color(20, 39, 39, Math.round(58 + down * 66)).endVertex();
    }

    private static void band(BufferBuilder b, Place p, float inner, float innerZ, float outer, float outerZ, int bright, int shade)
    {
        for (int i = 0; i < OUTLINE.length; i++)
        {
            float[] a = OUTLINE[i], c = OUTLINE[(i + 1) % OUTLINE.length];
            quad(b, corner(p, a, inner,innerZ), corner(p, c, inner,innerZ),
                    corner(p, c, outer,outerZ), corner(p, a, outer,outerZ), i == 0 || i == 1 || i == 7 ? bright : shade);
        }
    }

    private static Vector3f corner(Place p, float[] coord, float size, float z)
    {
        return p.point(.5F + (coord[0] - .5F) * size, .5F + (coord[1] - .5F) * size, z, new Vector3f());
    }

    private static void quad(BufferBuilder b, Vector3f a, Vector3f c, Vector3f e, Vector3f f, int rgb)
    {
        for (Vector3f p : new Vector3f[]{a, c, e, f})
            b.vertex(p.x, p.y, p.z).color(rgb >> 16, rgb >> 8 & 255, rgb & 255, 255).endVertex();
    }
}
