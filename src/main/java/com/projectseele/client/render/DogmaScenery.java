package com.projectseele.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.projectseele.ProjectSeele;
import com.projectseele.world.FacilitySchemaV2;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import com.projectseele.client.RamielTerrainDepthR64;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Surveyed scenery. Opaque geometry writes depth before the lake and LCL translucent passes. */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class DogmaScenery
{
    private static final ResourceLocation MODEL = new ResourceLocation(ProjectSeele.MODID, "geofront/survey_sculptures.bin.gz");
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    private static final float OUTDOOR_ALBEDO = .75F;
    /** Inside one texel of the 16 px swatch, also of a 32 or 64 px pack's, so the planar UVs below sample one colour. */
    private static final float SWATCH_TEXEL = 34.5F / 64F;
    private static final float SWATCH_SPREAD = 1F / 32768F;
    private static final List<Piece> PIECES = new ArrayList<>();
    private static boolean attempted;
    private static boolean shaderLighting;
    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> lastLevel = new java.lang.ref.WeakReference<>(null);
    private static boolean surveyedWorld;

    private record Piece(VertexBuffer buffer, AABB bounds, int x, int y, int z) {}

    private static void clear()
    {
        for (Piece piece : PIECES) piece.buffer.close();
        PIECES.clear();
        attempted = false;
    }

    @Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Reload
    {
        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent event)
        {
            event.registerReloadListener((ResourceManagerReloadListener) manager ->
                RenderSystem.recordRenderCall(DogmaScenery::clear));
        }
    }

    private static int[] channelTable(boolean underground)
    {
        int[] table = new int[256];
        for (int i = 0; i < table.length; i++)
        {
            // The shader composite receives linear radiance. An sRGB swatch submitted directly
            // is tone-mapped a second time, losing the creases of the face and mirror frame.
            double srgb = i / 255.0;
            double linear = srgb <= .04045 ? srgb / 12.92 : Math.pow((srgb + .055) / 1.055, 2.4);
            table[i] = shaderLighting ? (int)Math.round(255 * linear * (underground ? .38 : .55)) : i;
        }
        return table;
    }

    private static void load()
    {
        var resource = Minecraft.getInstance().getResourceManager().getResource(MODEL);
        attempted = true;
        if (resource.isEmpty()) return;
        try (var input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resource.get().open()))))
        {
            if (input.readInt() != 0x45564131) throw new IOException("Invalid scenery header");
            int pieces = input.readUnsignedShort();
            if (pieces > 64) throw new IOException("Too many survey pieces");
            for (int piece = 0; piece < pieces; piece++)
            {
                int x = input.readInt(), y = input.readInt(), z = input.readInt();
                AABB bounds = new AABB(input.readFloat(), input.readFloat(), input.readFloat(),
                        input.readFloat(), input.readFloat(), input.readFloat()).move(x, y, z);
                int count = input.readInt(), indices = input.readInt();
                if (count <= 0 || count > 350000 || indices <= 0 || indices > 1500000 || indices % 3 != 0)
                    throw new IOException("Invalid survey piece size");
                int[] lut = channelTable(y < 0);
                float[] positions = new float[count * 3];
                int[] colours = new int[count];
                for (int v = 0; v < count; v++)
                {
                    for (int axis = 0; axis < 3; axis++) positions[3 * v + axis] = input.readFloat();
                    colours[v] = input.readInt();
                }
                boolean outdoor = y > 0;
                // BufferBuilder(int) allocates six bytes for each unit of its argument (1.20.1): given the byte
                // count it took six times the mesh, 113.6 MiB of native memory for 18.9 MiB of vertices on each load.
                BufferBuilder builder = new BufferBuilder(((outdoor ? 36 : 16) * indices + 5) / 6);
                builder.begin(VertexFormat.Mode.TRIANGLES, outdoor ? DefaultVertexFormat.NEW_ENTITY : DefaultVertexFormat.POSITION_COLOR);
                int[] triangle = new int[3];
                Vector3f a = new Vector3f(), b = new Vector3f(), along = new Vector3f(), across = new Vector3f();
                for (int n = 0; n < indices; n += 3)
                {
                    for (int k = 0; k < 3; k++) {
                        int v = input.readInt();
                        if (v < 0 || v >= count) throw new IOException("Invalid survey index");
                        triangle[k] = v * 3;
                    }
                    int p = triangle[0], q = triangle[1], t = triangle[2];
                    a.set(positions[q]-positions[p], positions[q+1]-positions[p+1], positions[q+2]-positions[p+2]);
                    b.set(positions[t]-positions[p], positions[t+1]-positions[p+1], positions[t+2]-positions[p+2]);
                    a.cross(b);
                    if (a.lengthSquared() > 1e-12F) a.normalize(); else a.set(0,1,0);
                    // The original vertex colours included a fixed daylight term. Recover the swatch
                    // before the native entity shader applies the current sun, weather, lightmap and fog.
                    // OUTDOOR_ALBEDO then takes the near-white swatch down to a light grey, as white concrete is.
                    float baked = (.54F + .4F * Math.max(0F,(.48F*a.x+.76F*a.y-.44F*a.z)/.9998F) + .1F*Math.max(0F,a.y)) / OUTDOOR_ALBEDO;
                    // Oculus extends this buffer with the pack's tangent, worked out from the UVs. With one UV on every
                    // vertex there was none, the pack's labPBR normal mapping lost the face's direction, and every face took
                    // the full sun: the collectors blew out white by day and glowed at night (owner, 12-03 and 12-05).
                    // A UV laid flat in each triangle's plane gives it a tangent there.
                    along.set(Math.abs(a.y) < .9F ? 0F : 1F, Math.abs(a.y) < .9F ? 1F : 0F, 0F).cross(a).normalize();
                    across.set(a).cross(along);
                    for (int v : triangle) {
                        int c = colours[v/3];
                        int red = c >> 16 & 255, green = c >> 8 & 255, blue = c & 255;
                        var vertex = builder.vertex(positions[v],positions[v+1],positions[v+2]);
                        if (outdoor) vertex.color(Math.min(255,Math.round(red/baked)), Math.min(255,Math.round(green/baked)),
                                Math.min(255,Math.round(blue/baked)),255)
                                .uv(SWATCH_TEXEL + SWATCH_SPREAD * (along.x*positions[v] + along.y*positions[v+1] + along.z*positions[v+2]),
                                        SWATCH_TEXEL + SWATCH_SPREAD * (across.x*positions[v] + across.y*positions[v+1] + across.z*positions[v+2]))
                                .overlayCoords(OverlayTexture.NO_OVERLAY)
                                .uv2(LightTexture.pack(0,15)).normal(a.x,a.y,a.z).endVertex();
                        else vertex.color(lut[red],lut[green],lut[blue],255).endVertex();
                    }
                }
                var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(builder.end());
                VertexBuffer.unbind();
                PIECES.add(new Piece(buffer, bounds, x, y, z));
            }
            if (input.read() != -1) throw new IOException("Trailing scenery data");
        }
        catch (Exception e)
        {
            clear();
            attempted = true;
            ProjectSeele.LOGGER.error("Unable to load GeoFront survey sculptures", e);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event)
    {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || ShaderShadowPassR44.active()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().equals(FacilitySchemaV2.DIMENSION)) return;
        if (lastLevel.get() != mc.level)
        {
            lastLevel = new java.lang.ref.WeakReference<>(mc.level);
            var server = mc.getSingleplayerServer();
            surveyedWorld = server == null || java.nio.file.Files.isRegularFile(server.getWorldPath(
                    net.minecraft.world.level.storage.LevelResource.ROOT).resolve("r52/survey_scenery.json"));
        }
        if (!surveyedWorld) return;
        var camera = event.getCamera().getPosition();
        // These installations occupy two separated elevations of the private survey world.
        if (Math.abs(camera.y + 1237) > 110 && Math.abs(camera.y - 120) > 480) return;
        boolean shaders = ShaderShadowPassR44.enabled();
        if (shaderLighting != shaders)
        {
            clear();
            shaderLighting = shaders;
        }
        if (!attempted) load();
        boolean outdoor = camera.y > -360;
        var state = outdoor ? RenderType.entitySolid(WHITE) : RenderType.debugQuads();
        boolean started = false, borrowed = false;
        try {
            for (Piece piece : PIECES)
            {
                // Distant Horizons no longer draws the collectors' collision cells (DhSurveyCollisionR66Mixin), so past
                // this range nothing stands in for them: keep the 200-block towers to the far shores of the map.
                double reach = outdoor ? 2048.0 : 1024.0;
                if ((piece.y > 0) != outdoor || piece.bounds.distanceToSqr(camera) > reach * reach
                        || !event.getFrustum().isVisible(piece.bounds)) continue;
                if (!started) {
                    if (outdoor) borrowed = RamielTerrainDepthR64.beginScenery(event.getProjectionMatrix());
                    state.setupRenderState();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(true);
                    RenderSystem.disableCull();
                    RenderSystem.disableBlend();
                    started = true;
                }
                Matrix4f view = new Matrix4f(event.getPoseStack().last().pose())
                        .translate((float)(piece.x - camera.x), (float)(piece.y - camera.y), (float)(piece.z - camera.z));
                piece.buffer.bind();
                piece.buffer.drawWithShader(view, event.getProjectionMatrix(), outdoor ? RenderSystem.getShader() : GameRenderer.getPositionColorShader());
            }
        } finally {
            if (started) {
                VertexBuffer.unbind();
                RenderSystem.enableCull();
                state.clearRenderState();
            }
            if (borrowed) RamielTerrainDepthR64.end();
        }
    }
}
