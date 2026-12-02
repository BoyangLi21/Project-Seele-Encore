package com.projectseele.client.cinema;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.projectseele.ProjectSeele;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * One shot's frames: read back from the main render target (the final picture, shader pack included) through a ring
 * of pixel buffers, so the read of one frame overlaps the drawing of the next, then piped raw into ffmpeg on a thread
 * of its own. The same thread measures how much each frame differs from the one before (a duplicate frame measures
 * 0) and lays sixteen evenly spaced frames out as a contact sheet.
 */
final class CinemaRecorder
{
    private static final int RING = 3, POOL = 6, SHEET_COLUMNS = 4, SHEET_TILES = 16, TILE_WIDTH = 480, GUTTER = 4;
    private static final byte[] END = new byte[0];

    private final CinemaShotList list;
    private final String id;
    private final int frames;
    private final Path mp4, sheetFile, logFile;
    private int width, height, size;
    private final int[] pbo = new int[RING];
    private final int[] pboFrame = {-1, -1, -1};
    private int issued;
    private Process ffmpeg;
    private OutputStream pipe;
    private Thread writer;
    private final BlockingQueue<byte[]> free = new ArrayBlockingQueue<>(POOL);
    private final BlockingQueue<Object[]> queue = new ArrayBlockingQueue<>(POOL);
    private volatile String failure;
    private final double[] diff;
    private final double[] changed;
    private BufferedImage sheet;
    private int tileHeight;
    private int[] previousLuma;

    CinemaRecorder(CinemaShotList list, String id, int frames)
    {
        this.list = list;
        this.id = id;
        this.frames = frames;
        this.mp4 = list.out.resolve(id + ".mp4");
        this.sheetFile = list.out.resolve(id + "_contact.jpg");
        this.logFile = list.out.resolve(id + ".ffmpeg.log");
        this.diff = new double[frames];
        this.changed = new double[frames];
    }

    String failure()
    {
        return failure;
    }

    double diff(int frame)
    {
        return frame < diff.length ? diff[frame] : Double.NaN;
    }

    double changed(int frame)
    {
        return frame < changed.length ? changed[frame] : Double.NaN;
    }

    /** Main thread, before the first frame: the capture is the render target's size, scaled to the list's if they differ. */
    void begin(RenderTarget target) throws IOException
    {
        width = target.width;
        height = target.height;
        size = width * height * 4;
        Files.createDirectories(list.out);
        List<String> command = new ArrayList<>(List.of(list.ffmpeg.toString(), "-hide_banner", "-loglevel", "warning", "-y",
                "-f", "rawvideo", "-pix_fmt", "rgba", "-s", width + "x" + height, "-framerate", Integer.toString(list.fps), "-i", "pipe:0",
                "-an", "-vf", "vflip,scale=" + list.width + ":" + list.height + ":flags=lanczos:out_color_matrix=bt709:out_range=tv,format=yuv420p,"
                        + "setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709"));
        command.addAll(list.encoderArgs());
        command.addAll(List.of("-movflags", "+faststart", mp4.toString()));
        ProjectSeele.LOGGER.info("CINEMA ffmpeg: {}", String.join(" ", command));
        ffmpeg = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(logFile.toFile()).start();
        pipe = ffmpeg.getOutputStream();
        for (int i = 0; i < POOL; i++) free.add(new byte[size]);
        tileHeight = Math.max(1, Math.round(TILE_WIDTH * height / (float) width));
        int rows = (SHEET_TILES + SHEET_COLUMNS - 1) / SHEET_COLUMNS;
        sheet = new BufferedImage(SHEET_COLUMNS * TILE_WIDTH + (SHEET_COLUMNS + 1) * GUTTER, rows * tileHeight + (rows + 1) * GUTTER, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < RING; i++)
        {
            pbo[i] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        writer = new Thread(this::write, "SEELE cinema writer " + id);
        writer.setDaemon(true);
        writer.start();
    }

    boolean sameSize(RenderTarget target)
    {
        return target.width == width && target.height == height;
    }

    /** Main thread, once the frame is drawn: starts its read; hands on the frame read two frames ago. */
    void capture(RenderTarget target) throws InterruptedException
    {
        int slot = issued % RING;
        if (pboFrame[slot] >= 0) collect(slot);
        int readFrame = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[slot]);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFrame);
        pboFrame[slot] = issued++;
    }

    private void collect(int slot) throws InterruptedException
    {
        byte[] pixels = free.take();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[slot]);
        ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, size, GL30.GL_MAP_READ_BIT);
        if (mapped != null)
        {
            mapped.get(pixels, 0, size);
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        }
        else failure = "pixel buffer map failed at frame " + pboFrame[slot];
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        queue.put(new Object[] {pboFrame[slot], pixels});
        pboFrame[slot] = -1;
    }

    /** Main thread, after the last frame: hands on the frames still in flight; the rest finishes in the background. */
    CompletableFuture<Void> finish(String csv) throws InterruptedException
    {
        for (int k = 0; k < RING; k++)
        {
            int oldest = -1;
            for (int s = 0; s < RING; s++)
                if (pboFrame[s] >= 0 && (oldest < 0 || pboFrame[s] < pboFrame[oldest])) oldest = s;
            if (oldest < 0) break;
            collect(oldest);
        }
        releaseBuffers();
        queue.put(new Object[] {-1, END});
        return CompletableFuture.runAsync(() -> close(csv));
    }

    void abort()
    {
        releaseBuffers();
        queue.offer(new Object[] {-1, END});
        if (ffmpeg != null) ffmpeg.destroyForcibly();
    }

    private void releaseBuffers()
    {
        for (int i = 0; i < RING; i++)
            if (pbo[i] != 0)
            {
                GL15.glDeleteBuffers(pbo[i]);
                pbo[i] = 0;
            }
    }

    private void close(String csv)
    {
        try
        {
            writer.join(TimeUnit.MINUTES.toMillis(5));
            try { pipe.close(); } catch (IOException ignored) {}
            if (!ffmpeg.waitFor(5, TimeUnit.MINUTES)) { ffmpeg.destroyForcibly(); failure = "ffmpeg did not finish"; }
            else if (ffmpeg.exitValue() != 0 && failure == null) failure = "ffmpeg exit " + ffmpeg.exitValue() + " (see " + logFile + ")";
            javax.imageio.ImageIO.write(sheet, "jpg", sheetFile.toFile());
            StringBuilder out = new StringBuilder();
            String[] lines = csv.split("\n", -1);
            for (int i = 0; i < lines.length; i++)
            {
                if (lines[i].isEmpty()) continue;
                out.append(lines[i]);
                if (i == 0) out.append(",pixel_diff,changed_fraction");
                else out.append(String.format(java.util.Locale.ROOT, ",%.4f,%.5f", diff(i - 1), changed(i - 1)));
                out.append('\n');
            }
            Files.writeString(list.out.resolve(id + ".frames.csv"), out, StandardCharsets.UTF_8);
            ProjectSeele.LOGGER.info("CINEMA shot {} written: {} ({} frames{})", id, mp4, frames, failure == null ? "" : ", FAILED: " + failure);
        }
        catch (Exception problem)
        {
            ProjectSeele.LOGGER.error("CINEMA shot {} could not be finished", id, problem);
        }
    }

    private void write()
    {
        try
        {
            while (true)
            {
                Object[] item = queue.take();
                byte[] pixels = (byte[]) item[1];
                if (pixels == END) return;
                int frame = (Integer) item[0];
                if (failure == null || !failure.startsWith("ffmpeg"))
                {
                    try { pipe.write(pixels, 0, size); }
                    catch (IOException broken) { failure = "ffmpeg pipe closed at frame " + frame + " (see " + logFile + ")"; }
                }
                measure(frame, pixels);
                free.offer(pixels);
            }
        }
        catch (InterruptedException stopped)
        {
            Thread.currentThread().interrupt();
        }
    }

    /** Mean absolute difference of 8x8-block luma against the frame before, and the share of blocks that moved. */
    private void measure(int frame, byte[] pixels)
    {
        int bw = width / 8, bh = height / 8;
        int[] luma = new int[bw * bh];
        for (int by = 0; by < bh; by++)
            for (int bx = 0; bx < bw; bx++)
            {
                int sum = 0;
                for (int y = by * 8; y < by * 8 + 8; y += 2)
                {
                    int row = y * width * 4;
                    for (int x = bx * 8; x < bx * 8 + 8; x += 2)
                    {
                        int i = row + x * 4;
                        sum += (pixels[i] & 255) + 2 * (pixels[i + 1] & 255) + (pixels[i + 2] & 255);
                    }
                }
                luma[by * bw + bx] = sum;
            }
        if (frame < diff.length)
        {
            if (previousLuma == null) { diff[frame] = Double.NaN; changed[frame] = Double.NaN; }
            else
            {
                long total = 0;
                int moved = 0;
                for (int i = 0; i < luma.length; i++)
                {
                    int d = Math.abs(luma[i] - previousLuma[i]);
                    total += d;
                    if (d > 64) moved++;
                }
                // 16 samples x (r + 2g + b) per block: back to 0..255.
                diff[frame] = total / (double) luma.length / 64.0;
                changed[frame] = moved / (double) luma.length;
            }
        }
        previousLuma = luma;
        int tile = tileFor(frame);
        if (tile >= 0) drawTile(tile, pixels);
    }

    private int tileFor(int frame)
    {
        for (int k = 0; k < SHEET_TILES; k++)
            if (Math.round(k * (frames - 1) / (double) (SHEET_TILES - 1)) == frame) return k;
        return -1;
    }

    private void drawTile(int tile, byte[] pixels)
    {
        int ox = GUTTER + (tile % SHEET_COLUMNS) * (TILE_WIDTH + GUTTER), oy = GUTTER + (tile / SHEET_COLUMNS) * (tileHeight + GUTTER);
        for (int ty = 0; ty < tileHeight; ty++)
        {
            int y0 = ty * height / tileHeight, y1 = Math.max(y0 + 1, (ty + 1) * height / tileHeight);
            for (int tx = 0; tx < TILE_WIDTH; tx++)
            {
                int x0 = tx * width / TILE_WIDTH, x1 = Math.max(x0 + 1, (tx + 1) * width / TILE_WIDTH);
                int r = 0, g = 0, b = 0, n = 0;
                for (int y = y0; y < y1; y++)
                    for (int x = x0; x < x1; x++)
                    {
                        int i = (y * width + x) * 4;
                        r += pixels[i] & 255;
                        g += pixels[i + 1] & 255;
                        b += pixels[i + 2] & 255;
                        n++;
                    }
                // Rows come bottom-up from OpenGL.
                sheet.setRGB(ox + tx, oy + tileHeight - 1 - ty, (r / n) << 16 | (g / n) << 8 | (b / n));
            }
        }
    }
}
