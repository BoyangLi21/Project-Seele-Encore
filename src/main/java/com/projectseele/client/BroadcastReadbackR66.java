package com.projectseele.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/**
 * R66 switch {@code broadcastAsyncReadback}: the broadcast frame is copied into a pixel buffer on the graphics card
 * behind a fence and collected at the start of a later render tick, once the card has finished it. Read at once
 * (Screenshot.takeScreenshot), the render thread waits for the card to finish the whole broadcast pass, with the
 * shader pack's pipeline on top of the frame before it.
 */
final class BroadcastReadbackR66
{
    /** A frame the card never finishes is given up, so the broadcast is not stuck in flight. */
    private static final long GIVE_UP_NANOS = 2_000_000_000L;

    record Frame(int generation, String[] captions, boolean local) { }

    private static int buffer, bufferBytes, width, height;
    private static long fence, issuedNanos;
    private static Frame pending;

    private BroadcastReadbackR66() {}

    static void issue(RenderTarget target, Frame frame)
    {
        drop();
        width = target.width;
        height = target.height;
        int bytes = width * height * 4;
        if (buffer == 0) buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        if (bytes != bufferBytes)
        {
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
            bufferBytes = bytes;
        }
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        RenderSystem.bindTexture(target.getColorTextureId());
        // BGRA as 8_8_8_8_REV reads back as one native int per pixel, 0xAARRGGBB, the order getPixelsRGBA gives.
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL11.glFlush();
        issuedNanos = System.nanoTime();
        pending = frame;
    }

    /** At the start of each render tick: hands a finished frame to the encoder. */
    static void poll()
    {
        if (fence == 0L) return;
        int status = GL32.glClientWaitSync(fence, 0, 0L);
        if (status == GL32.GL_TIMEOUT_EXPIRED)
        {
            if (System.nanoTime() - issuedNanos > GIVE_UP_NANOS)
            {
                drop();
                EvaCommandFeedClient.broadcastDropped();
            }
            return;
        }
        GL32.glDeleteSync(fence);
        fence = 0L;
        Frame frame = pending;
        pending = null;
        if (status == GL32.GL_WAIT_FAILED || frame == null)
        {
            EvaCommandFeedClient.broadcastDropped();
            return;
        }
        long started = System.nanoTime();
        int[] pixels = new int[width * height];
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, bufferBytes, GL30.GL_MAP_READ_BIT);
        if (mapped != null)
        {
            IntBuffer rows = mapped.order(ByteOrder.nativeOrder()).asIntBuffer();
            // The texture's rows run bottom up.
            for (int row = 0; row < height; row++)
            {
                rows.position(row * width);
                rows.get(pixels, (height - 1 - row) * width, width);
            }
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        BattleMapClientR66.collectCost(System.nanoTime() - started);
        if (mapped == null)
        {
            EvaCommandFeedClient.broadcastDropped();
            return;
        }
        EvaCommandFeedClient.sendBroadcast(frame.generation(), pixels, width, height, frame.captions(), frame.local());
    }

    private static void drop()
    {
        if (fence != 0L) GL32.glDeleteSync(fence);
        fence = 0L;
        pending = null;
    }
}
