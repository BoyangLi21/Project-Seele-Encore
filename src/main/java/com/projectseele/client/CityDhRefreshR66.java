package com.projectseele.client;

import java.lang.reflect.Method;
import java.util.ArrayDeque;

import com.projectseele.ProjectSeele;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Owner 12-09: just after Tokyo-3 rose the far city was the skyline's flat shells, off the colour of the near city,
 * and only became Distant Horizons' towers once the player had been in the city. DH keeps what it last read of a
 * chunk, and it last read the city while the towers were down. In a single-player world the server's chunks hold
 * the standing towers, so they are handed to DH (its API overwriteChunkDataAsync) a few per tick; DH then builds
 * them like any chunk it loads, and FarTowersR66 takes the towers back from the shells. A multiplayer client has no
 * server chunks and keeps the shells until it comes near.
 */
final class CityDhRefreshR66
{
    /** Chunks read and handed over per server tick: each may be loaded from disk on the server thread. */
    private static final int PER_TICK = 4;
    private static boolean failed;

    private CityDhRefreshR66() {}

    /**
     * Hands the chunks under the given footprints (x0, z0, x1, z1 inclusive, in blocks) to DH. Returns false when it
     * cannot (no integrated server, no DH), so the caller does not ask again for this rest.
     */
    static boolean request(ClientLevel world, int[][] footprints)
    {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null || failed || footprints.length == 0) return false;
        Object repo, proxy;
        Method overwrite, levels, wrapped;
        try
        {
            Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
            repo = delayed.getField("terrainRepo").get(null);
            proxy = delayed.getField("worldProxy").get(null);
            if (repo == null || proxy == null) return false;
            Class<?> wrapper = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper");
            overwrite = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo")
                    .getMethod("overwriteChunkDataAsync", wrapper, Object[].class);
            levels = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy").getMethod("getAllLoadedLevelWrappers");
            wrapped = Class.forName("com.seibel.distanthorizons.api.interfaces.IDhApiUnsafeWrapper").getMethod("getWrappedMcObject");
        }
        catch (ReflectiveOperationException | LinkageError absent)
        {
            failed = true;
            return false;
        }
        java.util.LinkedHashSet<Long> chunks = new java.util.LinkedHashSet<>();
        for (int[] f : footprints)
            for (int cx = f[0] >> 4; cx <= f[2] >> 4; cx++)
                for (int cz = f[1] >> 4; cz <= f[3] >> 4; cz++) chunks.add(ChunkPos.asLong(cx, cz));
        ArrayDeque<Long> queue = new ArrayDeque<>(chunks);
        ResourceKey<Level> dimension = world.dimension();
        int total = queue.size();
        ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: handing {} city chunks to Distant Horizons from the server", total);
        Runnable step = new Runnable()
        {
            private Object dhLevel;
            private int done, refused;

            @Override
            public void run()
            {
                ServerLevel level = server.getLevel(dimension);
                if (level == null) return;
                try
                {
                    if (dhLevel == null)
                    {
                        for (Object candidate : (Iterable<?>) levels.invoke(proxy))
                            if (wrapped.invoke(candidate) == level) dhLevel = candidate;
                        if (dhLevel == null)
                        {
                            ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: Distant Horizons has no level for {}; shells stay", dimension.location());
                            return;
                        }
                    }
                    for (int n = 0; n < PER_TICK && !queue.isEmpty(); n++)
                    {
                        long pos = queue.poll();
                        var chunk = level.getChunk(ChunkPos.getX(pos), ChunkPos.getZ(pos));
                        Object result = overwrite.invoke(repo, dhLevel, new Object[] {chunk, level});
                        if (!Boolean.TRUE.equals(result.getClass().getField("success").get(result))) refused++;
                        done++;
                    }
                }
                catch (ReflectiveOperationException | RuntimeException | LinkageError error)
                {
                    failed = true;
                    ProjectSeele.LOGGER.warn("Tokyo-3 far towers R66: handing city chunks to Distant Horizons failed; shells stay", error);
                    return;
                }
                if (!queue.isEmpty()) server.tell(new TickTask(server.getTickCount() + 1, this));
                else ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: {} city chunks handed to Distant Horizons ({} refused)", done, refused);
            }
        };
        server.tell(new TickTask(server.getTickCount() + 1, step));
        return true;
    }
}
