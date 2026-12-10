package com.projectseele.world;

import com.projectseele.registry.ModSounds;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * R66 (owner, 2026-12-08): the small console the hangar's technicians work at. It stands at a gallery rail, in the cell
 * above the rail's own; FACING is the way its operator looks, to the Unit. It commands nothing: a press tells how the
 * Unit it faces stands. Drawn by tools/build_hangar_console_r66.py.
 */
public final class HangarConsoleBlockR66 extends HorizontalDirectionalBlock
{
    /** Where the keys are, in blocks: over the rail cell's floor, and in from the rail's outer side. */
    public static final double KEYS_UP = 1.08, KEYS_IN = .4;
    /** The rail cells beside the bays of Units 00, 01 and 02, west and east: where a console of each stands. */
    private static final int[][] RAILS = {{55, 89}, {13, 47}, {-29, 5}};
    private static final VoxelShape NORTH = Shapes.or(box(1, -1, 2, 15, 1, 8), box(1, 1, 0, 15, 7, 4.2));
    private static final VoxelShape EAST = Shapes.or(box(8, -1, 1, 14, 1, 15), box(11.8, 1, 1, 16, 7, 15));
    private static final VoxelShape SOUTH = Shapes.or(box(1, -1, 8, 15, 1, 14), box(1, 1, 11.8, 15, 7, 16));
    private static final VoxelShape WEST = Shapes.or(box(2, -1, 1, 8, 1, 15), box(0, 1, 1, 4.2, 7, 15));

    public HangarConsoleBlockR66(Properties properties)
    {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return switch (state.getValue(FACING))
        {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        server.playSound(null, pos, ModSounds.DECK_KEY.get(), SoundSource.BLOCKS, .5F, .96F + server.random.nextFloat() * .08F);
        int unit = unitFrom(pos, state.getValue(FACING));
        if (unit < 0 || !server.dimension().equals(FacilitySchemaV2.DIMENSION) || !NervRouteRuntimeR52.claimed(server)) return InteractionResult.CONSUME;
        var now = NervRouteRuntimeR52.status(server, unit);
        player.displayClientMessage(Component.translatable("ops.projectseele.hangar.panel_status", String.format(Locale.ROOT, "%02d", unit),
                NervStaffDialogue.phaseText(now.phase()), Component.translatable(now.loaded() ? "ops.projectseele.hangar.loaded" : "ops.projectseele.hangar.unloaded"),
                now.lclLayers(), EvaHangarBuilder.LCL_SHOULDER_LAYERS, now.ticks()).withStyle(ChatFormatting.AQUA), true);
        return InteractionResult.CONSUME;
    }

    /** The Unit that a console at {@code pos}, worked toward {@code facing}, looks at, or -1. */
    static int unitFrom(BlockPos pos, Direction facing)
    {
        int side = facing == Direction.EAST ? 0 : facing == Direction.WEST ? 1 : -1;
        for (int unit = 0; side >= 0 && unit < RAILS.length; unit++) if (RAILS[unit][side] == pos.getX()) return unit;
        return -1;
    }
}
