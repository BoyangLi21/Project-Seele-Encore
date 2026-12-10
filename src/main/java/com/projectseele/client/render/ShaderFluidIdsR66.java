package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.projectseele.ProjectSeele;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The shader pack's id for a block state, and Oculus's per-block vertex tag, for geometry the chunk builder does not
 * make. A quad tagged with the id of a fluid goes through the pack's own water program (gbuffers_water) when drawn
 * as {@code RenderType.translucent()} outside the entity passes, so it gets the pack's reflections, refraction,
 * waves and depth fog exactly like the fluid's terrain faces.
 */
public final class ShaderFluidIdsR66
{
    private static final short FLUID_RENDER_TYPE = 1;
    private static final MethodHandle SETTINGS, BLOCK_IDS, BEGIN, END;
    private static boolean failed;

    static
    {
        MethodHandle settings = null, ids = null, begin = null, end = null;
        try
        {
            var lookup = MethodHandles.publicLookup();
            Class<?> world = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
            settings = lookup.findStaticGetter(world, "INSTANCE", world);
            ids = lookup.findVirtual(world, "getBlockStateIds", MethodType.methodType(it.unimi.dsi.fastutil.objects.Object2IntMap.class));
            Class<?> tagged = Class.forName("net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder");
            begin = lookup.findVirtual(tagged, "beginBlock", MethodType.methodType(void.class, short.class, short.class, int.class, int.class, int.class));
            end = lookup.findVirtual(tagged, "endBlock", MethodType.methodType(void.class));
        }
        catch (ReflectiveOperationException | LinkageError absent)
        {
            settings = ids = begin = end = null;
        }
        SETTINGS = settings; BLOCK_IDS = ids; BEGIN = begin; END = end;
    }

    private ShaderFluidIdsR66() {}

    /** The pack's id for this state, or -1 without a pack that names it (or without Oculus). */
    @SuppressWarnings("unchecked")
    public static int id(BlockState state)
    {
        if (failed || SETTINGS == null) return -1;
        try
        {
            var map = (it.unimi.dsi.fastutil.objects.Object2IntMap<BlockState>) BLOCK_IDS.invoke(SETTINGS.invoke());
            return map == null || !map.containsKey(state) ? -1 : map.getInt(state);
        }
        catch (Throwable changed)
        {
            disable(changed);
            return -1;
        }
    }

    /** Tags the next vertices of this buffer with a fluid's id; false if Oculus cannot. */
    public static boolean begin(BufferBuilder buffer, int id)
    {
        if (failed || BEGIN == null || id < 0 || id > Short.MAX_VALUE) return false;
        try
        {
            BEGIN.invoke((Object) buffer, (short) id, FLUID_RENDER_TYPE, 0, 0, 0);
            return true;
        }
        catch (Throwable changed)
        {
            disable(changed);
            return false;
        }
    }

    public static void end(BufferBuilder buffer)
    {
        if (failed || END == null) return;
        try { END.invoke((Object) buffer); }
        catch (Throwable changed) { disable(changed); }
    }

    private static void disable(Throwable why)
    {
        failed = true;
        ProjectSeele.LOGGER.warn("Shader fluid ids unavailable, wet bay surfaces keep their own film: {}", why.toString());
    }
}
