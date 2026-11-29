package com.projectseele.client.cockpit;

import java.util.Arrays;

/**
 * R66: the aim on the plug's display. Not a cross on the screen: on the forward pane, over the outside, a dot where
 * the Unit looks and a bundle of thin guide curves that come down from a scale above it and close in on the dot,
 * the scale's figures across the top (60 and 10 either side of a centre line). Thin dark strokes with a faint light
 * edge, so that they read on a bright sky and on a dark street alike; no box round any of it. Our own drawing of the
 * idea, from these numbers alone.
 * <p>
 * It belongs to the view, not to the plug: it marks where the shot goes, which is where the view looks. Built in the
 * view's own space on the plane {@link #DISTANCE} ahead of the eye, in screen pixels (one pixel is
 * {@code pixel} blocks there), so that its strokes stay a pixel or two wide at any resolution.
 */
public final class PlugAimScaleR66
{
    /** The plane it lies on (blocks ahead of the eye): about the frame's distance. */
    public static final float DISTANCE = 1.55F;
    private static final float DARK_R = .05F, DARK_G = .07F, DARK_B = .06F, EDGE_R = 1F, EDGE_G = .86F, EDGE_B = .62F;
    /** The curves' tops across the scale (pixels from the middle at a 1080 pixel high picture) and its height. */
    private static final float[] TOPS = {-74, -36, 0, 36, 74};
    private static final float RISE = 92, LABELS = 108;

    /** Quads, seven floats a vertex (x y z r g b a), four to a quad. */
    public float[] quads = new float[7 * 4 * 512];
    public int count;

    /**
     * @param pixel the size of a screen pixel on the plane, blocks
     * @param size  how large it is drawn: 1 at a 1080 pixel high picture
     * @param alpha how much of it shows
     */
    public void build(float pixel, float size, float alpha)
    {
        count = 0;
        if (alpha <= .01F) return;
        float unit = pixel * size, stroke = Math.max(1.2F, 1.3F * size) * pixel, edge = stroke + 2 * pixel;
        // Twice: the light edge under, the dark stroke over it.
        for (int pass = 0; pass < 2; pass++)
        {
            boolean dark = pass == 1;
            float width = dark ? stroke : edge, a = dark ? .82F * alpha : .20F * alpha;
            float r = dark ? DARK_R : EDGE_R, g = dark ? DARK_G : EDGE_G, b = dark ? DARK_B : EDGE_B;
            // The curves: from the scale down into the dot, each bending in towards the middle as it falls.
            for (float top : TOPS)
            {
                float x0 = top * unit, y0 = RISE * unit, x1 = top * .05F * unit, y1 = 9 * unit, cx = top * .78F * unit, cy = 26 * unit;
                float px = x0, py = y0;
                int steps = 14;
                for (int i = 1; i <= steps; i++)
                {
                    float t = (float) i / steps, s = 1 - t;
                    float qx = s * s * x0 + 2 * s * t * cx + t * t * x1, qy = s * s * y0 + 2 * s * t * cy + t * t * y1;
                    line(px, py, qx, qy, width, r, g, b, a);
                    px = qx; py = qy;
                }
            }
            // The centre line of the scale and its short ticks, and the dot.
            line(0, (RISE + 2) * unit, 0, (LABELS + 10) * unit, width, r, g, b, a);
            for (float top : TOPS)
                if (top != 0) line(top * unit, (RISE + 2) * unit, top * unit, (RISE + 7) * unit, width, r, g, b, a);
            dot(0, 0, (dark ? 2.6F : 3.6F) * unit, r, g, b, a);
            // The figures: 60 10 | 10 60.
            float high = 9 * unit;
            digits(TOPS[0] * unit, LABELS * unit, high, width, new int[]{6, 0}, r, g, b, a);
            digits(TOPS[1] * unit, LABELS * unit, high, width, new int[]{1, 0}, r, g, b, a);
            digits(TOPS[3] * unit, LABELS * unit, high, width, new int[]{1, 0}, r, g, b, a);
            digits(TOPS[4] * unit, LABELS * unit, high, width, new int[]{6, 0}, r, g, b, a);
        }
    }

    /** The seven segments of each figure: a b c d e f g, from the top clockwise and the middle. */
    private static final int[] SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    /** Figures centred on (x, y), each {@code high} tall and half as wide. */
    private void digits(float x, float y, float high, float width, int[] figures, float r, float g, float b, float a)
    {
        float wide = high * .5F, gap = high * .3F, total = figures.length * wide + (figures.length - 1) * gap;
        float left = x - total / 2, bottom = y - high / 2;
        for (int i = 0; i < figures.length; i++)
        {
            float x0 = left + i * (wide + gap), x1 = x0 + wide, y0 = bottom, y1 = bottom + high / 2, y2 = bottom + high;
            int lit = SEGMENTS[figures[i]];
            if ((lit & 1) != 0) line(x0, y2, x1, y2, width, r, g, b, a);
            if ((lit & 2) != 0) line(x1, y2, x1, y1, width, r, g, b, a);
            if ((lit & 4) != 0) line(x1, y1, x1, y0, width, r, g, b, a);
            if ((lit & 8) != 0) line(x0, y0, x1, y0, width, r, g, b, a);
            if ((lit & 16) != 0) line(x0, y1, x0, y0, width, r, g, b, a);
            if ((lit & 32) != 0) line(x0, y2, x0, y1, width, r, g, b, a);
            if ((lit & 64) != 0) line(x0, y1, x1, y1, width, r, g, b, a);
        }
    }

    /** A stroke from one point to another (x right, y up, blocks on the plane), so wide. */
    private void line(float x0, float y0, float x1, float y1, float width, float r, float g, float b, float a)
    {
        float dx = x1 - x0, dy = y1 - y0, length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-7F) return;
        // Run on by half the width at both ends so that joined strokes meet without a notch.
        float ux = dx / length * width * .5F, uy = dy / length * width * .5F, nx = -uy, ny = ux;
        quad(x0 - ux + nx, y0 - uy + ny, x1 + ux + nx, y1 + uy + ny, x1 + ux - nx, y1 + uy - ny, x0 - ux - nx, y0 - uy - ny, r, g, b, a);
    }

    private void dot(float x, float y, float radius, float r, float g, float b, float a)
    {
        int sides = 10;
        for (int i = 0; i < sides; i++)
        {
            double t0 = Math.PI * 2 * i / sides, t1 = Math.PI * 2 * (i + 1) / sides;
            quad(x, y, x + radius * (float) Math.cos(t0), y + radius * (float) Math.sin(t0),
                    x + radius * (float) Math.cos(t1), y + radius * (float) Math.sin(t1), x, y, r, g, b, a);
        }
    }

    private void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, float r, float g, float b, float a)
    {
        if (count + 28 > quads.length) quads = Arrays.copyOf(quads, quads.length * 2);
        float z = -DISTANCE;
        float[] xs = {x0, x1, x2, x3}, ys = {y0, y1, y2, y3};
        for (int i = 0; i < 4; i++)
        {
            quads[count++] = xs[i]; quads[count++] = ys[i]; quads[count++] = z;
            quads[count++] = r; quads[count++] = g; quads[count++] = b; quads[count++] = a;
        }
    }
}
