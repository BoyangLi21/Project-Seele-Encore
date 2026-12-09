package com.projectseele.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two-part bedding with the vanilla sleep, occupancy and respawn behavior and a low baked mesh. */
public final class ResidentialFuton extends BedBlock {
    private static final VoxelShape MATTRESS = box(0.5, 0, 0, 15.5, 2.5, 16);

    public ResidentialFuton(Properties properties) {
        super(DyeColor.WHITE, properties);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return null; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return MATTRESS;
    }
}
