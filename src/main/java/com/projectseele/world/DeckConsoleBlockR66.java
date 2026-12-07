package com.projectseele.world;

import com.projectseele.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * R66: a console of the rebuilt command bridge. One block holds several keys; which one a click means is read from
 * the line of sight against the keys DeckPartsR66 lists (the same on both sides). A key goes down for a moment
 * (PRESSED = its number), does what NervOperationsConsole does for its id, and comes back. STATUS is which of the
 * block's lamps is lit; DeckLampsR66 sets it from the real state.
 */
public class DeckConsoleBlockR66 extends DeckPartBlockR66
{
    public static final IntegerProperty PRESSED = IntegerProperty.create("pressed", 0, 3);
    public static final IntegerProperty STATUS = IntegerProperty.create("status", 0, 3);
    /** A key stays down this long: long enough to be seen, short enough to press again. */
    protected static final int HOLD_TICKS = 8;
    /** A key counts this many sixteenths larger than drawn. */
    public static final double MARGIN = 0.35;
    public static final double REACH = 5.0;

    public DeckConsoleBlockR66(String partName, Properties properties)
    {
        super(partName, properties);
    }

    @Override
    protected BlockState defaults(BlockState state)
    {
        return state.setValue(PRESSED, 0).setValue(STATUS, 0);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING, PRESSED, STATUS);
    }

    /** The key under a line of sight from {@code eye} along {@code look}, or null. */
    public DeckPartsR66.Control keyAt(BlockState state, BlockPos pos, Vec3 eye, Vec3 look)
    {
        var part = part();
        if (part == null) return null;
        return DeckPartsR66.pick(part, turns(state), new double[] {eye.x - pos.getX(), eye.y - pos.getY(), eye.z - pos.getZ()},
                new double[] {look.x, look.y, look.z}, REACH, MARGIN);
    }

    /** The middle of a key's top in the world: where a fingertip lands. */
    public Vec3 keyPoint(BlockState state, BlockPos pos, DeckPartsR66.Control control)
    {
        double[] p = DeckPartsR66.point(control, turns(state));
        return new Vec3(pos.getX() + p[0], pos.getY() + p[1], pos.getZ() + p[2]);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        var control = keyAt(state, pos, player.getEyePosition(), player.getViewVector(1F));
        if (control == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer operator) press((ServerLevel) level, pos, state, control, operator, false);
        return InteractionResult.CONSUME;
    }

    /**
     * Puts a key down and does what it is for. False while another key of this console is still down, or when the
     * operations console took no notice. {@code staff}: pressed by a staff member for {@code player}, who is told the
     * outcome by that person and not by the console.
     */
    public boolean press(ServerLevel level, BlockPos pos, BlockState state, DeckPartsR66.Control control, ServerPlayer player, boolean staff)
    {
        if (state.getValue(PRESSED) != 0) return false;
        level.setBlock(pos, state.setValue(PRESSED, control.pressed()), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, HOLD_TICKS);
        Vec3 at = keyPoint(state, pos, control);
        level.playSound(null, at.x, at.y, at.z, sound(control), SoundSource.BLOCKS, 0.55F, 0.96F + level.random.nextFloat() * 0.08F);
        boolean handled = staff ? NervOperationsConsole.handleStaffDeckControl(player, pos, control.id())
                : NervOperationsConsole.handleDeckControl(player, pos, control.id());
        DeckLampsR66.refresh(level, pos);
        return handled;
    }

    private SoundEvent sound(DeckPartsR66.Control control)
    {
        String id = control.id();
        if (id.startsWith("armament_") || id.startsWith("city_")) return ModSounds.DECK_LEVER.get();
        return id.endsWith("_cancel_launch") ? ModSounds.DECK_GUARD.get() : ModSounds.DECK_KEY.get();
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(PRESSED) == 0) return;
        level.setBlock(pos, state.setValue(PRESSED, 0), Block.UPDATE_CLIENTS);
        level.playSound(null, pos, ModSounds.DECK_KEY.get(), SoundSource.BLOCKS, 0.3F, 1.25F);
    }
}
