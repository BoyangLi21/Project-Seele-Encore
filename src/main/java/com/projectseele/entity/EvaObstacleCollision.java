package com.projectseele.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/** A giant airframe clears low street furniture without changing the world or human collision. */
public final class EvaObstacleCollision
{
    private EvaObstacleCollision() {}

    /**
     * Thin furniture a giant (a Unit or an Angel) walks through at any height (R64): wall posts, fences, iron bars,
     * chains, lanterns, rods. Glass panes are not in it: they share the iron bars' class and make whole facades.
     */
    public static boolean thin(BlockState state)
    {
        Block block=state.getBlock();
        return block instanceof WallBlock||block instanceof FenceBlock||state.is(Blocks.IRON_BARS)||block instanceof ChainBlock
                ||block instanceof LanternBlock||block instanceof RodBlock
                // R65 street furniture models replace the walls, chains and rods above, so they stay soft to giants
                ||block instanceof com.projectseele.world.StreetFurnitureR65.UtilityPole||block instanceof com.projectseele.world.StreetFurnitureR65.PowerLine
                ||block instanceof com.projectseele.world.StreetFurnitureR65.Signal||block instanceof com.projectseele.world.StreetFurnitureR65.SignalPole;
    }

    /**
     * R66: a wood. A sixty-block Unit goes through trees as a man goes through tall grass (the owner, 2026-12-02:
     * in thick woods the Unit could hardly walk, held by leaves and trunks): leaves at any height, and the logs of
     * trees, which are a log that leaves stand beside or over (up its own column of logs, within TRUNK_MOST blocks).
     * A building's logs, with no leaves on them, still stand. Nothing in the world is changed.
     * <p>
     * R66 (2026-12-04): a fancy oak's limbs run sideways out of its trunk to its leaves, with no leaves beside them
     * and none up a column over them: a Unit walking through one stepped up ten blocks onto a limb, and from it onto
     * the next. A log with leaves within LEAF_NEAR blocks every way, or beside a trunk's log, is the tree's too.
     */
    public static boolean tree(net.minecraft.world.level.BlockGetter level,BlockState state,BlockPos pos)
    {
        if(state.is(net.minecraft.tags.BlockTags.LEAVES))return true;
        if(!state.is(net.minecraft.tags.BlockTags.LOGS))return false;
        var known=TREES.get();
        long now=System.nanoTime();
        if(known.size()>8192||now-known.since>TREE_MEMORY_NANOS){known.clear();known.since=now;}
        long key=pos.asLong();
        Boolean seen=known.get(key);
        if(seen!=null)return seen;
        var at=new BlockPos.MutableBlockPos();
        boolean trunk=trunk(level,pos,at);
        for(int dx=-LEAF_NEAR;!trunk&&dx<=LEAF_NEAR;dx++)
            for(int dy=-LEAF_NEAR;!trunk&&dy<=LEAF_NEAR;dy++)
                for(int dz=-LEAF_NEAR;!trunk&&dz<=LEAF_NEAR;dz++)
                    trunk=level.getBlockState(at.set(pos.getX()+dx,pos.getY()+dy,pos.getZ()+dz)).is(net.minecraft.tags.BlockTags.LEAVES);
        var next=new BlockPos.MutableBlockPos();
        for(int dx=-1;!trunk&&dx<=1;dx++)
            for(int dy=-1;!trunk&&dy<=1;dy++)
                for(int dz=-1;!trunk&&dz<=1;dz++)
                {
                    next.set(pos.getX()+dx,pos.getY()+dy,pos.getZ()+dz);
                    trunk=(dx|dy|dz)!=0&&level.getBlockState(next).is(net.minecraft.tags.BlockTags.LOGS)&&trunk(level,next,at);
                }
        known.put(key,trunk);
        return trunk;
    }
    /** A trunk's log: leaves beside it, or over it up its own column of logs. */
    private static boolean trunk(net.minecraft.world.level.BlockGetter level,BlockPos pos,BlockPos.MutableBlockPos at)
    {
        for(Direction side:Direction.values())
            if(level.getBlockState(at.setWithOffset(pos,side)).is(net.minecraft.tags.BlockTags.LEAVES))return true;
        for(int up=1;up<=TRUNK_MOST;up++)
        {
            var above=level.getBlockState(at.set(pos.getX(),pos.getY()+up,pos.getZ()));
            if(above.is(net.minecraft.tags.BlockTags.LEAVES))return true;
            if(!above.is(net.minecraft.tags.BlockTags.LOGS))return false;
        }
        return false;
    }
    /** How far up its column of logs a trunk's leaves may be (blocks). */
    private static final int TRUNK_MOST=16;
    /** How near a limb's log its leaves are (blocks, every way). */
    private static final int LEAF_NEAR=3;
    /** How long what was found about a log is kept (a tree may be cut down). */
    private static final long TREE_MEMORY_NANOS=5_000_000_000L;
    private static final class Trees extends java.util.HashMap<Long,Boolean>{long since;}
    /** Per thread: the client's and the server's collision both ask. */
    private static final ThreadLocal<Trees> TREES=ThreadLocal.withInitial(Trees::new);

    public static boolean ignores(EvaUnit01Entity eva,BlockState state,BlockPos pos,VoxelShape shape)
    {
        if(shape.isEmpty()||eva.isNervLogisticsLocked()||eva.isLaunchSequenceActive())return false;
        // Thin furniture at any height, and the solid parts of street furniture listed for the level (R64). Thin
        // furniture used to pass only within the 1.75 band below, which moves with the feet: a Unit stepped onto a
        // pole, the pole went soft under it, then hard again, and it was held bouncing on the wires.
        if(thin(state)||com.projectseele.world.StreetPassR64.passes(eva.level(),pos,state))return true;
        if(tree(eva.level(),state,pos))return true;
        Block block=state.getBlock();
        // These are structural walking surfaces or access-control barriers, even when thin.
        if(block instanceof SlabBlock||block instanceof StairBlock||block instanceof TrapDoorBlock||block instanceof DoorBlock
                ||state.is(Blocks.BARRIER)||state.is(Blocks.SCAFFOLDING))return false;
        // This canonical immutable cube has exactly volume1, so the original
        // volume<.34 rule always rejects it regardless of the height band.
        // No contextual/custom shape is cached or approximated here.
        if(shape==Shapes.block())return false;
        double feet=eva.getY();
        if(pos.getY()<feet-1.75||pos.getY()+shape.max(Direction.Axis.Y)>feet+1.75)return false;
        double volume=0;
        for(var box:shape.toAabbs())volume+=box.getXsize()*box.getYsize()*box.getZsize();
        return volume<.34;
    }
}
