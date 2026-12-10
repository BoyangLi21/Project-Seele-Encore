package com.projectseele.client.render;

import java.lang.reflect.Method;

import com.projectseele.ProjectSeele;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * Keeps render types in the level's shared buffers drawn in the order they were asked for, under Oculus 1.8.0.
 * Oculus holds those buffers to the end of the pass (endBatch of one type does nothing) and sorts each kind of
 * transparency topologically by which type followed which, but it records that only inside a group, which it opens
 * for each entity. Types asked for outside a group, as from a level stage event, have no edges and come out of the
 * sort in reverse: a glow asked for after the surface it lies on is drawn under it. Asking for them inside a group of
 * our own records the order. Without Oculus the buffers draw at endBatch, in call order, and this does nothing.
 */
public final class BatchOrderR66
{
    private static final String GROUPABLE = "net.irisshaders.batchedentityrendering.impl.Groupable";
    private static Class<?> groupable;
    private static Method start, end;
    private static boolean unavailable;

    private BatchOrderR66() {}

    /** Opens a group when the buffers are Oculus's and none is open; hand the result to {@link #end}. */
    public static boolean begin(MultiBufferSource buffers)
    {
        if (unavailable || buffers.getClass() == MultiBufferSource.BufferSource.class) return false;
        try
        {
            if (groupable == null)
            {
                Class<?> type = Class.forName(GROUPABLE, false, buffers.getClass().getClassLoader());
                start = type.getMethod("maybeStartGroup");
                end = type.getMethod("endGroup");
                groupable = type;
            }
            return groupable.isInstance(buffers) && (Boolean) start.invoke(buffers);
        }
        catch (ClassNotFoundException exception)
        {
            unavailable = true;
            return false;
        }
        catch (ReflectiveOperationException | RuntimeException exception)
        {
            unavailable = true;
            ProjectSeele.LOGGER.warn("Oculus draw order: cannot open a group; overlapping layers may draw out of order", exception);
            return false;
        }
    }

    public static void end(MultiBufferSource buffers, boolean started)
    {
        if (!started) return;
        try
        {
            end.invoke(buffers);
        }
        catch (ReflectiveOperationException | RuntimeException exception)
        {
            unavailable = true;
            ProjectSeele.LOGGER.warn("Oculus draw order: cannot close a group", exception);
        }
    }
}
