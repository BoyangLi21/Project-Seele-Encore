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

    /**
     * The sitter faces FACING (towards the desk the seat stands at), turned {@code turn} degrees of yaw on for the seat
     * of a 45 degree corner unit. The cushion is lower than the office chair's.
     */
    public static final class Seat extends DeckPartBlockR66
    {
        private final float turn;

        public Seat(String partName, Properties properties, float turn)
        {
            super(partName, properties);
            this.turn = turn;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            // (the cushion is 4 sixteenths up, the office chair's 11 with -0.1)
            return NervOfficeChairBlock.sit(level, pos, player, state.getValue(FACING).toYRot() + turn, -0.54);
        }
    }

    /**
     * The command room's light switch on the commander's desk: a paddle that stays where it is put. POWERED is what
     * CommandLightingR30 (the lamps) and CommandShaderLightR39 (the shader pack's room light) read, as they read the
     * lever that stood on the wall before it.
     */
    public static final class LightSwitch extends DeckConsoleBlockR66
    {
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

        public LightSwitch(String partName, Properties properties)
        {
            super(partName, properties);
        }

        @Override
        protected BlockState defaults(BlockState state)
        {
            return super.defaults(state).setValue(POWERED, false);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(POWERED);
        }

        @Override
        public boolean press(net.minecraft.server.level.ServerLevel level, BlockPos pos, BlockState state, DeckPartsR66.Control control,
                             net.minecraft.server.level.ServerPlayer player, boolean staff)
        {
            if (state.getValue(PRESSED) != 0) return false;
            boolean on = !state.getValue(POWERED);
            level.setBlock(pos, state.setValue(PRESSED, control.pressed()).setValue(POWERED, on), Block.UPDATE_CLIENTS);
            level.scheduleTick(pos, this, HOLD_TICKS);
            net.minecraft.world.phys.Vec3 at = keyPoint(state, pos, control);
            level.playSound(null, at.x, at.y, at.z, com.projectseele.registry.ModSounds.DECK_LEVER.get(), SoundSource.BLOCKS, 0.5F, on ? 1.12F : 0.94F);
            com.projectseele.ProjectSeele.LOGGER.info("S20 command control: command_lights {} by {}", on ? "on" : "off", player.getGameProfile().getName());
            return true;
        }

        @Override
        public void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random)
        {
            // (the paddle stays over; only the press itself ends, without the key's release click)
            if (state.getValue(PRESSED) != 0) level.setBlock(pos, state.setValue(PRESSED, 0), Block.UPDATE_CLIENTS);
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
