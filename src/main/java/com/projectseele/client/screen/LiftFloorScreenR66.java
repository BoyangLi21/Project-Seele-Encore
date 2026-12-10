package com.projectseele.client.screen;

import com.projectseele.ProjectSeele;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundLiftFloorSelectR66;
import com.projectseele.world.LiftFloorPanelR66;
import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsClient;
import com.supermartijn642.movingelevators.blocks.DisplayBlockEntity;
import com.supermartijn642.movingelevators.blocks.ElevatorInputBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Every floor of a Moving Elevators group, for groups longer than the native display lists. */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class LiftFloorScreenR66 extends Screen
{
    private static final int BUTTON_W = 150, BUTTON_H = 20, ROW = 22, GAP = 8;
    private static final int TOP = 46, BOTTOM = 34;
    private static final double REACH = 6.5D;
    private static final int WHITE = 0xFFFFFF, GREY = 0xA0A0A0;

    private final BlockPos display;
    private final List<Button> floorButtons = new ArrayList<>();
    private int builtFloors = -1;

    private LiftFloorScreenR66(BlockPos display)
    {
        super(Component.translatable("screen.projectseele.lift_floors.title"));
        this.display = display.immutable();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (!event.getLevel().isClientSide()
                || LiftFloorPanelR66.listedInput(event.getLevel(), event.getPos(),
                event.getFace(), event.getEntity(), event.getHand()) == null)
        {
            return;
        }
        // The server cancels the same click, so the native row press never runs.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getEntity() == minecraft.player && minecraft.screen == null)
        {
            minecraft.setScreen(new LiftFloorScreenR66(event.getPos()));
        }
    }

    private ElevatorInputBlockEntity input()
    {
        if (minecraft == null || minecraft.level == null
                || !minecraft.level.getBlockState(display).is(MovingElevators.display_block)
                || !(minecraft.level.getBlockEntity(display) instanceof DisplayBlockEntity entity))
        {
            return null;
        }
        ElevatorInputBlockEntity input = entity.getInputBlockEntity();
        return input != null && input.hasGroup() && input.getGroup() != null ? input : null;
    }

    @Override
    protected void init()
    {
        floorButtons.clear();
        ElevatorInputBlockEntity input = input();
        int floors = input == null ? 0 : input.getGroup().getFloorCount();
        builtFloors = floors;
        if (floors > 0)
        {
            int perColumn = Math.max(1, (height - TOP - BOTTOM) / ROW);
            int columns = (floors + perColumn - 1) / perColumn;
            int rows = (floors + columns - 1) / columns;
            int left = width / 2 - (columns * BUTTON_W + (columns - 1) * GAP) / 2;
            // Top floor first, like a landing indicator read top-down.
            for (int slot = 0; slot < floors; slot++)
            {
                int index = floors - 1 - slot;
                int x = left + slot / rows * (BUTTON_W + GAP);
                int y = TOP + slot % rows * ROW;
                floorButtons.add(addRenderableWidget(Button.builder(Component.empty(),
                        button -> choose(index)).bounds(x, y, BUTTON_W, BUTTON_H).build()));
            }
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(width / 2 - 60, height - BOTTOM + 8, 120, BUTTON_H).build());
        refresh();
    }

    private void choose(int index)
    {
        ElevatorInputBlockEntity input = input();
        if (input != null && index < input.getGroup().getFloorCount())
        {
            SeeleNetwork.CHANNEL.sendToServer(new ServerboundLiftFloorSelectR66(
                    display, input.getGroup().getFloorYLevel(index)));
        }
        onClose();
    }

    @Override
    public void tick()
    {
        ElevatorInputBlockEntity input = input();
        if (input == null || minecraft.player == null
                || minecraft.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(display))
                > REACH * REACH)
        {
            // A departing car takes its display with it.
            onClose();
            return;
        }
        if (input.getGroup().getFloorCount() != builtFloors)
        {
            rebuildWidgets();
            return;
        }
        refresh();
    }

    private static int cageFloor(ElevatorGroup group)
    {
        if (!group.isMoving())
        {
            for (int i = 0; i < group.getFloorCount(); i++)
            {
                if (group.isCageAvailableAt(i)) return i;
            }
        }
        return group.getClosestFloorNumber((int) Math.round(group.getCurrentY()));
    }

    private static String label(ElevatorGroup group, int index)
    {
        if (index < 0 || index >= group.getFloorCount()) return "?";
        return MovingElevatorsClient.formatFloorDisplayName(group.getFloorDisplayName(index), index);
    }

    private void refresh()
    {
        ElevatorInputBlockEntity input = input();
        if (input == null) return;
        ElevatorGroup group = input.getGroup();
        int here = group.getFloorNumber(input.getFloorLevel());
        int cage = cageFloor(group);
        boolean moving = group.isMoving();
        boolean cageHere = !moving && here >= 0 && group.isCageAvailableAt(here);
        int floors = Math.min(floorButtons.size(), group.getFloorCount());
        for (int slot = 0; slot < floors; slot++)
        {
            int index = floors - 1 - slot;
            Button button = floorButtons.get(slot);
            Component text = Component.literal(label(group, index));
            if (index == cage && !moving)
            {
                text = Component.literal("▶ ").append(text).withStyle(ChatFormatting.GREEN);
            }
            else if (index == here)
            {
                text = text.copy().withStyle(ChatFormatting.AQUA);
            }
            button.setMessage(text);
            // With the car elsewhere only this landing's row works: it calls the car.
            button.active = !moving && (cageHere || index == here);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 10, WHITE);
        ElevatorInputBlockEntity input = input();
        if (input != null)
        {
            ElevatorGroup group = input.getGroup();
            int here = group.getFloorNumber(input.getFloorLevel());
            Component status;
            if (group.isMoving())
            {
                String arrow = group.getCurrentY() >= group.getLastY() ? "↑" : "↓";
                status = Component.translatable("screen.projectseele.lift_floors.moving",
                        label(group, cageFloor(group)) + " " + arrow);
            }
            else if (here >= 0 && group.isCageAvailableAt(here))
            {
                status = Component.translatable("screen.projectseele.lift_floors.cage_here",
                        label(group, here));
            }
            else
            {
                status = Component.translatable("screen.projectseele.lift_floors.cage_at",
                        label(group, cageFloor(group)), label(group, here));
            }
            graphics.drawCenteredString(font, status, width / 2, 26, GREY);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }
}
