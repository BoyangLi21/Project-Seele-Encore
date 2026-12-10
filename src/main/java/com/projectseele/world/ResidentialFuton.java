package com.projectseele.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two-part bedding with the vanilla sleep, occupancy and respawn behavior and a styled baked mesh. */
public final class ResidentialFuton extends BedBlock {
    private final VoxelShape[][] mattresses = new VoxelShape[2][4];

    public ResidentialFuton(Properties properties, double height, double left, double right, double footEnd) {
        super(DyeColor.WHITE, properties);
        for (BedPart part : BedPart.values()) {
            double end = part == BedPart.FOOT ? footEnd : 16;
            var poses = mattresses[part.ordinal()];
            poses[Direction.NORTH.get2DDataValue()] = box(left, 0, 0, right, height, end);
            poses[Direction.EAST.get2DDataValue()] = box(16-end, 0, left, 16, height, right);
            poses[Direction.SOUTH.get2DDataValue()] = box(16-right, 0, 16-end, 16-left, height, 16);
            poses[Direction.WEST.get2DDataValue()] = box(0, 0, 16-right, end, height, 16-left);
        }
    }

    @Override
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        if (state.is(com.projectseele.registry.ModBlocks.CLINICAL_BED.get()))
            return com.projectseele.entity.ClinicalRestEntity.lieDown(level, player, pos, state);
        return super.use(state, level, pos, player, hand, hit);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return null; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return mattresses[state.getValue(PART).ordinal()][state.getValue(FACING).get2DDataValue()];
    }
}
