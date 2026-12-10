package com.projectseele.registry;

import com.projectseele.ProjectSeele;
import com.projectseele.world.DeckConsoleBlockR66;
import com.projectseele.world.DeckFittingsR66;
import com.projectseele.world.DeckPartBlockR66;
import com.projectseele.world.HangarConsoleBlockR66;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * R66: the blocks of the rebuilt command bridge. Their models, textures, block states, loot tables and the table of
 * their shapes and keys are all written by tools/build_command_deck_r66.py; a block here and a part there share a name.
 */
public final class ModDeckBlocks
{
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ProjectSeele.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ProjectSeele.MODID);

    /** Floor of the bridge's sides: grating over a cable trench. */
    public static final RegistryObject<Block> GRATING = block("deck_grating", name -> new Block(metal().strength(2F)));

    static
    {
        // Lit keys and small screens give a console a little light of its own, so the bridge is not black with the
        // room's lamps off; a display strip is brighter while its screen is on.
        for (int unit = 0; unit < 3; unit++)
        {
            block("deck_recover_0" + unit, name -> new DeckConsoleBlockR66(name, fitting().lightLevel(state -> 5)));
            block("deck_launch_0" + unit, name -> new DeckConsoleBlockR66(name, fitting().lightLevel(state -> 5)));
        }
        for (int i = 1; i <= 5; i++)
            block("deck_display_" + i, name -> new DeckConsoleBlockR66(name, fitting().lightLevel(state -> state.getValue(DeckConsoleBlockR66.STATUS) > 0 ? 7 : 3)));
        for (String name : new String[] {"deck_corner_armament", "deck_corner_scope_a"})
            block(name, part -> new DeckConsoleBlockR66(part, fitting().lightLevel(state -> 5)));
        for (String name : new String[] {"deck_corner_scope_b", "deck_corner_comm"})
            block(name, part -> new DeckPartBlockR66(part, fitting().lightLevel(state -> 5)));
        block("deck_rack_breaker", name -> new DeckPartBlockR66(name, fitting().lightLevel(state -> 2)));
        block("deck_rack_magi", name -> new DeckPartBlockR66(name, fitting().lightLevel(state -> 8)));
        block("deck_rack_comm", name -> new DeckPartBlockR66(name, fitting().lightLevel(state -> 2)));
        block("deck_rack_annunciator", name -> new DeckPartBlockR66(name, fitting().lightLevel(state -> 8)));
        block("deck_rack_trunk", name -> new DeckPartBlockR66(name, fitting()));
        // The commander's desk on the upper level: the city lever, a status screen, the room's light switch.
        block("deck_commander_city", name -> new DeckConsoleBlockR66(name, fitting().lightLevel(state -> 4)));
        block("deck_commander_mid", name -> new DeckPartBlockR66(name, fitting().lightLevel(state -> 5)));
        block("deck_commander_lights", name -> new DeckFittingsR66.LightSwitch(name, fitting().lightLevel(state -> state.getValue(DeckFittingsR66.LightSwitch.POWERED) ? 4 : 2)));
        block("deck_seat", name -> new DeckFittingsR66.Seat(name, fitting().strength(1.5F), 0));
        // (a corner unit's seat: FACING and 45 degrees on, as the units themselves are turned)
        block("deck_seat_diag", name -> new DeckFittingsR66.Seat(name, fitting().strength(1.5F), -45));
        block("deck_rail", name -> new DeckFittingsR66.Rail(name, fitting()));
        block("deck_gate", name -> new DeckFittingsR66.Gate(name, fitting()));
        block("deck_hatch", name -> new DeckFittingsR66.Hatch(fitting()));
        // (not the bridge's: the technicians' consoles along the EVA cages, drawn by tools/build_hangar_console_r66.py)
        block("hangar_console", name -> new HangarConsoleBlockR66(fitting().lightLevel(state -> 5)));
    }

    private ModDeckBlocks() {}

    private static BlockBehaviour.Properties metal()
    {
        return BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK);
    }

    private static BlockBehaviour.Properties fitting()
    {
        return metal().strength(2F).noOcclusion();
    }

    private static RegistryObject<Block> block(String name, Function<String, Block> make)
    {
        Supplier<Block> supplier = () -> make.apply(name);
        RegistryObject<Block> block = BLOCKS.register(name, supplier);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }
}
