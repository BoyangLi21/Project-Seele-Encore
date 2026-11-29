package com.projectseele.client.map;

/**
 * A CPU raster for the command-room monitors (R66). Pixels are ABGR, the order NativeImage keeps them, so a
 * finished raster is copied into a texture as it is. Lines blend by the brighter channel, which lets a wireframe
 * cross itself without dark seams; text is a 5x7 monitor face.
 */
public final class MonitorRasterR66
{
    public final int width, height;
    public final int[] pixels;

    public MonitorRasterR66(int width, int height)
    {
        this(width, height, new int[width * height]);
    }

    /** Draws straight into an existing ABGR image (a captured broadcast frame). */
    public MonitorRasterR66(int width, int height, int[] pixels)
    {
        if (width <= 0 || height <= 0 || pixels.length != width * height)
            throw new IllegalArgumentException("raster " + width + "x" + height + " over " + pixels.length + " pixels");
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public static int abgr(int red, int green, int blue)
    {
        return 0xFF000000 | (blue & 255) << 16 | (green & 255) << 8 | red & 255;
    }

    public static int red(int abgr) { return abgr & 255; }
    public static int green(int abgr) { return abgr >> 8 & 255; }
    public static int blue(int abgr) { return abgr >> 16 & 255; }

    /** The colour at a fraction of its brightness. */
    public static int dim(int abgr, double k)
    {
        double f = Math.max(0, Math.min(1, k));
        return abgr((int) (red(abgr) * f), (int) (green(abgr) * f), (int) (blue(abgr) * f));
    }

    public void fill(int colour)
    {
        java.util.Arrays.fill(this.pixels, colour);
    }

    public int get(int x, int y)
    {
        return x < 0 || y < 0 || x >= this.width || y >= this.height ? 0 : this.pixels[y * this.width + x];
    }

    /** Overwrites, for panels and backgrounds. */
    public void fillRect(int x, int y, int w, int h, int colour)
    {
        int x0 = Math.max(0, x), y0 = Math.max(0, y), x1 = Math.min(this.width, x + w), y1 = Math.min(this.height, y + h);
        for (int py = y0; py < y1; py++)
        {
            java.util.Arrays.fill(this.pixels, py * this.width + x0, py * this.width + Math.max(x0, x1), colour);
        }
    }

    public void plot(int x, int y, int colour)
    {
        if (x < 0 || y < 0 || x >= this.width || y >= this.height) return;
        int i = y * this.width + x, old = this.pixels[i];
        this.pixels[i] = abgr(Math.max(red(old), red(colour)), Math.max(green(old), green(colour)),
                Math.max(blue(old), blue(colour)));
    }

    public void rect(int x, int y, int w, int h, int colour)
    {
        line(x, y, x + w - 1, y, colour);
        line(x, y + h - 1, x + w - 1, y + h - 1, colour);
        line(x, y, x, y + h - 1, colour);
        line(x + w - 1, y, x + w - 1, y + h - 1, colour);
    }

    public void line(double x0, double y0, double x1, double y1, int colour)
    {
        dashedLine(x0, y0, x1, y1, colour, 0, 0);
    }

    /** A line drawn {@code on} pixels then left out {@code off}; {@code on <= 0} is solid. */
    public void dashedLine(double x0, double y0, double x1, double y1, int colour, int on, int off)
    {
        if (!Double.isFinite(x0) || !Double.isFinite(y0) || !Double.isFinite(x1) || !Double.isFinite(y1)) return;
        // Liang-Barsky against the raster, so a point projected far away never costs a long loop.
        double dx = x1 - x0, dy = y1 - y0, t0 = 0, t1 = 1;
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {x0, this.width - 1 - x0, y0, this.height - 1 - y0};
        for (int i = 0; i < 4; i++)
        {
            if (p[i] == 0)
            {
                if (q[i] < 0) return;
                continue;
            }
            double r = q[i] / p[i];
            if (p[i] < 0) t0 = Math.max(t0, r);
            else t1 = Math.min(t1, r);
            if (t0 > t1) return;
        }
        double sx = x0 + dx * t0, sy = y0 + dy * t0, ex = x0 + dx * t1, ey = y0 + dy * t1;
        int steps = (int) Math.ceil(Math.max(Math.abs(ex - sx), Math.abs(ey - sy)));
        int period = on > 0 ? on + Math.max(0, off) : 0;
        int phase = (int) Math.round(Math.max(Math.abs(dx * t0), Math.abs(dy * t0)));
        for (int i = 0; i <= steps; i++)
        {
            if (period > 0 && (i + phase) % period >= on) continue;
            double t = steps == 0 ? 0 : i / (double) steps;
            plot((int) Math.round(sx + (ex - sx) * t), (int) Math.round(sy + (ey - sy) * t), colour);
        }
    }

    public void circle(double cx, double cy, double radius, int colour)
    {
        int segments = Math.max(12, (int) (radius * 0.8D));
        double px = cx + radius, py = cy;
        for (int i = 1; i <= segments; i++)
        {
            double a = i * Math.PI * 2 / segments;
            double nx = cx + Math.cos(a) * radius, ny = cy + Math.sin(a) * radius;
            line(px, py, nx, ny, colour);
            px = nx;
            py = ny;
        }
    }

    public static int textWidth(String text, int scale)
    {
        return text.isEmpty() ? 0 : text.length() * 6 * scale - scale;
    }

    /** Draws upper-case monitor text; returns the width drawn. */
    public int text(int x, int y, String text, int scale, int colour)
    {
        int cursor = x;
        for (int index = 0; index < text.length(); index++)
        {
            int[] rows = glyph(text.charAt(index));
            for (int row = 0; row < 7; row++)
            {
                for (int column = 0; column < 5; column++)
                {
                    if ((rows[row] & 1 << 4 - column) == 0) continue;
                    for (int sy = 0; sy < scale; sy++)
                        for (int sx = 0; sx < scale; sx++)
                            plot(cursor + column * scale + sx, y + row * scale + sy, colour);
                }
            }
            cursor += 6 * scale;
        }
        return cursor - x - (text.isEmpty() ? 0 : scale);
    }

    /** Text on a dark plate, so a label stays legible over the wireframe. */
    public int label(int x, int y, String text, int scale, int colour, int plate)
    {
        int w = textWidth(text, scale);
        fillRect(x - scale, y - scale, w + 2 * scale, 7 * scale + 2 * scale, plate);
        return text(x, y, text, scale, colour);
    }

    public static boolean hasGlyph(char c)
    {
        return c == ' ' || glyph(c) != UNKNOWN;
    }

    private static final int[] SPACE = new int[7];
    private static final int[] UNKNOWN = {14, 17, 1, 2, 4, 0, 4};

    static int[] glyph(char raw)
    {
        char c = Character.toUpperCase(raw);
        return switch (c)
        {
            case ' ' -> SPACE;
            case 'A' -> new int[] {14, 17, 17, 31, 17, 17, 17};
            case 'B' -> new int[] {30, 17, 17, 30, 17, 17, 30};
            case 'C' -> new int[] {14, 17, 16, 16, 16, 17, 14};
            case 'D' -> new int[] {30, 17, 17, 17, 17, 17, 30};
            case 'E' -> new int[] {31, 16, 16, 30, 16, 16, 31};
            case 'F' -> new int[] {31, 16, 16, 30, 16, 16, 16};
            case 'G' -> new int[] {14, 17, 16, 23, 17, 17, 15};
            case 'H' -> new int[] {17, 17, 17, 31, 17, 17, 17};
            case 'I' -> new int[] {14, 4, 4, 4, 4, 4, 14};
            case 'J' -> new int[] {7, 2, 2, 2, 2, 18, 12};
            case 'K' -> new int[] {17, 18, 20, 24, 20, 18, 17};
            case 'L' -> new int[] {16, 16, 16, 16, 16, 16, 31};
            case 'M' -> new int[] {17, 27, 21, 21, 17, 17, 17};
            case 'N' -> new int[] {17, 17, 25, 21, 19, 17, 17};
            case 'O' -> new int[] {14, 17, 17, 17, 17, 17, 14};
            case 'P' -> new int[] {30, 17, 17, 30, 16, 16, 16};
            case 'Q' -> new int[] {14, 17, 17, 17, 21, 18, 13};
            case 'R' -> new int[] {30, 17, 17, 30, 20, 18, 17};
            case 'S' -> new int[] {15, 16, 16, 14, 1, 1, 30};
            case 'T' -> new int[] {31, 4, 4, 4, 4, 4, 4};
            case 'U' -> new int[] {17, 17, 17, 17, 17, 17, 14};
            case 'V' -> new int[] {17, 17, 17, 17, 17, 10, 4};
            case 'W' -> new int[] {17, 17, 17, 21, 21, 21, 10};
            case 'X' -> new int[] {17, 17, 10, 4, 10, 17, 17};
            case 'Y' -> new int[] {17, 17, 17, 10, 4, 4, 4};
            case 'Z' -> new int[] {31, 1, 2, 4, 8, 16, 31};
            case '0' -> new int[] {14, 17, 19, 21, 25, 17, 14};
            case '1' -> new int[] {4, 12, 4, 4, 4, 4, 14};
            case '2' -> new int[] {14, 17, 1, 2, 4, 8, 31};
            case '3' -> new int[] {31, 2, 4, 2, 1, 17, 14};
            case '4' -> new int[] {2, 6, 10, 18, 31, 2, 2};
            case '5' -> new int[] {31, 16, 30, 1, 1, 17, 14};
            case '6' -> new int[] {6, 8, 16, 30, 17, 17, 14};
            case '7' -> new int[] {31, 1, 2, 4, 8, 8, 8};
            case '8' -> new int[] {14, 17, 17, 14, 17, 17, 14};
            case '9' -> new int[] {14, 17, 17, 15, 1, 2, 12};
            case '-' -> new int[] {0, 0, 0, 31, 0, 0, 0};
            case '/' -> new int[] {1, 1, 2, 4, 8, 16, 16};
            case '.' -> new int[] {0, 0, 0, 0, 0, 12, 12};
            case ':' -> new int[] {0, 12, 12, 0, 12, 12, 0};
            case '%' -> new int[] {24, 25, 2, 4, 8, 19, 3};
            case '+' -> new int[] {0, 4, 4, 31, 4, 4, 0};
            case '(' -> new int[] {2, 4, 8, 8, 8, 4, 2};
            case ')' -> new int[] {8, 4, 2, 2, 2, 4, 8};
            case '[' -> new int[] {14, 8, 8, 8, 8, 8, 14};
            case ']' -> new int[] {14, 2, 2, 2, 2, 2, 14};
            case '#' -> new int[] {10, 10, 31, 10, 31, 10, 10};
            case '=' -> new int[] {0, 0, 31, 0, 31, 0, 0};
            case '>' -> new int[] {8, 4, 2, 1, 2, 4, 8};
            case '<' -> new int[] {2, 4, 8, 16, 8, 4, 2};
            case ',' -> new int[] {0, 0, 0, 0, 12, 4, 8};
            case '\'' -> new int[] {4, 4, 8, 0, 0, 0, 0};
            case '!' -> new int[] {4, 4, 4, 4, 4, 0, 4};
            case '*' -> new int[] {0, 4, 21, 14, 21, 4, 0};
            case '_' -> new int[] {0, 0, 0, 0, 0, 0, 31};
            case '|' -> new int[] {4, 4, 4, 4, 4, 4, 4};
            default -> UNKNOWN;
        };
    }
}
