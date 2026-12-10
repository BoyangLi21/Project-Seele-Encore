package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.blocks.DisplayBlock;
import com.supermartijn642.movingelevators.blocks.DisplayBlockEntity;
import com.supermartijn642.movingelevators.blocks.ElevatorInputBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Full floor list for Moving Elevators groups taller than the display can list.
 * The client opens the list instead of the native display; the selection
 * comes back as one native onDisplayPress from the same display.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class LiftFloorPanelR66
{
    private static final double REACH = 6.0D;

    private LiftFloorPanelR66() {}

    /**
     * Rows the native display lists at once: the current floor plus BUTTON_COUNT
     * either side on one tile (7), BUTTON_COUNT_BIG on two stacked tiles (15).
     * Either tile of a stacked pair reports the pair's category.
     */
    public static int nativeRows(DisplayBlockEntity display)
    {
        int category = display.getDisplayCategory();
        int buttons = category == 2 || category == 3
                ? DisplayBlock.BUTTON_COUNT_BIG : DisplayBlock.BUTTON_COUNT;
        return 2 * buttons + 1;
    }

    /** The display's input row, or null when the native display should handle the click. */
    public static ElevatorInputBlockEntity listedInput(
            Level level, BlockPos pos, Direction face, Player player,
            InteractionHand hand)
    {
        if (!level.getBlockState(pos).is(MovingElevators.display_block)
                || !(level.getBlockEntity(pos) instanceof DisplayBlockEntity display)
                || face != display.getFacing()
                || player.getItemInHand(hand).getItem() instanceof DyeItem)
        {
            return null;
        }
        // Vanilla skips block use when sneaking with anything in hand.
        if (player.isSecondaryUseActive()
                && (!player.getMainHandItem().isEmpty()
                || !player.getOffhandItem().isEmpty()))
        {
            return null;
        }
        ElevatorInputBlockEntity input = display.getInputBlockEntity();
        if (input == null || !input.hasGroup())
        {
            return null;
        }
        ElevatorGroup group = input.getGroup();
        return group != null && group.getFloorCount() > nativeRows(display)
                ? input : null;
    }

    // Runs after GameEvents (HIGHEST), so the S20 door/card hooks still see
    // the click; only the native row press is replaced.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (event.getLevel().isClientSide())
        {
            return;
        }
        if (listedInput(event.getLevel(), event.getPos(), event.getFace(),
                event.getEntity(), event.getHand()) != null)
        {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    public static void select(ServerPlayer player, BlockPos pos, int targetY)
    {
        if (player.isSpectator())
        {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos)
                || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))
                > REACH * REACH
                || !level.getBlockState(pos).is(MovingElevators.display_block)
                || !(level.getBlockEntity(pos) instanceof DisplayBlockEntity display))
        {
            return;
        }
        ElevatorInputBlockEntity input = display.getInputBlockEntity();
        if (input == null || !input.hasGroup())
        {
            return;
        }
        ElevatorGroup group = input.getGroup();
        if (group == null || group.getFloorCount() <= nativeRows(display))
        {
            return;
        }
        if (group.isMoving())
        {
            player.displayClientMessage(Component.translatable(
                    "message.projectseele.lift_floors.busy")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        int sourceY = input.getFloorLevel();
        int source = group.getFloorNumber(sourceY);
        int target = group.getFloorNumber(targetY);
        if (source < 0 || target < 0)
        {
            return;
        }
        if (FacilityWorldPolicy.isS20Rebuild(player.getServer()))
        {
            S20MovingElevatorsAdapter.prepareDoorsBeforeUse(player, pos);
        }
        // Same call the native display makes for a row, so card gates and
        // destination clearance (MovingElevatorGroupAccessMixin) still apply.
        group.onDisplayPress(sourceY, target - source, player);
    }
}
