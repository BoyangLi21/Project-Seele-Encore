package com.projectseele.client;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.*;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_R8;

/**
 * R66 (12-04): which 16-block sections the real chunk renderer has, as a 3D texture a far view reads. A far face
 * gives way exactly where its block's section is meshed and inside the renderer's own distance rule (draws), and
 * nowhere else.
 * <p>
 * Before this the cavity's far faces gave way inside a box around the camera, on the assumption that real chunks
 * fill it. Embeddium draws a cylinder (OcclusionCuller.isWithinRenderDistance: the section's nearest point, in the
 * horizontal plane), so at the four diagonals a wedge up to a quarter of the render distance deep was drawn by
 * neither, for as long as the camera stayed.
 * <p>
 * One texel a section: full when the section is all air (the world itself says nothing is there) or its mesh is
 * ready, 0 while it waits or its chunk is not here. The columns around the camera are read a share a frame.
 */
public final class NativeSectionsR66
{
    /** Chunks past the render distance that the window keeps, and frames one reading of the window is spread over. */
    private static final int MARGIN = 2, FRAMES = 8;
    /** GeoFrontVerticalVisibilityR44 keeps sections up to this far above the camera, in sections with one to spare. */
    private static final int UPWARD_SECTIONS = 41;
    /** A texel of a section that is there: the texture is normalised, so a full byte reads as 1.0 in the shader. */
    static final byte THERE = (byte) 0xFF;

    private static ClientLevel level;
    private static byte[] cells;
    private static ByteBuffer upload;
    private static int side, height, minSection, scanX, scanZ, cursor;
    private static int texture, textureSide, textureHeight, originX, originZ;
    private static boolean ready;

    private NativeSectionsR66() {}

    /**
     * Embeddium 0.3.31's test for one section, with the R44 rule that keeps the cavity's roof (upward, 0 when off):
     * the nearest point of the section's box to the camera's whole-block position, less the camera's fraction.
     */
    public static boolean draws(int sectionX, int sectionY, int sectionZ, double cameraX, double cameraY, double cameraZ,
                                float range, float upward)
    {
        float x = nearest(sectionX, cameraX), y = nearest(sectionY, cameraY), z = nearest(sectionZ, cameraZ);
        if (x * x + z * z >= range * range) return false;
        return Math.abs(y) < range || (y > 0F && y < upward);
    }

    private static float nearest(int section, double camera)
    {
        int whole = (int) camera, low = section * 16 - whole, high = low + 16;
        return (low > 0 ? low : high < 0 ? high : 0) - (float) (camera - whole);
    }

    /** Where a section's texel lies in a window of the given side and height, or -1 outside it. */
    static int index(int x, int y, int z, int side, int height)
    {
        return x < 0 || y < 0 || z < 0 || x >= side || y >= height || z >= side ? -1 : x + side * (y + height * z);
    }

    /** The mask's texture, or 0 until the first reading is in. */
    public static int texture()
    {
        return ready ? texture : 0;
    }

    /** The section at the texture's first texel. */
    public static int originX() { return originX; }
    public static int originY() { return minSection; }
    public static int originZ() { return originZ; }

    /** Read a share of the window around the camera; the first reading is done whole. Render thread. */
    public static void refresh(Minecraft mc, double cameraX, double cameraY, double cameraZ)
    {
        ClientLevel now = mc.level;
        if (now == null)
        {
            level = null;
            ready = false;
            return;
        }
        int reach = mc.options.getEffectiveRenderDistance() + MARGIN, wide = 2 * reach + 1, tall = now.getSectionsCount();
        int cameraChunkX = SectionPos.blockToSectionCoord(cameraX), cameraChunkZ = SectionPos.blockToSectionCoord(cameraZ);
        boolean whole = !ready;
        if (now != level || wide != side || tall != height || cells == null)
        {
            level = now;
            side = wide;
            height = tall;
            minSection = now.getMinSection();
            cells = new byte[side * height * side];
            upload = BufferUtils.createByteBuffer(cells.length);
            ready = false;
            whole = true;
            begin(cameraChunkX, cameraChunkZ, reach);
        }
        // the window keeps one chunk to spare: a jump (a teleport, a cut of the camera) is read afresh, at once
        else if (Math.abs(cameraChunkX - (scanX + reach)) >= MARGIN || Math.abs(cameraChunkZ - (scanZ + reach)) >= MARGIN)
        {
            whole = true;
            begin(cameraChunkX, cameraChunkZ, reach);
        }
        int columns = side * side, share = whole ? columns : (columns + FRAMES - 1) / FRAMES;
        int camera = SectionPos.blockToSectionCoord(cameraY) - minSection;
        int low = Math.max(0, camera - reach), high = Math.min(height - 1, camera + Math.max(reach, UPWARD_SECTIONS + MARGIN));
        var position = new BlockPos.MutableBlockPos();
        for (int end = Math.min(columns, cursor + share); cursor < end; cursor++)
        {
            int x = cursor % side, z = cursor / side, dx = x - reach, dz = z - reach;
            if (dx * dx + dz * dz > (reach + 1) * (reach + 1)) continue;
            var chunk = now.getChunkSource().getChunkNow(scanX + x, scanZ + z);
            if (chunk == null) continue;
            for (int y = low; y <= high; y++)
            {
                boolean there = chunk.getSection(y).hasOnlyAir() || mc.levelRenderer.isChunkCompiled(
                        position.set((scanX + x) << 4, (minSection + y) << 4, (scanZ + z) << 4));
                if (there) cells[index(x, y, z, side, height)] = THERE;
            }
        }
        if (cursor < columns) return;
        upload();
        originX = scanX;
        originZ = scanZ;
        ready = true;
        begin(cameraChunkX, cameraChunkZ, reach);
    }

    private static void begin(int chunkX, int chunkZ, int reach)
    {
        java.util.Arrays.fill(cells, (byte) 0);
        scanX = chunkX - reach;
        scanZ = chunkZ - reach;
        cursor = 0;
    }

    private static void upload()
    {
        upload.clear();
        upload.put(cells).flip();
        int bound = glGetInteger(GL_TEXTURE_BINDING_3D), buffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT), row = glGetInteger(GL_UNPACK_ROW_LENGTH), image = glGetInteger(GL_UNPACK_IMAGE_HEIGHT);
        int skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS), skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS), skipImages = glGetInteger(GL_UNPACK_SKIP_IMAGES);
        try
        {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_IMAGES, 0);
            if (texture == 0) texture = glGenTextures();
            glBindTexture(GL_TEXTURE_3D, texture);
            if (textureSide != side || textureHeight != height)
            {
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_BASE_LEVEL, 0);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAX_LEVEL, 0);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
                glTexImage3D(GL_TEXTURE_3D, 0, GL_R8, side, height, side, 0, GL_RED, GL_UNSIGNED_BYTE, upload);
                textureSide = side;
                textureHeight = height;
            }
            else glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, side, height, side, GL_RED, GL_UNSIGNED_BYTE, upload);
        }
        finally
        {
            glBindTexture(GL_TEXTURE_3D, bound);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, row);
            glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, image);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_SKIP_IMAGES, skipImages);
        }
    }
}
