package com.projectseele.physics;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.AABB;

/** Conservative dry-volume rejection; unknown chunks always use vanilla. */
public final class FluidSectionPresenceR53
{
    public static boolean empty(Level level, AABB bounds)
    {
        int first = Math.max(0, level.getSectionIndex(Mth.floor(bounds.minY)));
        int last = Math.min(level.getSectionsCount()-1, level.getSectionIndex(Mth.ceil(bounds.maxY)-1));
        for(int x=Mth.floor(bounds.minX)>>4;x<=(Mth.ceil(bounds.maxX)-1)>>4;x++)
        {
            for(int z=Mth.floor(bounds.minZ)>>4;z<=(Mth.ceil(bounds.maxZ)-1)>>4;z++)
            {
                var chunk=level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
                if(chunk==null)return false;
                var sections=chunk.getSections();
                for(int index=first;index<=last;index++)
                    if(!sections[index].hasOnlyAir()
                            &&sections[index].maybeHas(state -> !state.getFluidState().isEmpty()))return false;
            }
        }
        return true;
    }

    /** -Dprojectseele.giantFluidDryR66=false: the giants named at dry() scan as vanilla does. */
    private static final boolean DRY_R66=!"false".equals(System.getProperty("projectseele.giantFluidDryR66"));

    /**
     * R66: no cell of the volume holds a fluid, so vanilla's fluid pass has nothing to find in it. Vanilla reads
     * every cell of an entity's box through the level each tick; an Angel's box is 18 by 60 by 18 blocks and more
     * (19,440 cells), on the client and on the server (measured in a battle in the city by the render session:
     * 4 to 17 per cent of the client's render thread, 6 per cent of the server's tick). Here a section whose
     * palette has no fluid is passed over whole, and the others are read straight from the section, stopping at
     * the first fluid. Unknown chunks and the switch off: false, and vanilla decides as before.
     */
    public static boolean dry(Level level, AABB bounds)
    {
        if(!DRY_R66)return false;
        AABB box=bounds.deflate(.001D);
        int minX=Mth.floor(box.minX),maxX=Mth.ceil(box.maxX)-1,minZ=Mth.floor(box.minZ),maxZ=Mth.ceil(box.maxZ)-1;
        int minY=Math.max(level.getMinBuildHeight(),Mth.floor(box.minY)),maxY=Math.min(level.getMaxBuildHeight()-1,Mth.ceil(box.maxY)-1);
        if(minY>maxY)return true;
        for(int cx=minX>>4;cx<=maxX>>4;cx++)
        {
            for(int cz=minZ>>4;cz<=maxZ>>4;cz++)
            {
                var chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
                if(chunk==null)return false;
                var sections=chunk.getSections();
                int x0=Math.max(minX,cx<<4)&15,x1=Math.min(maxX,(cx<<4)+15)&15,z0=Math.max(minZ,cz<<4)&15,z1=Math.min(maxZ,(cz<<4)+15)&15;
                for(int index=level.getSectionIndex(minY);index<=level.getSectionIndex(maxY);index++)
                {
                    var section=sections[index];
                    if(section.hasOnlyAir()||!section.maybeHas(state -> !state.getFluidState().isEmpty()))continue;
                    int base=level.getSectionYFromSectionIndex(index)<<4,y0=Math.max(minY,base)&15,y1=Math.min(maxY,base+15)&15;
                    for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++)
                        if(!section.getFluidState(x,y,z).isEmpty())return false;
                }
            }
        }
        return true;
    }

    private FluidSectionPresenceR53() {}
}
