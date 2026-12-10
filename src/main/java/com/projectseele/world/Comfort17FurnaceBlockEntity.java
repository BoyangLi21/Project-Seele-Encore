package com.projectseele.world;

import com.projectseele.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** An ordinary furnace in behaviour and menu, for {@link Comfort17FurnaceBlock}. */
public final class Comfort17FurnaceBlockEntity extends AbstractFurnaceBlockEntity {
    public Comfort17FurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMFORT17_FURNACE.get(), pos, state, RecipeType.SMELTING);
    }

    @Override protected Component getDefaultName() {
        return Component.translatable("container.furnace");
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new FurnaceMenu(id, inventory, this, this.dataAccess);
    }
}
