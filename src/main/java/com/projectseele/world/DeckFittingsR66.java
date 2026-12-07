package com.projectseele.world;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** R66: the rebuilt command bridge's plain fittings: the operators' seat, the guard rail, its gate, the ladder hatch. */
public final class DeckFittingsR66
{
    private DeckFittingsR66() {}

    /** The sitter faces FACING (towards the desk the seat stands at). The cushion is lower than the office chair's. */
    public static final class Seat extends DeckPartBlockR66
    {
        public Seat(String partName, Properties properties)
        {
            super(partName, properties);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            return NervOfficeChairBlock.sit(level, pos, player, state.getValue(FACING), -0.33);
        }
    }

    /** POST: 1 = a post at the authored x = 0 end, 2 = at the other end, 3 = both. */
    public static final class Rail extends DeckPartBlockR66
    {
        public static final IntegerProperty POST = IntegerProperty.create("post", 0, 3);

        public Rail(String partName, Properties properties)
        {
            super(partName, properties);
        }

        @Override
        protected BlockState defaults(BlockState state)
        {
            return state.setValue(POST, 3);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(FACING, POST);
        }
    }

    /** Opened and shut by hand. Open, the leaf stands out over the ladder head and only the post is in the way. */
    public static final class Gate extends DeckPartBlockR66
    {
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

        public Gate(String partName, Properties properties)
        {
            super(partName, properties);
        }

        @Override
        protected BlockState defaults(BlockState state)
        {
            return state.setValue(OPEN, false);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(FACING, OPEN);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return shape(state, state.getValue(OPEN) ? 2 : 0);
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return shape(state, state.getValue(OPEN) ? 3 : 1);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            if (!level.isClientSide)
            {
                boolean open = !state.getValue(OPEN);
                level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_CLIENTS);
                level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5F, 1.2F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** A metal trapdoor that opens by hand; faced as the ladder under it, it can be climbed through when open. */
    public static final class Hatch extends TrapDoorBlock
    {
        public static final BlockSetType METAL = BlockSetType.register(new BlockSetType("projectseele_deck_hatch", true, SoundType.METAL,
                SoundEvents.IRON_DOOR_CLOSE, SoundEvents.IRON_DOOR_OPEN, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.IRON_TRAPDOOR_OPEN,
                SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
                SoundEvents.STONE_BUTTON_CLICK_OFF, SoundEvents.STONE_BUTTON_CLICK_ON));

        public Hatch(Properties properties)
        {
            super(properties, METAL);
        }
    }
}
