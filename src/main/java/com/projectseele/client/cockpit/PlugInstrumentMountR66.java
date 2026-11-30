package com.projectseele.client.cockpit;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Vector3f;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.COMMS;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.UNIT;
import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Place;

/** Bevelled castings around the four corner instruments. Their glass and cases share a physical plane. */
final class PlugInstrumentMountR66
{
    private static final float[][] OUTLINE = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};

    static VertexBuffer build(Place[] wall, boolean glass)
    {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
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
        band(b, p, .997F, .001F, 1.018F, .005F, 0x79807b, 0x394343);
        band(b, p, 1.018F, .005F, 1.042F, .002F, 0x384341, 0x263030);
        band(b, p, 1.042F, .002F, 1.042F, -.045F, 0x242c2c, 0x171f20);
        // Short outboard mounting ears leave the inner edge of each console free.
        for (float t : new float[]{.22F, .78F})
        {
            float s = side < 0 ? -.012F : 1.012F, outer = s + side * .23F;
            Vector3f a = p.point(s, t - .032F, -.018F, new Vector3f());
            Vector3f c = p.point(s, t + .032F, -.018F, new Vector3f());
            Vector3f e = p.point(outer, t - .032F, -.11F, new Vector3f());
            Vector3f f = p.point(outer, t + .032F, -.11F, new Vector3f());
            quad(b, a, c, f, e, 0x343c3c);
            quad(b, c, p.point(s, t + .032F, -.038F, new Vector3f()),
                    p.point(outer, t + .032F, -.13F, new Vector3f()), f, 0x202828);
        }
    }

    private static void glassVertex(BufferBuilder b, Vector3f v, float down)
    {
        b.vertex(v.x, v.y, v.z).color(20, 39, 39, Math.round(22 + down * 30)).endVertex();
    }

    private static void band(BufferBuilder b, Place p, float inner, float innerZ, float outer, float outerZ, int bright, int shade)
    {
        for (int i = 0; i < OUTLINE.length; i++)
        {
            float[] a = OUTLINE[i], c = OUTLINE[(i + 1) % OUTLINE.length];
            quad(b, corner(p, a, inner,innerZ), corner(p, c, inner,innerZ),
                    corner(p, c, outer,outerZ), corner(p, a, outer,outerZ), i == 0 || i == 3 ? bright : shade);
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
