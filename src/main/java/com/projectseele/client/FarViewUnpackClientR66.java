package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.screen.FarViewUnpackScreenR66;
import com.projectseele.farview.FarViewCodec;
import com.projectseele.farview.FarViewUnpacker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * The small client pack ships its far view as XZ with a marker file beside it (FarViewMarker). The first title screen of
 * a session looks for markers once; with none, as in every other install, nothing else happens.
 * <p>
 * Only before any world was joined: Distant Horizons opens its database with the level, so until then nobody else has
 * it. Two writers would not damage it (SQLite locks, and the update skips a row written since), but DH gives up a save
 * after three seconds of waiting for the lock, and its far view would load against the conversion for disk and cores.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class FarViewUnpackClientR66
{
    private static boolean looked;

    @SubscribeEvent public static void joined(ClientPlayerNetworkEvent.LoggingIn event)
    {
        looked = true;
    }

    @SubscribeEvent public static void opening(ScreenEvent.Opening event)
    {
        if (looked || !(event.getNewScreen() instanceof TitleScreen)) return;
        looked = true;
        try
        {
            List<Path> markers = FarViewUnpacker.markers(Minecraft.getInstance().gameDirectory.toPath());
            if (markers.isEmpty()) return;
            String version = ModList.get().getModContainerById("distanthorizons").map(mod -> mod.getModInfo().getVersion().toString()).orElse("absent");
            if (!version.equals(FarViewCodec.DH_VERSION))
            {
                ProjectSeele.LOGGER.info("Far view left packed: Distant Horizons is {}, not {}", version, FarViewCodec.DH_VERSION);
                return;
            }
            event.setNewScreen(new FarViewUnpackScreenR66(event.getNewScreen(), markers));
        }
        catch (IOException | RuntimeException failure)
        {
            ProjectSeele.LOGGER.warn("Far view left packed", failure);
        }
    }

    private FarViewUnpackClientR66() {}
}
