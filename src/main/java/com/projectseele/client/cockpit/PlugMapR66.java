package com.projectseele.client.cockpit;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.projectseele.client.map.AreaMapAtlas;
import com.projectseele.client.map.AreaMapLayer;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EvaUnit01Entity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * R66: the map on its own console in the cabin (the upper left), in place of the minimap over the picture (the
 * owner, 2026-11-30: with the minimap in the cabin and the HUD's gone, the pilot is in the plug).
 * <p>
 * Where one of the project's own area maps is the map of the place (AreaMapAtlas.current: the facility's floors,
 * the GeoFront), its picture is shown, framed as the HUD's minimap framed it. Anywhere else the picture is read
 * from the world the client holds: the top block of every second column for 128 blocks round the Unit, in its map
 * colour, lighter the higher it stands, north up. That raster is anchored to the world and a little larger than
 * what is shown, so the Unit's own movement only slides the picture; a few of its rows are read afresh every tick
 * (the whole of it in a little over two seconds), and the strip a new anchor brings in is read at once.
 * <p>
 * The Unit's own mark, the Angels, the other Units and the free socket are drawn over it as shapes by
 * PlugDisplayR66, which also owns the console's window (the place's name, the Unit's coordinates).
 */
public final class PlugMapR66
{
    /** The picture's place on the map's window, in interface units: its left, its top, its side. */
    static final int LEFT = 2, TOP = 12, SIDE = 96;
    /** A mark's kind. */
    static final int ANGEL = 0, UNIT = 1, SOCKET = 2;

    /** The raster: so many texels a side, so many blocks to a texel, so many texels across the picture. */
    private static final int SIZE = 176, STEP = 2, VIEW = 128, SNAP = 16;
    /** A column the client does not hold (as NativeImage keeps colours: ABGR). */
    private static final int UNKNOWN = 0xFF14100C;

    private static final int[] pixels = new int[SIZE * SIZE], scratch = new int[SIZE * SIZE];
    private static DynamicTexture texture;
    private static ResourceKey<Level> dimension;
    private static int originX, originZ, cursor, fresh;
    private static boolean anchored;
    private static long lastTick = Long.MIN_VALUE, lastMarks = Long.MIN_VALUE;
    private static LevelChunk chunk;
    private static int chunkX, chunkZ;

    /** What the picture shows this frame. */
    private static ResourceLocation layerTexture;
    private static String label = "";
    private static double minX, minZ, perBlock;
    private static float left, top, wide, high, u0, v0, u1, v1;
    private static boolean ready;
    private static final List<double[]> marks = new ArrayList<>();

    private PlugMapR66() {}

    /** Once a frame while the console is on: where the picture is taken from, the raster kept up, the marks. */
    static void prepare(ClientLevel level, EvaUnit01Entity eva, float partial)
    {
        double x = Mth.lerp(partial, eva.xo, eva.getX()), z = Mth.lerp(partial, eva.zo, eva.getZ());
        AreaMapLayer layer = AreaMapAtlas.current(level.dimension());
        if (layer != null)
        {
            AreaMapLayer.Bounds bounds = layer.bounds(), view = layer.hudView(x, z);
            perBlock = view.fit(SIDE, SIDE);
            wide = (float) (view.width() * perBlock);
            high = (float) (view.depth() * perBlock);
            left = LEFT + (SIDE - wide) / 2;
            top = TOP + (SIDE - high) / 2;
            minX = view.minX();
            minZ = view.minZ();
            u0 = (view.minX() - bounds.minX()) / (float) bounds.width();
            u1 = (view.maxX() - bounds.minX()) / (float) bounds.width();
            v0 = (view.minZ() - bounds.minZ()) / (float) bounds.depth();
            v1 = (view.maxZ() - bounds.minZ()) / (float) bounds.depth();
            layerTexture = layer.id().equals("geofront") ? layer.texture() : layer.preview();
            label = layer.label();
        }
        else
        {
            follow(level, x, z);
            layerTexture = null;
            label = "";
            perBlock = SIDE / (double) (VIEW * STEP);
            left = LEFT;
            top = TOP;
            wide = high = SIDE;
            minX = x - VIEW * STEP / 2.0;
            minZ = z - VIEW * STEP / 2.0;
            u0 = (float) ((minX - originX) / STEP / SIZE);
            v0 = (float) ((minZ - originZ) / STEP / SIZE);
            u1 = u0 + VIEW / (float) SIZE;
            v1 = v0 + VIEW / (float) SIZE;
        }

        long tick = level.getGameTime();
        if (tick - lastMarks >= 10 || tick < lastMarks)
        {
            lastMarks = tick;
            marks.clear();
            for (Entity entity : level.entitiesForRendering())
            {
                if (entity == eva || !entity.isAlive()) continue;
                if (entity instanceof Angel) marks.add(new double[]{entity.getX(), entity.getZ(), ANGEL});
                else if (entity instanceof EvaUnit01Entity) marks.add(new double[]{entity.getX(), entity.getZ(), UNIT});
            }
            BlockPos socket = eva.umbilicalR66().nearestSocketHint();
            if (socket != null && !eva.isUmbilicalConnected()) marks.add(new double[]{socket.getX() + .5, socket.getZ() + .5, SOCKET});
        }
        ready = true;
    }

    static boolean ready() { return ready; }
    static String label() { return label; }
    static float left() { return left; }
    static float top() { return top; }
    static float wide() { return wide; }
    static float high() { return high; }
    static float u0() { return u0; }
    static float v0() { return v0; }
    static float u1() { return u1; }
    static float v1() { return v1; }
    static List<double[]> marks() { return marks; }

    /** A place of the world on the map's window, in interface units (it may lie outside the picture). */
    static float x(double worldX) { return (float) (left + (worldX - minX) * perBlock); }
    static float y(double worldZ) { return (float) (top + (worldZ - minZ) * perBlock); }

    /** The picture's texture, for the position-texture-colour shader. */
    static void bind()
    {
        if (layerTexture != null) RenderSystem.setShaderTexture(0, layerTexture);
        else RenderSystem.setShaderTexture(0, texture.getId());
    }

    // ----- the raster -----

    private static void follow(ClientLevel level, double x, double z)
    {
        if (texture == null)
        {
            texture = new DynamicTexture(SIZE, SIZE, false);
            texture.setFilter(true, false);
        }
        NativeImage image = texture.getPixels();
        if (image == null) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        chunk = null;
        int half = SIZE * STEP / 2;
        boolean elsewhere = !anchored || level.dimension() != dimension;
        if (elsewhere || Math.abs(x - originX - half) > SNAP * 1.5 || Math.abs(z - originZ - half) > SNAP * 1.5)
        {
            int newX = Math.floorDiv(Mth.floor(x) - half + SNAP / 2, SNAP) * SNAP, newZ = Math.floorDiv(Mth.floor(z) - half + SNAP / 2, SNAP) * SNAP;
            long dx = elsewhere ? SIZE : ((long) newX - originX) / STEP, dz = elsewhere ? SIZE : ((long) newZ - originZ) / STEP;
            originX = newX;
            originZ = newZ;
            dimension = level.dimension();
            anchored = true;
            if (Math.abs(dx) >= SIZE || Math.abs(dz) >= SIZE)
            {
                // Somewhere new: the scan fills it in, four times as fast until it has been round once.
                Arrays.fill(pixels, UNKNOWN);
                cursor = 0;
                fresh = SIZE;
            }
            else
            {
                System.arraycopy(pixels, 0, scratch, 0, pixels.length);
                for (int j = 0; j < SIZE; j++)
                    for (int i = 0; i < SIZE; i++)
                    {
                        int oi = i + (int) dx, oj = j + (int) dz;
                        pixels[j * SIZE + i] = oi >= 0 && oi < SIZE && oj >= 0 && oj < SIZE ? scratch[oj * SIZE + oi]
                                : sample(level, originX + i * STEP, originZ + j * STEP, at);
                    }
            }
            for (int j = 0; j < SIZE; j++)
                for (int i = 0; i < SIZE; i++) image.setPixelRGBA(i, j, pixels[j * SIZE + i]);
            texture.upload();
        }

        long tick = level.getGameTime();
        if (tick == lastTick) return;
        lastTick = tick;
        int rows = fresh > 0 ? 16 : 4;
        boolean changed = false;
        for (int n = rows * SIZE; n > 0; n--)
        {
            int i = cursor % SIZE, j = cursor / SIZE;
            int colour = sample(level, originX + i * STEP, originZ + j * STEP, at);
            if (colour != pixels[cursor])
            {
                pixels[cursor] = colour;
                image.setPixelRGBA(i, j, colour);
                changed = true;
            }
            cursor = (cursor + 1) % pixels.length;
        }
        if (fresh > 0) fresh -= rows;
        if (changed) texture.upload();
    }

    /** A column's colour on the map: its top block's map colour, lighter the higher it stands over the sea. */
    private static int sample(ClientLevel level, int x, int z, BlockPos.MutableBlockPos at)
    {
        int cx = x >> 4, cz = z >> 4;
        if (chunk == null || cx != chunkX || cz != chunkZ)
        {
            chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            chunkX = cx;
            chunkZ = cz;
        }
        if (chunk == null || chunk.isEmpty()) return UNKNOWN;
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), floor = level.getMinBuildHeight();
        MapColor colour = MapColor.NONE;
        for (int tries = 0; tries < 6 && y >= floor; tries++, y--)
        {
            colour = chunk.getBlockState(at.set(x, y, z)).getMapColor(level, at);
            if (colour != MapColor.NONE) break;
        }
        if (colour == MapColor.NONE) return UNKNOWN;
        float k = Mth.clamp(.82F + (y - level.getSeaLevel()) * .0030F, .50F, 1.18F);
        float r = (colour.col >> 16 & 255) * k, g = (colour.col >> 8 & 255) * k, b = (colour.col & 255) * k;
        // A little of the display's own green-blue over the map's colours.
        float grey = .30F * r + .59F * g + .11F * b;
        r = r * .72F + grey * .20F;
        g = g * .72F + grey * .28F;
        b = b * .72F + grey * .27F;
        return 0xFF000000 | (int) Math.min(255, b) << 16 | (int) Math.min(255, g) << 8 | (int) Math.min(255, r);
    }
}
