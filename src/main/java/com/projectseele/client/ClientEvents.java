package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.render.EntryPlugCarrierRenderer;
import com.projectseele.client.render.EvaUnit01Renderer;
import com.projectseele.client.render.EvaMotionEngineV2;
import com.projectseele.client.render.EvaPoseGraph;
import com.projectseele.client.render.LocalTriangleMeshLayer;
import com.projectseele.client.render.LocalVisualAssetFingerprint;
import com.projectseele.client.render.NervCarrierPlatformRenderer;
import com.projectseele.client.render.NervCommandSeatRenderer;
import com.projectseele.client.render.GendoPoseArmLayer;
import com.projectseele.client.render.NervArmamentStationRenderer;
import com.projectseele.client.render.NervSiloDoorRenderer;
import com.projectseele.client.render.NervHangarDoorRenderer;
import com.projectseele.client.render.NervSlidingDoorRenderer;
import com.projectseele.client.render.NervLiftDoorRenderer;
import com.projectseele.client.render.RamielRenderer;
import com.projectseele.client.render.TrainingPilotRenderer;
import com.projectseele.client.render.LilithRenderer;
import com.projectseele.client.render.ColossalHumanoidRenderer;
import com.projectseele.client.render.HybridAddonRenderer;
import com.projectseele.client.render.RiggedAngelLayer;
import com.projectseele.registry.ModEntities;
import com.projectseele.registry.ModFluids;
import com.projectseele.registry.ModBlocks;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientEvents
{
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event)
    {
        event.enqueueWork(() ->
        {
            LocalPrivateShaderBootstrapR46.installAndSelect();
            if (com.projectseele.cinema.CinemaClock.ACTIVE) com.projectseele.client.cinema.CinemaDirector.install();
            ItemBlockRenderTypes.setRenderLayer(ModFluids.LCL_SOURCE.get(),
                    RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FLOWING_LCL.get(),
                    RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModBlocks.CLEAR_GLASS.get(),
                    RenderType.cutout());
            ItemBlockRenderTypes.setRenderLayer(ModBlocks.ONE_WAY_GLASS.get(),
                    RenderType.cutout());
            // Cutout avoids sorting millions of translucent shell faces while
            // transparent texels still reveal the real dimension sky.
            ItemBlockRenderTypes.setRenderLayer(
                    ModBlocks.GEOFRONT_SKYWEAVE.get(), RenderType.cutout());
        });
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event)
    {
        event.registerEntityRenderer(ModEntities.YASHIMA_CANNON_R52.get(),com.projectseele.client.render.YashimaCannonRendererR52::new);
        if (ModEntities.MISATO_CAR_R66 != null)
            event.registerEntityRenderer(ModEntities.MISATO_CAR_R66.get(), com.projectseele.client.render.MisatoCarRendererR66::new);
        event.registerBlockEntityRenderer(com.projectseele.registry.ModBlockEntities.DEAD_SEA_ARCHIVE.get(),com.projectseele.client.render.DeadSeaArchiveRendererR45::new);
        event.registerEntityRenderer(ModEntities.RAMIEL.get(), RamielRenderer::new);
        event.registerEntityRenderer(ModEntities.GAGHIEL.get(), com.projectseele.client.render.GaghielRendererR50::new);
        event.registerEntityRenderer(ModEntities.EVA_UNIT01.get(), EvaUnit01Renderer::new);
        event.registerEntityRenderer(ModEntities.EVA_UNIT00.get(), EvaUnit01Renderer::new);
        event.registerEntityRenderer(ModEntities.EVA_UNIT02.get(), EvaUnit01Renderer::new);
        event.registerEntityRenderer(ModEntities.EVA_PROTOTYPE.get(), EvaUnit01Renderer::new);
        event.registerEntityRenderer(ModEntities.INDUSTRIAL_MEMBER.get(), com.projectseele.client.render.IndustrialMemberRenderer::new);
        event.registerBlockEntityRenderer(com.projectseele.registry.ModBlockEntities.STATION_DEPARTURE_BOARD.get(),com.projectseele.client.render.StationDepartureBoardRenderer::new);
        event.registerBlockEntityRenderer(com.projectseele.registry.ModBlockEntities.PERIOD_FIXTURE.get(),com.projectseele.client.render.PeriodFixtureRenderer::new);
        event.registerBlockEntityRenderer(com.projectseele.registry.ModBlockEntities.WALL_ARTWORK.get(),com.projectseele.client.render.WallArtworkRenderer::new);
        event.registerBlockEntityRenderer(com.projectseele.registry.ModBlockEntities.NERV_ACCESS_READER.get(),com.projectseele.client.render.NervAccessReaderRendererR44::new);
        event.registerEntityRenderer(ModEntities.ENTRY_PLUG_CARRIER.get(),
                EntryPlugCarrierRenderer::new);
        event.registerEntityRenderer(ModEntities.TRAINING_PILOT.get(),
                TrainingPilotRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_STAFF.get(),com.projectseele.client.render.NervStaffRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_CARRIER_PLATFORM.get(),
                NervCarrierPlatformRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_LIFT_CABIN.get(),
                NervCarrierPlatformRenderer::new);
        event.registerEntityRenderer(ModEntities.CLINICAL_REST.get(), NervCommandSeatRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_COMMAND_SEAT.get(),
                NervCommandSeatRenderer::new);
        event.registerEntityRenderer(ModEntities.PILOT_REST_SEAT_R47.get(),
                NervCommandSeatRenderer::new);
        event.registerEntityRenderer(com.projectseele.registry.SeeleConferenceEntitiesR47.MONOLITH.get(),
                com.projectseele.client.render.SeeleMonolithRendererR47::new);
        event.registerEntityRenderer(com.projectseele.registry.SeeleConferenceEntitiesR47.DESK.get(),
                com.projectseele.client.render.SeeleMonolithRendererR47::new);
        event.registerEntityRenderer(ModEntities.NERV_ARMAMENT_STATION.get(),
                NervArmamentStationRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_SILO_DOOR.get(),
                NervSiloDoorRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_HANGAR_DOOR.get(),
                NervHangarDoorRenderer::new);
        event.registerEntityRenderer(ModEntities.UN_TRANSPORT.get(),com.projectseele.client.render.UNTransportRenderer::new);
        event.registerEntityRenderer(ModEntities.CAR_TRAIN_R66.get(),com.projectseele.client.render.CarTrainRendererR66::new);
        event.registerEntityRenderer(ModEntities.NERV_SLIDING_DOOR.get(),
                NervSlidingDoorRenderer::new);
        event.registerEntityRenderer(ModEntities.NERV_LIFT_DOOR.get(),
                NervLiftDoorRenderer::new);
        event.registerEntityRenderer(ModEntities.SACHIEL.get(), context -> new HybridAddonRenderer<>(context,
                ColossalHumanoidRenderer.Style.SACHIEL, "sachiel", 5.0F));
        event.registerEntityRenderer(ModEntities.SHAMSHEL.get(),
                context -> new HybridAddonRenderer<>(context, ColossalHumanoidRenderer.Style.SHAMSHEL,"shamshel",5.0F));
        event.registerEntityRenderer(ModEntities.ZERUEL.get(),
                context -> new HybridAddonRenderer<>(context, ColossalHumanoidRenderer.Style.ZERUEL,"zeruel",5.0F));
        event.registerEntityRenderer(ModEntities.ISRAFEL.get(), context -> new HybridAddonRenderer<>(context,
                ColossalHumanoidRenderer.Style.SACHIEL, "israfel", 5.0F));
        event.registerEntityRenderer(ModEntities.LILITH.get(), LilithRenderer::new);
        event.registerEntityRenderer(ModEntities.MASS_PRODUCTION_EVA.get(), context -> new HybridAddonRenderer<>(context,
                ColossalHumanoidRenderer.Style.MASS_PRODUCTION, "mass_production_eva", 6.5F));
    }

    @SubscribeEvent
    public static void onAddRenderLayers(EntityRenderersEvent.AddLayers event)
    {
        PlayerRenderer standard = event.getSkin("default");
        if (standard != null)
        {
            standard.addLayer(new GendoPoseArmLayer(standard, false));
            standard.addLayer(new com.projectseele.client.render.PlugPilotLimbLayerR64<>(standard, false));
        }
        PlayerRenderer slim = event.getSkin("slim");
        if (slim != null)
        {
            slim.addLayer(new GendoPoseArmLayer(slim, true));
            slim.addLayer(new com.projectseele.client.render.PlugPilotLimbLayerR64<>(slim, true));
        }
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event)
    {
        event.registerAboveAll("angel_alarm", AlarmOverlay.INSTANCE);
        // The plug's inside and the LCL lie over the picture and under every readout.
        event.registerAboveAll("eva_plug_interior_r64",com.projectseele.client.cockpit.PilotCockpitR64.OVERLAY);
        event.registerAboveAll("eva_cockpit",(gui,g,p,w,h)->{if(!FirstBattleClient.active())EvaHud.COCKPIT.render(gui,g,p,w,h);});
        event.registerAboveAll("eva_combat_r31",EvaCombatHudR31.OVERLAY);
        event.registerAboveAll("sniper_scope", EvaHud.SCOPE);
        event.registerAboveAll("plug_insertion", EvaHud.INSERTION);
        // The pilot's chat: in the plug it is a window on the wall, not the game's chat.
        event.registerAboveAll("eva_plug_chat_r64",com.projectseele.client.cockpit.PilotChatPanelR64.OVERLAY);
        // The eject warning, over the plug's other windows, in whatever view the pilot has.
        event.registerAboveAll("eva_plug_eject_r64",(gui,g,p,w,h)->com.projectseele.client.cockpit.PlugEjectConfirmR64.render(g,w,h));
        event.registerAboveAll("nuclear_flash", EvaHud.NUCLEAR_FLASH);
        event.registerAboveAll("eva_command_feed_capture", EvaCommandFeedClient.CAPTURE_OVERLAY);
        event.registerAboveAll("first_battle",FirstBattleClient.OVERLAY);
        event.registerAboveAll("sachiel_prologue_r66",SachielPrologueClientR66.OVERLAY);
        // R66 command bridge: the name of the console key under the crosshair.
        event.registerAboveAll("deck_key_r66",DeckHoverR66.OVERLAY);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event)
    {
        event.register(Keybinds.CYCLE_WEAPON);
        event.register(Keybinds.EVA_DASH);
        event.register(Keybinds.COMMAND_RADIO);
        event.register(Keybinds.TOGGLE_AT_FIELD);
        event.register(Keybinds.EXIT_EVA);
        event.register(Keybinds.TOGGLE_PRONE);
        event.register(Keybinds.CANCEL_LAUNCH);
        event.register(Keybinds.EJECT_CANCEL);
        event.register(Keybinds.UMBILICAL);
        event.register(Keybinds.LAUNCH_BOARD);
        event.register(Keybinds.COMMANDER_POSE);
        event.register(Keybinds.UN_EYE_LASER);
        event.register(Keybinds.UN_FLIGHT);
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event)
    {
        event.registerReloadListener(com.projectseele.client.render.HeavyTextureLoad.reloadListener());
        event.registerReloadListener((ResourceManagerReloadListener) resourceManager ->
        {
            LocalTriangleMeshLayer.clearCache();
            com.projectseele.client.render.DeadSeaArchiveRendererR45.clearCache();
            RiggedAngelLayer.clearCache();
            com.projectseele.client.render.EvaFootPlacement.clear();
            LocalVisualAssetFingerprint.clearCache();
            com.projectseele.client.render.GroundHatchTurfR64.forget();
            EvaPoseGraph.reload(resourceManager);
            EvaMotionEngineV2.reload(resourceManager);
            EvaUnit01Renderer.prewarmLocalBodyMeshes(resourceManager);
            com.projectseele.client.render.RamielRenderer.prewarmSourceModel();
        });
    }
}
