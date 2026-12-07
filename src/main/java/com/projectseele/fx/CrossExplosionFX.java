package com.projectseele.fx;

import com.projectseele.network.ClientboundCrossExplosionPacket;
import com.projectseele.network.SeeleNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * Server-side entry point for the signature EVA cross explosion. Angels play
 * it on death by default; N2 mines, self-destructs and Third Impact reuse it.
 */
public final class CrossExplosionFX
{
    /** The great cross over Sachiel's blast (SachielFinaleFxR66): its height, and where on it the arms are. */
    public static final float CROSS_HEIGHT = 340.0F, CROSS_ARM_AT = 0.62F;
    /** How far down from Ramiel's core the ground is looked for. */
    private static final int RAMIEL_DROP = 512;

    private CrossExplosionFX() {}

    /**
     * How much larger than Sachiel's the blast and cross of a Ramiel are whose core broke this high over the ground:
     * 2.4 to 2.5 in Operation Yashima (a cross over 800 blocks high, its arms well over the 240-block body), 1 for one
     * low over the street.
     */
    public static float ramielScale(double coreHeight)
    {
        return (float) Math.max(1.0D, Math.min(3.0D, coreHeight / 110.0D));
    }

    /**
     * Ramiel's death, for every player in the dimension: the Yashima gunner is 2,200 blocks off and tracks neither the
     * Angel nor its chunk. Pictures and sound only, no damage and no blocks. Returns the height of the ground under it.
     */
    public static double ramiel(ServerLevel level, Vec3 core)
    {
        double ground = groundUnder(level, core);
        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                ClientboundCrossExplosionPacket.ramiel(core.x, ground, core.z, (float) (core.y - ground)));
        return ground;
    }

    /** The middle one of nine columns round the core: the mission's drill may have bored through the one below it. */
    private static double groundUnder(ServerLevel level, Vec3 core)
    {
        java.util.List<Double> found = new java.util.ArrayList<>();
        for (int dx = -24; dx <= 24; dx += 24)
        {
            for (int dz = -24; dz <= 24; dz += 24)
            {
                BlockPos.MutableBlockPos probe = BlockPos.containing(core.x + dx, core.y, core.z + dz).mutable();
                if (!level.hasChunkAt(probe)) continue;
                for (int i = 0; i < RAMIEL_DROP && probe.getY() > level.getMinBuildHeight(); i++, probe.move(0, -1, 0))
                {
                    if (level.getBlockState(probe).getCollisionShape(level, probe).isEmpty()) continue;
                    found.add(probe.getY() + 1.0D);
                    break;
                }
            }
        }
        if (found.isEmpty()) return core.y - 60.0D;
        java.util.Collections.sort(found);
        return Math.min(core.y - 1.0D, found.get(found.size() / 2));
    }

    /**
     * Broadcasts a cross explosion to every player tracking the chunk. The
     * visual plants itself on the ground below {@code center} so the cross
     * rises out of the terrain no matter where the source died.
     */
    public static void spawn(ServerLevel level, Vec3 center, float scale)
    {
        double groundY = center.y;
        BlockPos.MutableBlockPos probe = BlockPos.containing(center).mutable();
        for (int i = 0; i < 48 && probe.getY() > level.getMinBuildHeight(); i++)
        {
            if (!level.getBlockState(probe).getCollisionShape(level, probe).isEmpty())
            {
                groundY = probe.getY() + 1.0D;
                break;
            }
            probe.move(0, -1, 0);
        }

        ClientboundCrossExplosionPacket packet =
                new ClientboundCrossExplosionPacket(center.x, groundY, center.z, scale);
        SeeleNetwork.CHANNEL.send(
                PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(BlockPos.containing(center))),
                packet);
    }
}
