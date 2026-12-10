package com.projectseele.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/**
 * R66 (owner 12-08): which Tokyo-3 towers have a body in the picture. A travelling tower is a Create contraption whose
 * feet sink under the street, into sections nobody sees and Embeddium never builds; the level renderer then left the
 * whole tower out and only its window points and red beacons were seen to travel. LargeStructureRenderMixin draws
 * them all now, and a tower that still has no body (its contraption not here yet) keeps its lights off.
 */
public final class CityBodiesR66
{
    /** Contraptions lower than this are trains, lifts and doors. */
    private static final double TALL = 8;
    private static final ClassValue<Boolean> CONTRAPTION = new ClassValue<>()
    {
        @Override protected Boolean computeValue(Class<?> type)
        {
            return type.getName().equals("com.simibubi.create.content.contraptions.OrientedContraptionEntity");
        }
    };

    public static boolean movingTower(Entity entity)
    {
        return entity != null && CONTRAPTION.get(entity.getClass()) && entity.getBoundingBox().getYsize() >= TALL;
    }

    /** Marks each tower (its centre column in x, z) that has its contraption on this client. */
    static void find(ClientLevel level, int[][] centres, boolean[] present)
    {
        java.util.Arrays.fill(present, false);
        for (Entity entity : level.entitiesForRendering())
            if (movingTower(entity)) mark(centres, present, entity.getX(), entity.getZ());
    }

    static void mark(int[][] centres, boolean[] present, double x, double z)
    {
        for (int i = 0; i < centres.length; i++)
            if (Math.abs(centres[i][0] + .5 - x) < 1 && Math.abs(centres[i][1] + .5 - z) < 1) { present[i] = true; return; }
    }

    /**
     * The offset a tower's lights use: its own, or -1 (lights off) while it travels without a shell or a contraption.
     * Standing at rest its blocks or Distant Horizons draw it.
     */
    static float lights(float offset, boolean shell, boolean contraption)
    {
        return offset <= 0F || shell || contraption ? offset : -1F;
    }

    private CityBodiesR66() {}
}
