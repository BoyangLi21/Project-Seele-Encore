package com.projectseele.world;

import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/** Flush medical-wing door with a lever on both sides, usable without power. */
public final class ResidentialWardDoor extends DoorBlock {
    public ResidentialWardDoor(Properties properties) {
        super(properties, BlockSetType.BIRCH);
    }
}
