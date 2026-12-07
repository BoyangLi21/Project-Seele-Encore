package com.projectseele.world;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * R66: a fitting of the rebuilt command bridge (a console, a rack, a seat, a rail). FACING is the side its authored
 * outer side points to; its shapes come from DeckPartsR66, drawn with its model.
 */
public class DeckPartBlockR66 extends HorizontalDirectionalBlock
{
    private final String partName;
    private final VoxelShape[] shapes = new VoxelShape[16];

    public DeckPartBlockR66(String partName, Properties properties)
    {
        super(properties);
        this.partName = partName;
        registerDefaultState(defaults(stateDefinition.any().setValue(FACING, Direction.SOUTH)));
    }

    /** The other properties' resting values. Called from the constructor: it may not read the subclass's fields. */
    protected BlockState defaults(BlockState state)
    {
        return state;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING);
    }

    public DeckPartsR66.Part part()
    {
        return DeckPartsR66.part(partName);
    }

    /** Quarter turns clockwise seen from above that take the authored frame (outer side south) to this state's. */
    public static int turns(BlockState state)
    {
        return switch (state.getValue(FACING))
        {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    /** kind: 0 outline, 1 collision, 2 and 3 the same for an open gate. */
    protected VoxelShape shape(BlockState state, int kind)
    {
        int index = kind * 4 + turns(state);
        VoxelShape shape = shapes[index];
        if (shape == null)
        {
            var part = part();
            List<double[]> boxes = part == null ? List.of() : switch (kind)
            {
                case 0 -> part.outline();
                case 1 -> part.collision();
                case 2 -> part.outlineOpen();
                default -> part.collisionOpen();
            };
            shape = Shapes.empty();
            for (double[] box : boxes)
            {
                double[] b = DeckPartsR66.turned(box, turns(state));
                shape = Shapes.or(shape, Shapes.box(b[0] / 16, b[1] / 16, b[2] / 16, b[3] / 16, b[4] / 16, b[5] / 16));
            }
            shapes[index] = shape = shape.isEmpty() ? Shapes.block() : shape.optimize();
        }
        return shape;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return shape(state, 0);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return shape(state, 1);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation)
    {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror)
    {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type)
    {
        return false;
    }
}
