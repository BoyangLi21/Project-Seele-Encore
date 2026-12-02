package com.projectseele.client.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.projectseele.ProjectSeele;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * R66 Sachiel prologue: the UN's gunship, fighter, battery, gun and N² mine (mesh/prologue_un_r66.json, built by
 * tools/build_prologue_un_r66.py), drawn through the ordinary rigid-machinery path in the UN or the burnt livery.
 */
public final class PrologueMeshesR66
{
    private static final ResourceLocation PAINT = new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    private static final Map<String, RigidMachineryPartR44> MESHES = new HashMap<>();
    private static JsonObject source;
    private static boolean failed;

    private PrologueMeshesR66() {}

    private static JsonObject source()
    {
        if (source == null && !failed)
        {
            try (var reader = Minecraft.getInstance().getResourceManager()
                    .getResource(new ResourceLocation(ProjectSeele.MODID, "mesh/prologue_un_r66.json")).orElseThrow().openAsReader())
            {
                var root = JsonParser.parseReader(reader).getAsJsonObject();
                if (root.get("stride").getAsInt() != 5 || !root.getAsJsonObject("palettes").has("un") || !root.getAsJsonObject("palettes").has("wreck"))
                    throw new IllegalStateException("unexpected layout");
                source = root;
            }
            catch (Exception error)
            {
                failed = true;
                ProjectSeele.LOGGER.error("R66 prologue UN meshes could not be read; the aircraft and batteries are not drawn", error);
            }
        }
        return source;
    }

    /** Draws a part; false if the meshes could not be read. */
    public static boolean draw(String part, boolean wreck, PoseStack poses, MultiBufferSource buffers, int light)
    {
        var root = source();
        if (root == null || !root.getAsJsonObject("parts").has(part)) return false;
        var mesh = MESHES.computeIfAbsent(part + (wreck ? "/wreck" : "/un"), key ->
        {
            var palette = root.getAsJsonObject("palettes").getAsJsonArray(wreck ? "wreck" : "un");
            var a = root.getAsJsonObject("parts").getAsJsonArray(part);
            double[] values = new double[a.size() / 5 * 6];
            for (int i = 0, o = 0; i + 4 < a.size(); i += 5)
            {
                var colour = palette.get(a.get(i + 3).getAsInt()).getAsJsonArray();
                double shade = a.get(i + 4).getAsDouble();
                for (int k = 0; k < 3; k++) values[o++] = a.get(i + k).getAsDouble();
                for (int k = 0; k < 3; k++) values[o++] = Math.min(1, colour.get(k).getAsDouble() / 255 * shade);
            }
            return RigidMachineryPartR44.trianglesNormalizedR52(values).withTexture(PAINT);
        });
        mesh.draw(poses, buffers, light);
        return true;
    }

    /** A named list of points in the mesh file ("rotors", "nozzles"), or an empty array. */
    public static float[][] points(String name)
    {
        var root = source();
        if (root == null || !root.has(name)) return new float[0][];
        var a = root.getAsJsonArray(name);
        float[][] out = new float[a.size()][3];
        for (int i = 0; i < a.size(); i++) for (int k = 0; k < 3; k++) out[i][k] = a.get(i).getAsJsonArray().get(k).getAsFloat();
        return out;
    }

    /** A moving part's pivot in its base's frame ("launcher_pod", "gun_head"). */
    public static float[] pivot(String part)
    {
        var root = source();
        if (root == null || !root.has("pivots") || !root.getAsJsonObject("pivots").has(part)) return new float[3];
        var a = root.getAsJsonObject("pivots").getAsJsonArray(part);
        return new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    public static void clear()
    {
        MESHES.clear();
        source = null;
        failed = false;
    }
}
