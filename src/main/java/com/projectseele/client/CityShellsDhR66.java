package com.projectseele.client;

import com.projectseele.ProjectSeele;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Owner 2026-12-03: while the city sank, its far half looked pasted on. The stand-in shells (CitySkylineR66) were
 * hollow face lists drawn over the finished picture in a flat palette, cut off at the street, so a sinking tower was a
 * pale see-through stub. Here each surveyed tower's shell is a Distant Horizons box group: every surveyed face is a
 * solid slab one block deep, DH draws the groups in its own pass with the shader pack's DH program, so they are lit,
 * fogged and graded like DH's far buildings and hidden by the far terrain, and a tower sinks into its shaft by moving
 * its group origin. Lit windows are a second group per tower with block light, switched on at night.
 * <p>
 * DH is reached by reflection (its API package is stable from 2.1 on; the project does not compile against DH).
 */
final class CityShellsDhR66
{
    /** A shell face lies this far behind the surveyed face, so a tower DH still draws (before its rebuild) hides it. */
    private static final double INSET = 0.06;
    /** Lit windows lie in front of their dark face and still behind the surveyed face. */
    private static final double LIT_INSET = 0.03;
    private static final Color LIT = new Color(245, 201, 125);
    private static final int FAILURES_BEFORE_OFF = 3;

    private static Object register;
    private static Object[] base, lights;
    private static int count;
    private static double[] originX, originZ, shownY;
    private static boolean[] shownActive, shownLit;
    private static boolean failed;
    private static int failures;
    private static boolean dhOn;
    private static long lastFrame = -1;

    /** Distant Horizons draws the shells this frame; the flat overlay then leaves them out. */
    static boolean drawing()
    {
        return register != null && !failed && dhOn;
    }

    private static boolean wanted()
    {
        // Owner 12-09, far towers "covered by the far hills" after a rise: under a shader pack (Oculus 1.8 with the
        // SEELE Complementary pack, which has no dh_generic program) DH's box groups come out pale and behind the DH
        // terrain they stand in front of. Without a pack they are right. The flat shells are right in both, so a pack
        // in use gets those.
        if (com.projectseele.client.render.ShaderShadowPassR44.enabled()) return false;
        try { return com.projectseele.config.SeeleConfig.CITY_SHELLS_THROUGH_DH.get(); }
        catch (IllegalStateException notLoaded) { return true; }
    }

    /** Game thread, every client tick: keep the groups registered with the level DH draws, or take them away. */
    static void tick(ClientLevel bound, byte[] survey, int towers)
    {
        if (failed) return;
        try
        {
            Object current = null;
            dhOn = false;
            if (bound != null && survey != null && wanted() && Api.available())
            {
                dhOn = Api.rendering();
                if (dhOn) current = Api.register();
            }
            if (current == register) return;
            unregister();
            if (current != null) registerAll(current, survey, towers);
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError | IOException failure)
        {
            fail("registering", failure);
        }
    }

    private static void registerAll(Object target, byte[] survey, int towers) throws ReflectiveOperationException, IOException
    {
        Object[] made = new Object[towers], madeLights = new Object[towers];
        double[] x = new double[towers], y = new double[towers], z = new double[towers];
        int boxes = 0, lit = 0;
        try (var in = new DataInputStream(new ByteArrayInputStream(survey)))
        {
            in.skipNBytes(6);
            for (int i = 0; i < towers; i++)
            {
                short[] s = new short[8];
                for (int k = 0; k < 8; k++) s[k] = in.readShort();
                int n = in.readInt();
                List<Object> shell = new ArrayList<>(n), windows = new ArrayList<>();
                for (int q = 0; q < n; q++)
                {
                    int face = in.readUnsignedByte(), plane = in.readShort(), u = in.readShort(), w = in.readShort();
                    int length = in.readUnsignedByte(), height = in.readUnsignedByte();
                    int r = in.readUnsignedByte(), g = in.readUnsignedByte(), b = in.readUnsignedByte(), glow = in.readUnsignedByte();
                    shell.add(Api.box(slab(face, plane, u, w, length, height, INSET), new Color(r, g, b), false));
                    if (glow != 0) windows.add(Api.box(slab(face, plane, u, w, length, height, LIT_INSET), LIT, true));
                }
                x[i] = s[0]; y[i] = s[1]; z[i] = s[2];
                made[i] = Api.group("projectseele:city_shell_" + i, s[0], s[1], s[2], shell, 0);
                if (!windows.isEmpty()) madeLights[i] = Api.group("projectseele:city_windows_" + i, s[0], s[1], s[2], windows, 15);
                boxes += shell.size();
                lit += windows.size();
            }
        }
        // DH calls this before it draws each group; the first call in a frame places every tower for that frame.
        Consumer<Object> prepare = param -> CitySkylineR66.dhShellFrame();
        for (int i = 0; i < towers; i++)
        {
            Api.prepare(made[i], prepare);
            Api.add(target, made[i]);
            if (madeLights[i] != null) Api.add(target, madeLights[i]);
        }
        register = target;
        base = made;
        lights = madeLights;
        count = towers;
        originX = x;
        originZ = z;
        shownY = y;
        shownActive = new boolean[towers];
        shownLit = new boolean[towers];
        lastFrame = -1;
        ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: shells drawn by Distant Horizons, {} boxes and {} lit-window boxes in {} towers", boxes, lit, towers);
    }

    /** Local box of one surveyed face (face 0..4 = +X, -X, +Z, -Z, top), one block deep behind it. */
    static double[] slab(int face, int plane, int u, int w, int length, int height, double inset)
    {
        return switch (face)
        {
            case 0 -> new double[]{plane - 1, w, u, plane - inset, w + height, u + length};
            case 1 -> new double[]{plane + inset, w, u, plane + 1, w + height, u + length};
            case 2 -> new double[]{u, w, plane - 1, u + length, w + height, plane - inset};
            case 3 -> new double[]{u, w, plane + inset, u + length, w + height, plane + 1};
            default -> new double[]{u, plane - 1, w, u + length, plane - inset, w + height};
        };
    }

    /** First caller of a frame wins; DH also asks once per group in its shadow pass, with the same answer. */
    static boolean newFrame(long frame)
    {
        if (frame == lastFrame) return false;
        lastFrame = frame;
        return true;
    }

    /** Render thread: one tower's shell for this frame. */
    static void apply(int tower, boolean active, double y, boolean lit)
    {
        if (!drawing() || tower >= count) return;
        try
        {
            if (active && y != shownY[tower])
            {
                Api.origin(base[tower], originX[tower], y, originZ[tower]);
                if (lights[tower] != null) Api.origin(lights[tower], originX[tower], y, originZ[tower]);
                shownY[tower] = y;
            }
            if (active != shownActive[tower])
            {
                Api.active(base[tower], active);
                shownActive[tower] = active;
            }
            boolean windows = active && lit && lights[tower] != null;
            if (windows != shownLit[tower])
            {
                Api.active(lights[tower], windows);
                shownLit[tower] = windows;
            }
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError failure)
        {
            fail("placing", failure);
        }
    }

    static void hideAll()
    {
        if (!drawing()) return;
        for (int i = 0; i < count; i++) apply(i, false, shownY[i], false);
    }

    private static void unregister()
    {
        Object old = register;
        if (old == null) return;
        register = null;
        for (int i = 0; i < count; i++)
        {
            for (Object group : new Object[]{base[i], lights[i]})
            {
                if (group == null) continue;
                try { Api.remove(old, group); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError gone) { }
            }
        }
        base = lights = null;
        count = 0;
        ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: shells no longer drawn by Distant Horizons");
    }

    private static void fail(String what, Throwable failure)
    {
        if (++failures >= FAILURES_BEFORE_OFF || register == null)
        {
            ProjectSeele.LOGGER.warn("Tokyo-3 far towers R66: Distant Horizons shells off for this session ({}), the flat shells stand in", what, failure);
            hideQuietly();
            failed = true;
            unregister();
        }
        else ProjectSeele.LOGGER.warn("Tokyo-3 far towers R66: Distant Horizons shells failed while {}", what, failure);
    }

    private static void hideQuietly()
    {
        if (register == null) return;
        for (int i = 0; i < count; i++)
        {
            for (Object group : new Object[]{base[i], lights[i]})
            {
                if (group == null) continue;
                try { Api.active(group, false); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
            }
        }
    }

    /** Distant Horizons' API (com.seibel.distanthorizons.api), resolved once. */
    private static final class Api
    {
        private static boolean resolved, ok;
        private static Field factory, world, configs;
        private static Method worldLoaded, level, renderRegister, create, add, remove, getId, setActive, setOrigin,
                setSky, setBlock, setPre, graphics, generic, enabled, genericEnabled, value;
        private static Constructor<?> vec, box;
        private static Object stone, illuminated;

        static boolean available()
        {
            if (resolved) return ok;
            resolved = true;
            try
            {
                Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
                factory = delayed.getField("customRenderObjectFactory");
                world = delayed.getField("worldProxy");
                configs = delayed.getField("configs");
                String api = "com.seibel.distanthorizons.api.";
                Class<?> worldProxy = Class.forName(api + "interfaces.world.IDhApiWorldProxy");
                Class<?> levelWrapper = Class.forName(api + "interfaces.world.IDhApiLevelWrapper");
                Class<?> registerType = Class.forName(api + "interfaces.render.IDhApiCustomRenderRegister");
                Class<?> factoryType = Class.forName(api + "interfaces.render.IDhApiCustomRenderObjectFactory");
                Class<?> group = Class.forName(api + "interfaces.render.IDhApiRenderableBoxGroup");
                Class<?> vector = Class.forName(api + "objects.math.DhApiVec3d");
                Class<?> boxType = Class.forName(api + "objects.render.DhApiRenderableBox");
                Class<?> material = Class.forName(api + "enums.rendering.EDhApiBlockMaterial");
                Class<?> config = Class.forName(api + "interfaces.config.IDhApiConfig");
                Class<?> graphicsType = Class.forName(api + "interfaces.config.client.IDhApiGraphicsConfig");
                Class<?> genericType = Class.forName(api + "interfaces.config.client.IDhApiGenericRenderingConfig");
                Class<?> configValue = Class.forName(api + "interfaces.config.IDhApiConfigValue");
                worldLoaded = worldProxy.getMethod("worldLoaded");
                level = worldProxy.getMethod("getSinglePlayerLevel");
                renderRegister = levelWrapper.getMethod("getRenderRegister");
                create = factoryType.getMethod("createRelativePositionedGroup", String.class, vector, List.class);
                add = registerType.getMethod("add", group);
                remove = registerType.getMethod("remove", long.class);
                getId = group.getMethod("getId");
                setActive = group.getMethod("setActive", boolean.class);
                setOrigin = group.getMethod("setOriginBlockPos", vector);
                setSky = group.getMethod("setSkyLight", int.class);
                setBlock = group.getMethod("setBlockLight", int.class);
                setPre = group.getMethod("setPreRenderFunc", Consumer.class);
                graphics = config.getMethod("graphics");
                generic = graphicsType.getMethod("genericRendering");
                enabled = graphicsType.getMethod("renderingEnabled");
                genericEnabled = genericType.getMethod("renderingEnabled");
                value = configValue.getMethod("getValue");
                vec = vector.getConstructor(double.class, double.class, double.class);
                box = boxType.getConstructor(vector, vector, Color.class, material);
                stone = material.getField("STONE").get(null);
                illuminated = material.getField("ILLUMINATED").get(null);
                ok = true;
            }
            catch (ClassNotFoundException absent)
            {
                ok = false;
            }
            catch (ReflectiveOperationException | RuntimeException | LinkageError failure)
            {
                ok = false;
                ProjectSeele.LOGGER.warn("Tokyo-3 far towers R66: Distant Horizons' generic rendering API not usable, the flat shells stand in", failure);
            }
            return ok;
        }

        /** DH draws at all, and draws generic objects. */
        static boolean rendering() throws ReflectiveOperationException
        {
            Object all = configs.get(null);
            if (all == null) return false;
            Object graphic = graphics.invoke(all);
            return Boolean.TRUE.equals(value.invoke(enabled.invoke(graphic)))
                    && Boolean.TRUE.equals(value.invoke(genericEnabled.invoke(generic.invoke(graphic))));
        }

        /** The register of the level DH draws now, or null while DH has none. */
        static Object register() throws ReflectiveOperationException
        {
            Object proxy = world.get(null);
            if (proxy == null || factory.get(null) == null || !Boolean.TRUE.equals(worldLoaded.invoke(proxy))) return null;
            try
            {
                Object wrapper = level.invoke(proxy);
                return wrapper == null ? null : renderRegister.invoke(wrapper);
            }
            catch (java.lang.reflect.InvocationTargetException notYet)
            {
                // No level yet, or the level has no DH level behind it yet: ask again next tick.
                if (notYet.getCause() instanceof IllegalStateException || notYet.getCause() instanceof NullPointerException) return null;
                throw notYet;
            }
        }

        static Object box(double[] b, Color colour, boolean lit) throws ReflectiveOperationException
        {
            return box.newInstance(vec.newInstance(b[0], b[1], b[2]), vec.newInstance(b[3], b[4], b[5]), colour, lit ? illuminated : stone);
        }

        static Object group(String id, double x, double y, double z, List<Object> boxes, int blockLight) throws ReflectiveOperationException
        {
            Object made = create.invoke(factory.get(null), id, vec.newInstance(x, y, z), boxes);
            setSky.invoke(made, 15);
            setBlock.invoke(made, blockLight);
            setActive.invoke(made, false);
            return made;
        }

        static void prepare(Object group, Consumer<Object> callback) throws ReflectiveOperationException
        {
            setPre.invoke(group, callback);
        }

        static void add(Object target, Object group) throws ReflectiveOperationException
        {
            add.invoke(target, group);
        }

        static void remove(Object target, Object group) throws ReflectiveOperationException
        {
            remove.invoke(target, (long) getId.invoke(group));
        }

        static void active(Object group, boolean on) throws ReflectiveOperationException
        {
            setActive.invoke(group, on);
        }

        static void origin(Object group, double x, double y, double z) throws ReflectiveOperationException
        {
            setOrigin.invoke(group, vec.newInstance(x, y, z));
        }
    }

    private CityShellsDhR66() {}
}
