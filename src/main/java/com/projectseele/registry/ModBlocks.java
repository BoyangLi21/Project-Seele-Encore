package com.projectseele.registry;

import com.projectseele.ProjectSeele;
import com.projectseele.world.CommandSeatBackBlock;
import com.projectseele.world.DummyTankFigureBlock;
import com.projectseele.world.OneWayGlassBlock;
import com.projectseele.world.RetractableBuildingCoreBlock;
import com.projectseele.world.UmbilicalPylonBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Blocks used by Project SEELE structures and map systems. */
public final class ModBlocks
{
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(
            ForgeRegistries.BLOCKS, ProjectSeele.MODID);
    public static final RegistryObject<Block> SCHOOL_DESK = BLOCKS.register("school_desk",
            () -> new com.projectseele.world.SchoolDeskBlock(BlockBehaviour.Properties.copy(Blocks.OAK_PLANKS).noOcclusion().noLootTable()));
    public static final RegistryObject<Block> COLLECTOR_STRUCTURE = BLOCKS.register("collector_structure",
            () -> new com.projectseele.world.CollectorStructureBlock());
    public static final RegistryObject<Block> DUMMY_TANK_FIGURE=BLOCKS.register("dummy_tank_figure",
            ()->new DummyTankFigureBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .noCollission().noOcclusion().noLootTable().lightLevel(state->4)));
    public static final RegistryObject<Block> DUMMY_TANK_REMAINS=BLOCKS.register("dummy_tank_remains",
            ()->new DummyTankFigureBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .noCollission().noOcclusion().noLootTable()));
    public static final RegistryObject<Block> LIFT_DOOR_INTERLOCK_R53 = BLOCKS.register("lift_door_interlock_r53",
            () -> new com.projectseele.world.LiftDoorInterlockR53(BlockBehaviour.Properties.copy(Blocks.GLASS).noOcclusion()));
    public static final RegistryObject<Block> DEAD_SEA_ARCHIVE=BLOCKS.register("dead_sea_archive",
            ()->new com.projectseele.world.DeadSeaArchiveBlockR45(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(3).noOcclusion()));

    public static final RegistryObject<Block> NERV_WORKSTATION = BLOCKS.register(
            "nerv_workstation", () -> new com.projectseele.world.NervWorkstationBlock(
                    BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> NERV_ACCESS_READER=BLOCKS.register("nerv_access_reader",
            ()->new com.projectseele.world.NervAccessReaderR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2).noOcclusion()));
    public static final RegistryObject<Block> CITY_PERSONNEL_DOOR=BLOCKS.register("city_personnel_door",
            ()->new com.projectseele.world.CityPersonnelDoorR44(BlockBehaviour.Properties.copy(Blocks.IRON_DOOR).noOcclusion()));
    public static final RegistryObject<Block> CITY_RAIN_PIPE=BLOCKS.register("city_rain_pipe",
            ()->new com.projectseele.world.CityRainPipeR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> CITY_RAIN_GUTTER=BLOCKS.register("city_rain_gutter",
            ()->new com.projectseele.world.CityRainGutterR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> NERV_GRID_SWITCH=BLOCKS.register("nerv_grid_switch",
            ()->new com.projectseele.world.NervGridSwitchR44(BlockBehaviour.Properties.copy(Blocks.LEVER).noOcclusion()));
    public static final RegistryObject<Block> NERV_CIRCUIT_INDICATOR=BLOCKS.register("nerv_circuit_indicator",
            ()->new com.projectseele.world.NervCircuitIndicatorR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()
                    .lightLevel(s->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)?7:0)
                    .emissiveRendering((s,l,p)->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))));

    public static final RegistryObject<Block> TV_STAFF_LIFT_PANEL_R45=finish("tv_staff_lift_panel_r45",Blocks.IRON_BLOCK,0);
    public static final RegistryObject<Block> TV_STAFF_LIFT_BAND_R45=finish("tv_staff_lift_band_r45",Blocks.IRON_BLOCK,0);
    public static final RegistryObject<Block> TV_UTILITY_LIFT_CEILING_R45=finish("tv_utility_lift_ceiling_r45",Blocks.IRON_BLOCK,0);
    public static final RegistryObject<Block> NERV_WALL_PANEL=finish("nerv_wall_panel",Blocks.IRON_BLOCK,0);
    public static final RegistryObject<Block> NERV_STRUCTURAL_PANEL=BLOCKS.register("nerv_structural_panel",
            ()->new Block(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE)));
    public static final RegistryObject<Block> RESIDENTIAL_PLASTER=BLOCKS.register("residential_plaster",
            ()->new Block(BlockBehaviour.Properties.copy(Blocks.WHITE_CONCRETE)));
    public static final RegistryObject<Block> RESIDENTIAL_PLASTER_SLAB=BLOCKS.register("residential_plaster_slab",
            ()->new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.copy(Blocks.WHITE_CONCRETE)));
    public static final RegistryObject<Block> NERV_MACHINE_PANEL=structuralFinish("nerv_machine_panel");
    public static final RegistryObject<Block> NERV_SHAFT_PANEL=structuralFinish("nerv_shaft_panel");
    public static final RegistryObject<Block> NERV_EXIT_APRON_SKIRT_R53=BLOCKS.register("nerv_exit_apron_skirt_r53",
            ()->new com.projectseele.world.NervExitApronSkirtR53(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE).noOcclusion()));
    /** Placed and removed only by a ground hatch's own gate record; nothing else builds with it. */
    public static final RegistryObject<Block> NERV_GROUND_HATCH=BLOCKS.register("nerv_ground_hatch",
            ()->new com.projectseele.world.GroundHatchBlockR64(BlockBehaviour.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.GRASS).strength(-1.0F,3600000.0F)
                    .sound(net.minecraft.world.level.block.SoundType.GRASS).noLootTable()
                    .isValidSpawn((state,level,position,type)->false)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final RegistryObject<Block> NERV_LAUNCH_ARMOR=BLOCKS.register("nerv_launch_armor",
            ()->new com.projectseele.world.LaunchArmorBlockR53(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE)));
    public static final RegistryObject<Block> NERV_MACHINE_EDGE=structuralFinish("nerv_machine_edge");
    public static final RegistryObject<Block> NERV_CRANE_GIRDER_R44=BLOCKS.register("nerv_crane_girder_r44",
            ()->new com.projectseele.world.TvCraneGirderR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(8F).noOcclusion()));
    public static final RegistryObject<Block> NERV_EDGE_RAIL=BLOCKS.register("nerv_edge_rail",()->new com.projectseele.world.FacilityEdgeRailR41(BlockBehaviour.Properties.copy(Blocks.IRON_BARS).strength(3F).noOcclusion()));
    public static final RegistryObject<Block> ENTRY_PLUG_BRIDGE_DECK_R48=BLOCKS.register("entry_plug_bridge_deck",()->new com.projectseele.world.EntryPlugBridgeDeckR48(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(3F).noOcclusion()));
    public static final RegistryObject<Block> ENTRY_PLUG_BRIDGE_GUARD_R48=BLOCKS.register("entry_plug_bridge_guard",()->new com.projectseele.world.FacilityEdgeRailR41(BlockBehaviour.Properties.copy(Blocks.IRON_BARS).strength(3F).noOcclusion(),true));
    public static final RegistryObject<Block> NERV_TV_PERSONNEL_DECK_R44=BLOCKS.register("tv_personnel_deck_r44",()->new com.projectseele.world.TvPersonnelDeckR44(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(3F).noOcclusion()));
    public static final RegistryObject<Block> NERV_TV_PERSONNEL_GUARD_R44=BLOCKS.register("tv_personnel_guard_r44",()->new com.projectseele.world.TvPersonnelGuardR44(BlockBehaviour.Properties.copy(Blocks.IRON_BARS).strength(3F).noOcclusion()));
    public static final RegistryObject<Block> PERSONNEL_STAIR_GUARD_R53=BLOCKS.register("personnel_stair_guard_r53",
            ()->new com.projectseele.world.PersonnelStairGuardR53(BlockBehaviour.Properties.copy(Blocks.IRON_BARS).strength(3F).noOcclusion()));
    public static final RegistryObject<Block> NERV_MACHINE_HAZARD=structuralFinish("nerv_machine_hazard");

    private static RegistryObject<Block> structuralFinish(String name)
    {
        return BLOCKS.register(name,()->new Block(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE)));
    }
    public static final RegistryObject<Block> NERV_WALL_DATUM=finish("nerv_wall_datum",Blocks.IRON_BLOCK,0);
    public static final RegistryObject<Block> NERV_FLOOR_PANEL=finish("nerv_floor_panel",Blocks.SMOOTH_STONE,0);
    public static final RegistryObject<Block> NERV_HAZARD_PAVING=finish("nerv_hazard_paving",Blocks.SMOOTH_STONE,0);
    public static final RegistryObject<Block> NERV_STRIP_LIGHT=BLOCKS.register("nerv_strip_light",()->new com.projectseele.world.FacilityStripLightR47(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).lightLevel(s->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)?14:0).emissiveRendering((s,l,p)->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))));
    public static final RegistryObject<Block> NERV_CEILING_LIGHT=BLOCKS.register("nerv_ceiling_light",()->new com.projectseele.world.FacilityCeilingLightR30(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion().lightLevel(s->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)?15:0).emissiveRendering((s,l,p)->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))));
    public static final RegistryObject<Block> NERV_ALERT_LIGHT=BLOCKS.register("nerv_alert_light",()->new com.projectseele.world.FacilityCeilingLightR30(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion().lightLevel(s->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)?15:0).emissiveRendering((s,l,p)->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))));
    public static final RegistryObject<Block> NERV_MOVING_WALK=BLOCKS.register("nerv_moving_walk",()->new com.projectseele.world.MovingWalkwayBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2F).noOcclusion()));
    public static final RegistryObject<Block> NERV_SIGN_POST=BLOCKS.register("nerv_sign_post",()->new com.projectseele.world.FacilitySignPostR30(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2F).noOcclusion()));
    public static final RegistryObject<Block> NERV_WARNING_BEACON=BLOCKS.register("nerv_warning_beacon",()->new com.projectseele.world.FacilityBeaconBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2F).lightLevel(s->s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)?15:0)));
    public static final RegistryObject<Block> NERV_SERVER_RACK=equipment("nerv_server_rack",3);
    public static final RegistryObject<Block> NERV_STORAGE_PANEL=equipment("nerv_storage_panel",0);
    public static final RegistryObject<Block> NERV_MEDICAL_PANEL=equipment("nerv_medical_panel",4);
    public static final RegistryObject<Block> NERV_OFFICE_CHAIR=BLOCKS.register("nerv_office_chair",()->new com.projectseele.world.NervOfficeChairBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> NERV_ROOM_PARTITION_R47=BLOCKS.register("nerv_room_partition",()->new com.projectseele.world.NervRoomPartitionR47(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2F).noOcclusion()));
    public static final RegistryObject<Block> ROAD_ASPHALT_SLAB=BLOCKS.register("road_asphalt_slab",()->new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.copy(Blocks.BLACK_CONCRETE)));
    public static final RegistryObject<Block> ROAD_MARKING_SLAB=BLOCKS.register("road_marking_slab",()->new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.copy(Blocks.WHITE_CONCRETE)));
    public static final RegistryObject<Block> STREET_LIGHT_HEAD=BLOCKS.register("street_light_head",()->new com.projectseele.world.StreetLightHeadBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).lightLevel(s->15).noOcclusion()));
    // R65 feedback 2 item 2: Japanese street furniture (static models).
    public static final RegistryObject<Block> UTILITY_POLE=BLOCKS.register("utility_pole",()->new com.projectseele.world.StreetFurnitureR65.UtilityPole(BlockBehaviour.Properties.copy(Blocks.STONE).strength(2F).noOcclusion()
            .lightLevel(s->s.getValue(com.projectseele.world.StreetFurnitureR65.PART)==com.projectseele.world.StreetFurnitureR65.PolePart.LAMP||s.getValue(com.projectseele.world.StreetFurnitureR65.PART)==com.projectseele.world.StreetFurnitureR65.PolePart.STREET?15:0)));
    public static final RegistryObject<Block> POWER_LINE=BLOCKS.register("power_line",()->new com.projectseele.world.StreetFurnitureR65.PowerLine(BlockBehaviour.Properties.copy(Blocks.CHAIN).strength(0.5F).noOcclusion().noCollission()));
    public static final RegistryObject<Block> TRAFFIC_SIGNAL=BLOCKS.register("traffic_signal",()->new com.projectseele.world.StreetFurnitureR65.Signal(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion().lightLevel(s->6)));
    public static final RegistryObject<Block> SIGNAL_POLE=BLOCKS.register("signal_pole",()->new com.projectseele.world.StreetFurnitureR65.SignalPole(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    // R65 feedback 2 item 3: NERV staff gate lane (cabinets, reader, full-height glass leaves)
    public static final RegistryObject<Block> NERV_STAFF_GATE=BLOCKS.register("nerv_staff_gate",()->new com.projectseele.world.NervStaffGateR65(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(5F).noOcclusion().lightLevel(s->3)));
    public static final RegistryObject<Block> PERIOD_STATION_FLOOR=BLOCKS.register("period_station_floor",()->new Block(BlockBehaviour.Properties.copy(Blocks.SMOOTH_STONE)));
    public static final RegistryObject<Block> STATION_DRAIN=BLOCKS.register("station_drain",()->new Block(BlockBehaviour.Properties.copy(Blocks.SMOOTH_STONE)));
    public static final RegistryObject<Block> PERIOD_FIXTURE_PART=BLOCKS.register("period_fixture_part",()->new com.projectseele.world.PeriodFixturePartBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2).noOcclusion().dynamicShape().noLootTable()));
    public static final RegistryObject<Block> STATION_SEAT=BLOCKS.register("station_seat",()->new com.projectseele.world.NervOfficeChairBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> RESIDENTIAL_CHAIR=BLOCKS.register("residential_chair",()->new com.projectseele.world.NervOfficeChairBlock(BlockBehaviour.Properties.copy(Blocks.OAK_PLANKS).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> MILITARY_SEAT=BLOCKS.register("military_seat",()->new com.projectseele.world.NervOfficeChairBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> STATION_DEPARTURE_BOARD=BLOCKS.register("station_departure_board",()->new com.projectseele.world.StationDepartureBoardBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> NERV_DIRECTION_PANEL=BLOCKS.register("nerv_direction_panel",()->new com.projectseele.world.StationDepartureBoardBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion(),true));
    public static final RegistryObject<Block> REI_ROOM_FIXTURE = BLOCKS.register("rei_room_fixture",
            () -> new com.projectseele.world.ReiRoomFixture(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion().noLootTable()));
    public static final RegistryObject<Block> PERIOD_FIXTURE=BLOCKS.register("period_fixture",()->new com.projectseele.world.PeriodFixtureBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(1.5F).noOcclusion()));
    public static final RegistryObject<Block> WALL_ARTWORK=BLOCKS.register("wall_artwork",()->new com.projectseele.world.WallArtworkBlock(BlockBehaviour.Properties.copy(Blocks.OAK_SIGN).noOcclusion().noCollission().noLootTable()));
    public static final RegistryObject<Block> NERV_BRIEFING_TILE=BLOCKS.register("nerv_briefing_tile",()->new com.projectseele.world.NervBriefingTileBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).lightLevel(s->6)));
    public static final RegistryObject<Block> NERV_PYRAMID_PANEL=BLOCKS.register("nerv_pyramid_panel",
            ()->new Block(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE)));
    public static final RegistryObject<Block> NERV_PYRAMID_MARKING=BLOCKS.register("nerv_pyramid_marking",
            ()->new Block(BlockBehaviour.Properties.copy(Blocks.REINFORCED_DEEPSLATE)));
    public static final RegistryObject<Block> STATION_TACTILE_WARNING=finish("station_tactile_warning",Blocks.SMOOTH_STONE,0);
    public static final RegistryObject<Block> STATION_TACTILE_PATH=BLOCKS.register("station_tactile_path",
            ()->new com.projectseele.world.NervWayfindingTileBlock(BlockBehaviour.Properties.copy(Blocks.SMOOTH_STONE)));

    private static RegistryObject<Block> finish(String name,Block material,int light)
    {
        return BLOCKS.register(name,()->new Block(BlockBehaviour.Properties.copy(material).strength(2F).lightLevel(s->light)));
    }
    private static RegistryObject<Block> equipment(String name,int light)
    {
        return BLOCKS.register(name,()->new com.projectseele.world.NervWayfindingTileBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).strength(2F).lightLevel(s->light)));
    }

    public static final RegistryObject<Block> RETRACTABLE_BUILDING_CORE = BLOCKS.register(
            "retractable_building_core",
            () -> new RetractableBuildingCoreBlock(BlockBehaviour.Properties.copy(
                    Blocks.POLISHED_DEEPSLATE).strength(8.0F, 1200.0F)
                    .lightLevel(state -> state.getValue(
                            RetractableBuildingCoreBlock.ARMED) ? 10 : 3)));

    public static final RegistryObject<Block> UMBILICAL_PYLON = BLOCKS.register(
            "umbilical_pylon",
            () -> new UmbilicalPylonBlock(BlockBehaviour.Properties.copy(
                    Blocks.POLISHED_DEEPSLATE).strength(8.0F, 1200.0F)
                    .lightLevel(state -> 6).noOcclusion()));

    public static final RegistryObject<Block> RESERVE_BLACKOUT_CURTAIN = BLOCKS.register(
            "reserve_blackout_curtain", com.projectseele.world.ReserveBlackoutCurtain::new);

    /** Scratch-free structural glazing for command-room sight lines. */
    public static final RegistryObject<Block> CLEAR_GLASS = BLOCKS.register(
            "clear_glass",
            () -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .strength(1.2F, 8.0F).noOcclusion()
                    .isValidSpawn((state, level, position, type) -> false)
                    .isRedstoneConductor((state, level, position) -> false)
                    .isSuffocating((state, level, position) -> false)
                    .isViewBlocking((state, level, position) -> false)));

    /** Commander-office glazing: clear inward, pyramid skin outward. */
    public static final RegistryObject<Block> ONE_WAY_GLASS = BLOCKS.register(
            "one_way_glass",
            () -> new OneWayGlassBlock(
                    BlockBehaviour.Properties.copy(Blocks.GLASS)
                            .strength(2.0F, 12.0F).noOcclusion()
                            .isValidSpawn((state, level, position, type) -> false)
                            .isRedstoneConductor((state, level, position) -> false)
                            .isSuffocating((state, level, position) -> false)
                            .isViewBlocking((state, level, position) -> false)));

    /**
     * Non-ticking GeoFront equivalent of Ars Nouveau Skyweave. The Ars block
     * creates one animated block entity per voxel; a 640-diameter sphere has
     * over 1.8 million shell voxels, so the original material is not viable.
     */
    public static final RegistryObject<Block> GEOFRONT_SKYWEAVE = BLOCKS.register(
            "geofront_skyweave",
            () -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .strength(4.0F, 30.0F).lightLevel(state -> 4)
                    .noOcclusion()
                    .isValidSpawn((state, level, position, type) -> false)
                    .isRedstoneConductor((state, level, position) -> false)
                    .isSuffocating((state, level, position) -> false)
                    .isViewBlocking((state, level, position) -> false)));

    /**
     * Inert two-block command-chair backrest.  Replaces the iron trapdoors the
     * command dais used to lean on, which every redstone pulse in the console
     * bank swung open.
     */
    public static final RegistryObject<Block> COMMAND_SEAT_BACK = BLOCKS.register(
            "command_seat_back",
            () -> new CommandSeatBackBlock(BlockBehaviour.Properties.copy(
                    Blocks.POLISHED_DEEPSLATE).strength(2.0F, 12.0F)
                    .noOcclusion()
                    .isRedstoneConductor((state, level, position) -> false)
                    .isSuffocating((state, level, position) -> false)
                    .isViewBlocking((state, level, position) -> false)));

    public static final RegistryObject<LiquidBlock> LCL_BLOCK = BLOCKS.register(
            "lcl",
            () -> new LiquidBlock(ModFluids.LCL_SOURCE,
                    BlockBehaviour.Properties.copy(Blocks.WATER)
                            .mapColor(net.minecraft.world.level.material.MapColor.COLOR_ORANGE)
                            // No emission: draining 44 layers (~91k cells) re-lit the whole
                            // bay and stalled the render thread; the cages have floodlights.
                            .noLootTable()));

    public static final RegistryObject<Block> C17_ENTRY_DOOR = BLOCKS.register("c17_entry_door",
            () -> new com.projectseele.world.CityPersonnelDoorR44(BlockBehaviour.Properties.copy(Blocks.BIRCH_DOOR).noOcclusion()));
    public static final RegistryObject<Block> C17_GLASS_DOOR = BLOCKS.register("c17_glass_door",
            () -> new com.projectseele.world.CityPersonnelDoorR44(BlockBehaviour.Properties.copy(Blocks.GLASS).noOcclusion()));
    public static final RegistryObject<Block> COMFORT17_STRUCTURE = BLOCKS.register("comfort17_structure",
            () -> new com.projectseele.world.Comfort17StructureBlock(BlockBehaviour.Properties.copy(Blocks.SMOOTH_QUARTZ)
                    .dynamicShape().noOcclusion().noLootTable()));
    public static final RegistryObject<Block> COMFORT17_FURNACE = BLOCKS.register("comfort17_furnace",
            () -> new com.projectseele.world.Comfort17FurnaceBlock(BlockBehaviour.Properties.copy(Blocks.SMOOTH_QUARTZ)
                    .dynamicShape().noOcclusion().noLootTable()));

    public static final RegistryObject<Block> RESIDENTIAL_FIXTURE = BLOCKS.register("residential_fixture",
            () -> new com.projectseele.world.ResidentialFixture(BlockBehaviour.Properties.copy(Blocks.WHITE_CONCRETE)
                    .dynamicShape().lightLevel(s -> switch (s.getValue(com.projectseele.world.ResidentialFixture.KIND)) {
                        case WARD_LAMP -> 13;
                        case FLAT_LAMP, WARD_DIFFUSER -> 11;
                        case WARD_LIGHT_WALL -> 7;
                        default -> 0;
                    })));

    public static final RegistryObject<Block> RESIDENTIAL_FUTON = BLOCKS.register("residential_futon",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED), 2.5, 0.5, 15.5, 16));

    public static final RegistryObject<Block> STEEL_COT = BLOCKS.register("steel_cot",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED).dynamicShape(), 8.7, -5.5, 15.1, 24.6));
    /** Rei's room on the Lilith level (owner 2026-12-10): the steel cot without the blood on its pillow and sheet. */
    public static final RegistryObject<Block> LAB_COT = BLOCKS.register("lab_cot",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED).dynamicShape(), 8.7, -5.5, 15.1, 24.6));
    public static final RegistryObject<Block> CLINICAL_BED = BLOCKS.register("clinical_bed",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED).dynamicShape(), 11.50, -2.5, 18.5, 18.0));

    public static final RegistryObject<Block> APARTMENT_FUTON = BLOCKS.register("apartment_futon",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED).dynamicShape(),
                    2.75, -1.8, 17.8, 20.6));
    public static final RegistryObject<Block> APARTMENT_BED = BLOCKS.register("apartment_bed",
            () -> new com.projectseele.world.ResidentialFuton(BlockBehaviour.Properties.copy(Blocks.WHITE_BED).dynamicShape(),
                    7.5, -2.1, 18.1, 20.6));
    public static final RegistryObject<Block> WARD_DOOR = BLOCKS.register("ward_door",
            () -> new com.projectseele.world.ResidentialWardDoor(BlockBehaviour.Properties.copy(Blocks.BIRCH_DOOR)));

    private ModBlocks() {}
}
