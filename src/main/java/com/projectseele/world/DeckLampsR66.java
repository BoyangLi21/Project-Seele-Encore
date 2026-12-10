package com.projectseele.world;

import com.projectseele.ProjectSeele;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66: where the rebuilt bridge's consoles stand in the first command room, and their lamps. A console's STATUS is
 * set here from what is really so: the Unit's route phase for the recovery and launch strips, the screen's own switch
 * for the display strips and the corner unit with the route screen's key. Once a second, and only while somebody is in the room; a console that is not there (the old
 * bridge, or a world of another layout) is simply not found.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class DeckLampsR66
{
    /** The level one stands on, in the headquarters frame (the formal world adds y -93). */
    private static final int Y = -409;
    private static final BlockPos MIDDLE = new BlockPos(28, Y, 285);
    /** The commander's desk on the level above: the city lever and the room's light switch (DeckFittingsR66.LightSwitch). */
    public static final BlockPos CITY = new BlockPos(27, Y + 3, 278), LIGHTS = new BlockPos(29, Y + 3, 278);
    /** The display strips from x 26 to 30: the screen each one switches (NervCommandDisplayState). */
    private static final int[] SCREENS = {3, 2, NervCommandDisplayState.CITY_SCREEN, 1, 0};
    /** The corner unit with the route screen's key (owner, 2026-12-07: 24 -502 288). */
    public static final BlockPos ROUTES = new BlockPos(24, Y, 288);
    private static final int NEAR = 48;

    private DeckLampsR66() {}

    /** Units stand EVA-02, EVA-01, EVA-00 along +z, as the old banks did. */
    public static BlockPos recover(int unit)
    {
        return new BlockPos(23, Y, 287 - unit);
    }

    public static BlockPos launch(int unit)
    {
        return new BlockPos(33, Y, 287 - unit);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 7) return;
        ServerLevel level = event.getServer().getLevel(FacilitySchemaV2.DIMENSION);
        if (level == null || level.players().isEmpty() || !NervRouteRuntimeR52.claimed(level)) return;
        var frame = NervHeadquartersFrameR52.frame(level);
        if (frame == null) return;
        BlockPos middle = frame.apply(MIDDLE);
        if (!level.hasChunkAt(middle) || !level.hasNearbyAlivePlayer(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5, NEAR)) return;
        for (int unit = 0; unit < 3; unit++)
        {
            refresh(level, frame.apply(recover(unit)));
            refresh(level, frame.apply(launch(unit)));
        }
        for (int i = 0; i < SCREENS.length; i++) refresh(level, frame.apply(new BlockPos(26 + i, Y, 290)));
        refresh(level, frame.apply(ROUTES));
    }

    /** Sets one console's lamps now (after a key of it was pressed, so the answer shows at once). */
    public static void refresh(ServerLevel level, BlockPos pos)
    {
        if (!level.hasChunkAt(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DeckConsoleBlockR66 console)) return;
        var part = console.part();
        if (part == null) return;
        int status = switch (part.role())
        {
            case "display" -> part.unit() >= 0 && part.unit() < SCREENS.length
                    && NervCommandDisplayState.get(level.getServer()).isVisible(SCREENS[part.unit()]) ? 1 : 0;
            case "scope" -> NervCommandDisplayState.get(level.getServer()).isVisible(NervCommandDisplayState.ROUTE_SCREEN) ? 1 : 0;
            case "recover" -> DeckPartsR66.recoverLamp(EvaLogisticsDirector.status(level, part.unit()).phase());
            case "launch" -> DeckPartsR66.launchLamp(EvaLogisticsDirector.status(level, part.unit()).phase());
            default -> state.getValue(DeckConsoleBlockR66.STATUS);
        };
        if (state.getValue(DeckConsoleBlockR66.STATUS) != status)
            level.setBlock(pos, state.setValue(DeckConsoleBlockR66.STATUS, status), Block.UPDATE_CLIENTS);
    }
}
