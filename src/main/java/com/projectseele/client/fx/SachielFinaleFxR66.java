package com.projectseele.client.fx;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.projectseele.client.GeoFrontCavernSightR66;
import com.projectseele.client.RamielTerrainDepthR64;
import com.projectseele.client.render.EnergyGlowR24;
import com.projectseele.client.render.RibbonRenderer;
import com.projectseele.config.SeeleConfig;
import com.projectseele.fx.CrossExplosionFX;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

/**
 * Sachiel's self-destruction at the end of the first battle. The owner, 2026-12-04: the blast is to be a nuclear one
 * under a great cross. A cross of light 340 blocks high, its beams 40 thick, stands over the city for five seconds
 * with the sky gone dark behind it; under it a fireball that lifts off the ground into the cap of a cloud on a stem,
 * a shock front and its wall of dust over the ground. Nothing but pictures: no blocks, no damage, no light
 * updates. Original: sprites of the finale's own density texture, and beams of light whose picture is made here.
 *
 * Drawn at once after the weather through buffers of its own, with the model-view matrix reset and Distant Horizons'
 * ground lent for depth: see SachielPrologueFxR66.LATE for why (under Oculus what goes through the level's shared
 * buffers this late is drawn a frame on, under the shader pack's clouds).
 *
 * R66 (owner 2026-12-07): Ramiel's death has the same blast and cross ({@link #startRamiel}). Its core breaks in the
 * air, so the fireball hangs at the core's height (lift) and the stem climbs to it from the ground, nothing burns on
 * the ground, and the whole is drawn larger (scale). Everything below is written in the measures of Sachiel's blast:
 * a larger one is drawn through a camera brought that much nearer to the ground point and a pose that much larger,
 * which is the same picture, at its real depth. Scale 1 and lift 0 are Sachiel's.
 */
@Mod.EventBusSubscriber(modid = "projectseele", value = Dist.CLIENT)
public final class SachielFinaleFxR66
{
    /**
     * Ticks the whole thing lasts, and the cross: it starts up at RISE_AT (the first twelve ticks are white on the
     * screen, and the directed far shot begins at the fourteenth), is up RISE later, stands until HOLD, is gone by GONE.
     */
    private static final int LIFE = 400, RISE_AT = 12, RISE = 12, HOLD = 104, GONE = 156;
    private static final float CROSS_HEIGHT = CrossExplosionFX.CROSS_HEIGHT, ARM_AT = CrossExplosionFX.CROSS_ARM_AT, ARM_HALF = 104;
    private static final MultiBufferSource.BufferSource LATE = MultiBufferSource.immediate(new BufferBuilder(1 << 18));
    /** A blast running in the world. {@code heardAt}: the tick of its life its sound reaches the camera, -1 when there is none to play. */
    private static final class Blast
    {
        final Vec3 ground;
        final long started;
        final float scale, lift;
        int heardAt = -1;

        Blast(Vec3 ground, long started, float scale, float lift)
        {
            this.ground = ground;
            this.started = started;
            this.scale = scale;
            this.lift = lift;
        }

        boolean ramiel() { return this.lift > 0; }

        Vec3 core() { return this.ground.add(0, this.lift * this.scale, 0); }
    }
    /** With more than this at once the oldest goes. */
    private static final int MOST = 3;
    /** A camera this far below the ground point is under the ground: it gets no light, no flash and a muffled sound. */
    private static final double BURIED = 90;
    /** What is left of Ramiel is gone by then: the entity after 20 ticks, its distant picture when the server's next word comes. */
    private static final int BODY_TICKS = 60;
    /** How far Ramiel's blast is heard after each tick (blocks): two seconds late at the Yashima position. */
    private static final double SOUND_SPEED = 55;
    /** The finale's blast under Ramiel's own subtitle; only the client plays it, so it is in no registry. */
    private static final SoundEvent RAMIEL_SOUND = SoundEvent.createVariableRangeEvent(new ResourceLocation("projectseele", "ramiel_cross_finale"));
    private static final List<Blast> BLASTS = new ArrayList<>();
    private static ClientLevel world;
    /** The blast being drawn: where it stands, and how high over that its core broke (in Sachiel's measures). */
    private static Vec3 ground;
    private static float lift;
    /** This frame's camera and time, for {@link #clearBefore}. */
    private static Vec3 eye = Vec3.ZERO;
    private static float now;
    private static Vec3 surgeAt;
    private static float surgeK, surgeBeat;
    /** A beam's glow: the cross's pink, the gold of the core's needles; and what is laid over either for a white heart. */
    private static final float[] PINK = {1, .5F, .66F}, GOLD = {1, .55F, .2F}, HEART = {.55F, .62F, .62F};
    /** How far the game's fog is put out while this is drawn. */
    private static final float NO_FOG = 1.0e7F;
    /**
     * The normal given to what is light (fire, beams), and whether what is being drawn is: without a shader pack the
     * game's entity shaders shade by it, down to four tenths of the colour for a face turned from the game's two
     * lights, and both of those stand overhead. Facing the camera, the cross was a thin pale line without a pack
     * (ninth review capture, 2026-12-04). The world's up as the view has it; the pack's program for these layers
     * does not read it.
     */
    private static Vector3f skyward = new Vector3f(0, 1, 0);
    private static boolean glowing;

    private SachielFinaleFxR66() {}

    /** Fire: the finale's soft density sprite, added to the picture. */
    private abstract static class FireLayer extends RenderType
    {
        private static RenderType type;

        static RenderType get()
        {
            if (type == null)
            {
                var id = FinaleSmokeTextureR42.texture();
                type = create("seele_finale_fire_r66", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 8192, false, true,
                        CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                                .setTextureState(new TextureStateShard(id, true, false)).setTransparencyState(LIGHTNING_TRANSPARENCY)
                                .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                                .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
            }
            return type;
        }

        private FireLayer() { super("seele_finale_fire_unused", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, true, () -> {}, () -> {}); }
    }

    /**
     * Beams of light. How bright a beam is across its width and along its length is a picture, and every corner of
     * it has one colour: the shader pack the game is played with gives each triangle of an untextured layer the
     * colour of one corner (its vertex colour is declared flat), so the cross as quads of graded colour was stripes
     * down each beam and teeth at its ends, and the dark of the sky a mosaic of triangles (fourth and fifth review
     * capture, 2026-12-04). Through the same pass as the fire: there the pack takes the colour as it is given.
     */
    private abstract static class BeamLayer extends RenderType
    {
        private static final ResourceLocation ID = new ResourceLocation("projectseele", "dynamic/finale_beam_r66");
        static final int SIZE = 64;
        private static RenderType type;

        static RenderType get()
        {
            if (type == null)
            {
                NativeImage image = new NativeImage(SIZE, SIZE, false);
                for (int y = 0; y < SIZE; y++)
                    for (int x = 0; x < SIZE; x++)
                    {
                        // full at the beam's line, nothing at its edge; and it goes out over the last sixth of its length
                        float across = Math.abs((x + .5F) / SIZE * 2 - 1), along = (y + .5F) / SIZE;
                        double light = Math.pow(1 - smooth((across - .1F) / .9F), 1.4) * (1 - smooth((along - .84F) / .16F));
                        int v = (int) (255 * light);
                        image.setPixelRGBA(x, y, 0xFF000000 | v << 16 | v << 8 | v);
                    }
                DynamicTexture texture = new DynamicTexture(image);
                Minecraft.getInstance().getTextureManager().register(ID, texture);
                texture.setFilter(true, false);
                type = create("seele_finale_beam_r66", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1024, false, true,
                        CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                                .setTextureState(new TextureStateShard(ID, true, false)).setTransparencyState(LIGHTNING_TRANSPARENCY)
                                .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                                .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
            }
            return type;
        }

        private BeamLayer() { super("seele_finale_beam_unused", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, true, () -> {}, () -> {}); }
    }

    /** The blast starts now, on the ground under where the core was. */
    public static void start(ClientLevel level, Vec3 at)
    {
        add(level, new Blast(at, level.getGameTime(), 1, 0));
        ClientFxManager.nuclearFlash(1, 28);
    }

    /**
     * Ramiel's core broke {@code coreHeight} blocks over the ground point {@code at}. Light first; the sound when it
     * has come the distance. A player under the ground (the command room, the cavern) is not blinded by it, sees
     * nothing of it but the broadcast, and hears it far off.
     */
    public static void startRamiel(ClientLevel level, Vec3 at, float coreHeight)
    {
        float scale = CrossExplosionFX.ramielScale(coreHeight);
        Blast blast = new Blast(at, level.getGameTime(), scale, Math.max(1, coreHeight) / scale);
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = cam.distanceTo(blast.core());
        blast.heardAt = (int) Math.min(LIFE - 1, distance / SOUND_SPEED);
        add(level, blast);
        if (!buried(blast, cam)) ClientFxManager.nuclearFlash(Mth.clamp((float) (1.1 - distance / 4000), .5F, 1), 28);
    }

    private static void add(ClientLevel level, Blast blast)
    {
        if (world != level) BLASTS.clear();
        world = level;
        if (BLASTS.size() >= MOST) BLASTS.remove(0);
        BLASTS.add(blast);
    }

    /** The ground or the cavern's roof is between this camera and Ramiel's blast. */
    private static boolean buried(Blast blast, Vec3 cam)
    {
        return cam.y < blast.ground.y - BURIED || GeoFrontCavernSightR66.hides(cam.x, cam.y, cam.z, AABB.ofSize(blast.core(), 2, 2, 2));
    }

    /**
     * The game's far plane lies at four times the render distance. While Ramiel lives its distant view puts it out to
     * the Angel; with the Angel gone nothing did, and a blast 2,200 blocks off would be cut away. Far enough for the
     * dark sky behind the cross, with room for the broadcast's camera standing elsewhere than the player's.
     */
    public static Matrix4f projection(Matrix4f original)
    {
        var mc = Minecraft.getInstance();
        if (BLASTS.isEmpty() || mc.level != world) return original;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double wanted = 0;
        for (Blast blast : BLASTS)
            if (blast.ramiel()) wanted = Math.max(wanted, Math.hypot(cam.distanceTo(blast.core()) + 230 * blast.scale, 1040 * blast.scale) + 1024);
        float near = original.m32() / (original.m22() - 1), far = original.m32() / (original.m22() + 1), reach = (float) Math.min(16384, wanted);
        if (reach <= far || !Float.isFinite(near) || near <= 0) return original;
        return new Matrix4f(original).m22(-(reach + near) / (reach - near)).m32(-2 * reach * near / (reach - near));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || BLASTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level != world) { BLASTS.clear(); world = null; return; }
        BLASTS.removeIf(blast -> level.getGameTime() - blast.started > LIFE);
        for (Blast blast : BLASTS)
        {
            if (blast.heardAt < 0 || level.getGameTime() - blast.started < blast.heardAt) continue;
            blast.heardAt = -1;
            Vec3 core = blast.core();
            level.playLocalSound(core.x, core.y, core.z, RAMIEL_SOUND, SoundSource.HOSTILE,
                    buried(blast, mc.gameRenderer.getMainCamera().getPosition()) ? .6F : 6F, 1F, false);
        }
    }

    /**
     * The light breaking out of the core while the Angel holds on, before it lets itself go: called each frame of
     * the build-up with where the core is, how far the build-up has come (0 to 1) and its beat (0 to 1). It is drawn
     * in this class's late pass, as light: as flat quads in the first battle's own pass it was paper spikes under a
     * shader pack (third review capture, 2026-12-04).
     */
    public static void surge(Vec3 core, float k, float beat)
    {
        surgeAt = core;
        surgeK = Mth.clamp(k, 0, 1);
        surgeBeat = Mth.clamp(beat, 0, 1);
    }

    /**
     * How far Ramiel's fireball has closed over the body it came out of, from 0 to 1 (covered); 0 without a blast there.
     * {@code half}: from the core to the tips of the closed crystal. The fire's sprites reach a little past its radius.
     */
    public static float swallowed(Vec3 core, float half, float partialTick)
    {
        if (world == null || Minecraft.getInstance().level != world || SeeleConfig.FX_INTENSITY.get() <= 0) return 0;
        for (Blast blast : BLASTS)
        {
            float t = world.getGameTime() - blast.started + partialTick;
            if (blast.ramiel() && t >= 0 && t < BODY_TICKS && blast.core().closerThan(core, 16 + half * .5F))
                return (float) Math.min(1, fireballRadius(t) * 1.15 * blast.scale / Math.max(1, half));
        }
        return 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event)
    {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        Vec3 build = surgeAt;
        surgeAt = null;
        var mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        List<Blast> seen = new ArrayList<>();
        if (mc.level == world)
            for (Blast blast : BLASTS)
            {
                float t = world.getGameTime() - blast.started + event.getPartialTick();
                if (t >= 0 && t <= LIFE && !(blast.ramiel() && buried(blast, cam))) seen.add(blast);
            }
        if (seen.isEmpty() && build == null) return;
        float strength = Math.min(1, SeeleConfig.FX_INTENSITY.get().floatValue());
        if (strength <= 0) return;
        // The game still has the camera's turn in the model-view matrix here (its weather is drawn that way) and the
        // event's pose holds the same turn: what is drawn at once would be turned twice.
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        RenderSystem.applyModelViewMatrix();
        boolean farGround = RamielTerrainDepthR64.beginScenery(event.getProjectionMatrix());
        // Without a shader pack the game's entity shaders fade what they draw into the fog at the render distance:
        // the far shot is taken from 230 blocks and the cross stands 340 high.
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(NO_FOG);
        RenderSystem.setShaderFogEnd(NO_FOG * 2);
        try
        {
            if (build != null) surge(event, build, strength);
            for (Blast blast : seen)
            {
                ground = blast.ground;
                lift = blast.lift;
                float s = blast.scale;
                PoseStack poses = event.getPoseStack();
                poses.pushPose();
                if (s != 1) poses.scale(s, s, s);
                draw(event, mc, s == 1 ? cam : ground.add(cam.subtract(ground).scale(1 / s)),
                        world.getGameTime() - blast.started + event.getPartialTick(), strength);
                poses.popPose();
            }
        }
        finally
        {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            if (farGround) RamielTerrainDepthR64.end();
            view.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void surge(RenderLevelStageEvent event, Vec3 core, float strength)
    {
        Vec3 cam = event.getCamera().getPosition();
        Quaternionf rotation = event.getCamera().rotation();
        Vector3f right = rotation.transform(new Vector3f(1, 0, 0)), up = rotation.transform(new Vector3f(0, 1, 0));
        Matrix4f pose = event.getPoseStack().last().pose();
        float k = surgeK, beat = surgeBeat, time = (event.getRenderTick() + event.getPartialTick()) * .05F;
        eye = cam;
        now = 0;
        skyward = event.getPoseStack().last().normal().transform(new Vector3f(0, 1, 0));
        Vector3f c = rel(core, cam);
        // the core going from a dull red to white, in a glow that swells with each beat
        VertexConsumer fire = LATE.getBuffer(FireLayer.get());
        float[] col = heat(.3F + .7F * k);
        glowing = true;
        quad(fire, pose, c, right, up, (10 + 44 * k) * (.75F + .25F * beat), 0, 1, .5F + .3F * k, .22F + .4F * k, (.16F + .3F * k) * beat * strength);
        quad(fire, pose, c, right, up, (3.5F + 13 * k) * (.7F + .3F * beat), 1.1F, col[0], col[1], col[2], (.55F + .45F * k) * strength);
        glowing = false;
        LATE.endBatch(FireLayer.get());
        // needles of light out of it between the two bodies, longer and thicker as it comes
        VertexConsumer glow = LATE.getBuffer(BeamLayer.get());
        for (int i = 0; i < 13; i++)
        {
            double yaw = i * 2.39996 + time * .5, lift = -.35 + 1.3 * hash(i, 91);
            Vector3f dir = new Vector3f((float) (Math.cos(yaw) * Math.cos(lift)), (float) Math.sin(lift), (float) (Math.sin(yaw) * Math.cos(lift)));
            float flick = .45F + .55F * Math.abs(Mth.sin(time * (5 + 1.3F * i) + i * 1.7F));
            float reach = (4 + 40 * k) * flick * (.5F + .5F * (float) hash(i, 92)) * (.7F + .3F * beat), width = (.3F + 1.3F * k) * (.6F + .4F * flick);
            Vector3f end = new Vector3f(dir).mul(reach).add(c);
            Vector3f wide = new Vector3f(dir).cross(new Vector3f(dir).mul(reach * .5F).add(c));
            if (wide.lengthSquared() < 1e-5F) continue;
            wide.normalize();
            light(pose, glow, c, end, wide, width * 1.6F, width * .2F, GOLD, (.35F + .65F * k) * (.5F + .5F * beat) * strength);
        }
        LATE.endBatch(BeamLayer.get());
    }

    /** {@code cam}: the camera in the blast's own measures (see the class comment). */
    private static void draw(RenderLevelStageEvent event, Minecraft mc, Vec3 cam, float t, float strength)
    {
        Quaternionf rotation = event.getCamera().rotation();
        Vector3f right = rotation.transform(new Vector3f(1, 0, 0)), up = rotation.transform(new Vector3f(0, 1, 0));
        PoseStack poses = event.getPoseStack();
        Matrix4f pose = poses.last().pose();
        float daylight = Mth.clamp(mc.level.getSkyDarken(event.getPartialTick()) * 1.1F, .35F, 1);
        eye = cam;
        now = t;
        skyward = poses.last().normal().transform(new Vector3f(0, 1, 0));

        VertexConsumer night = LATE.getBuffer(EnergyGlowR24.SMOKE);
        backdrop(night, poses, cam, event.getCamera().getLookVector(), t, strength);
        LATE.endBatch(EnergyGlowR24.SMOKE);

        VertexConsumer smoke = LATE.getBuffer(FinaleSmokeTextureR42.layer());
        body(smoke, pose, cam, right, up, t, strength);
        smoke(smoke, pose, cam, right, up, t, daylight, strength);
        LATE.endBatch(FinaleSmokeTextureR42.layer());

        VertexConsumer fire = LATE.getBuffer(FireLayer.get());
        glowing = true;
        fire(fire, pose, cam, right, up, t, strength);
        glowing = false;
        LATE.endBatch(FireLayer.get());

        VertexConsumer beams = LATE.getBuffer(BeamLayer.get());
        cross(beams, poses, cam, event.getCamera().getLookVector(), right, up, t, strength);
        LATE.endBatch(BeamLayer.get());

        VertexConsumer glow = LATE.getBuffer(EnergyGlowR24.CROSS);
        rings(glow, poses, cam, t, strength);
        LATE.endBatch(EnergyGlowR24.CROSS);

        if (t > 1 && t < 46)
        {
            VertexConsumer shell = LATE.getBuffer(EnergyGlowR24.SMOKE);
            shell(shell, poses, cam, ground.add(0, Math.max(16, lift), 0), (t - 1) * 11, (1 - (t - 1) / 45) * .5F * strength);
            LATE.endBatch(EnergyGlowR24.SMOKE);
        }
    }

    // ------------------------------------------------------------------ the cross

    private static float easeOut(float x) { x = 1 - Mth.clamp(x, 0, 1); return 1 - x * x * x; }

    /**
     * The sky goes dark behind the cross while it stands, as a picture's exposure falls under a light this strong:
     * light added to a noon sky is a pale smear, and the cross and the fire are only bright against a dark one.
     * A disc behind the cross, square to the camera, darkest at its middle; what stands before it stays lit.
     */
    private static void backdrop(VertexConsumer out, PoseStack poses, Vec3 cam, Vector3f look, float t, float strength)
    {
        float in = Mth.clamp((t - 6) / 10F, 0, 1), left = t <= HOLD ? 1 : Mth.clamp(1 - (t - HOLD) / (GONE + 30F - HOLD), 0, 1);
        float dark = .66F * in * in * left * strength;
        if (dark <= .004F) return;
        // Behind where the cross is looked at from here: its middle from afar, lower from nearer. Unit-01 gets up
        // in the beam itself and the pilot's eye, back in the plug after five seconds, is in it: for a camera there
        // nothing is behind the cross, and it is whatever sky that camera looks at that is dark (with the disc behind
        // the cross's middle it was the sky straight overhead, and the pilot's sky as bright as on any day; sixth
        // review capture, 2026-12-04).
        double flat = Math.sqrt((cam.x - ground.x) * (cam.x - ground.x) + (cam.z - ground.z) * (cam.z - ground.z));
        double aim = Math.max(Mth.clamp(flat * .6, 8, CROSS_HEIGHT * .56), cam.y - ground.y + flat * .36);
        Vec3 away = ground.add(0, aim, 0).subtract(cam);
        double far = away.length();
        if (far < 1) return;
        away = new Vec3(look.x(), look.y(), look.z()).lerp(away.scale(1 / far), smooth((float) ((flat - 30) / 70))).normalize();
        Vec3 c = cam.add(away.scale(far + 230)), side = away.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 upward = side.cross(away).normalize();
        poses.pushPose();
        poses.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
        Matrix4f pose = poses.last().pose();
        // Whole to a quarter of the way out, none at the rim, in 150 rings each of one strength: this layer has no
        // picture, and the shader pack gives each of its triangles the strength of one corner (see BeamLayer). As 26
        // rings graded from edge to edge the sky was a mosaic of triangles; a ring here is under a hundredth of the
        // whole darker than the next.
        int rings = 150, spokes = 32;
        float reach = 1040, whole = .25F;
        float[][] dir = new float[spokes + 1][];
        for (int i = 0; i <= spokes; i++)
        {
            double cos = Math.cos(Mth.TWO_PI * i / spokes), sin = Math.sin(Mth.TWO_PI * i / spokes);
            dir[i] = new float[] {(float) (side.x * cos + upward.x * sin), (float) (side.y * cos + upward.y * sin), (float) (side.z * cos + upward.z * sin)};
        }
        for (int ring = 0; ring <= rings; ring++)
        {
            float r0 = ring == 0 ? 0 : reach * (whole + (1 - whole) * (ring - 1) / rings), r1 = reach * (whole + (1 - whole) * ring / rings);
            float a = ring == 0 ? dark : dark * (1 - smooth((ring - .5F) / rings));
            if (a <= .002F) continue;
            for (int i = 0; i < spokes; i++)
            {
                float[] d0 = dir[i], d1 = dir[i + 1];
                out.vertex(pose, d0[0] * r0, d0[1] * r0, d0[2] * r0).color(.02F, .015F, .04F, a).endVertex();
                out.vertex(pose, d0[0] * r1, d0[1] * r1, d0[2] * r1).color(.02F, .015F, .04F, a).endVertex();
                out.vertex(pose, d1[0] * r1, d1[1] * r1, d1[2] * r1).color(.02F, .015F, .04F, a).endVertex();
                out.vertex(pose, d1[0] * r0, d1[1] * r0, d1[2] * r0).color(.02F, .015F, .04F, a).endVertex();
            }
        }
        poses.popPose();
    }

    private static void cross(VertexConsumer out, PoseStack poses, Vec3 cam, Vector3f look, Vector3f right, Vector3f up, float t, float strength)
    {
        if (t < RISE_AT || t > GONE) return;
        float rise = easeOut((t - RISE_AT) / RISE), arms = easeOut((t - RISE_AT - 4) / RISE);
        float fade = t <= HOLD ? 1 : Mth.clamp(1 - (t - HOLD) / (float) (GONE - HOLD), 0, 1);
        // it burns unevenly while it stands, and thins to a line as it goes
        float flicker = 1 + .05F * Mth.sin(t * .9F) + .03F * Mth.sin(t * 2.3F + 1);
        float height = CROSS_HEIGHT * rise, armY = CROSS_HEIGHT * ARM_AT, half = ARM_HALF * arms;
        // the arms stand across the line of sight: from wherever it is seen, it is a cross
        double dx = cam.x - ground.x, dz = cam.z - ground.z, flat = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        // from inside the beam it would be the whole picture: it is thin to who stands in it, a curtain of light
        float near = Mth.clamp((float) ((flat - 24) / 110), .22F, 1);
        float alpha = fade * flicker * strength * near;
        float wide = (.25F + .75F * fade) * flicker * (1 + .4F * Math.max(0, 1 - (t - RISE_AT) / 8));
        // In the beam there is no sheet to see (the pilot's eye, back in the plug, is five blocks past its line, the
        // sheet behind it): the light is all about the camera, over the whole picture, and goes as the cross goes.
        float within = (float) Math.pow(1 - smooth((float) (flat / (40 * wide))), 1.4) * Mth.clamp((float) ((height - (cam.y - ground.y)) / 40), 0, 1);
        if (within > .01F)
        {
            Matrix4f here = poses.last().pose();
            Vector3f mid = new Vector3f(look).mul(3);
            float edge = .5F / BeamLayer.SIZE, glare = fade * flicker * strength * within;
            for (float[] light : new float[][] {{PINK[0], PINK[1], PINK[2], .2F * glare}, {HEART[0], HEART[1], HEART[2], .06F * glare}})
            {
                float a = Mth.clamp(light[3], .11F, 1), dim = Math.min(1, light[3] / a);
                for (int[] k : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}})
                    lit(here, out, new Vector3f(mid).add(new Vector3f(right).mul(12 * k[0])).add(new Vector3f(up).mul(12 * k[1])), .5F, edge,
                            light[0] * dim, light[1] * dim, light[2] * dim, a);
            }
        }
        poses.pushPose();
        poses.translate(ground.x - cam.x, ground.y - cam.y, ground.z - cam.z);
        Matrix4f pose = poses.last().pose();
        Vector3f base = new Vector3f(0, -8, 0), top = new Vector3f(0, height, 0);
        Vector3f across = new Vector3f((float) (-dz / flat), 0, (float) (dx / flat));
        // The arms' beams lie flat to the camera too, about their own line.
        Vector3f seen = new Vector3f((float) dx, (float) (cam.y - ground.y - armY), (float) dz);
        Vector3f tall = new Vector3f(across).cross(seen);
        if (tall.lengthSquared() < 1e-4F) tall.set(0, 1, 0);
        tall.normalize();
        // A slender cross: the beam's light reaches 44 blocks from its line at the foot and 30 at the top, its
        // white heart a third of that.
        float w = 44 * wide;
        light(pose, out, base, top, across, w, w * .68F, PINK, alpha);
        if (half > 1 && height > armY)
        {
            Vector3f l = new Vector3f(across).mul(-half).add(0, armY, 0), r = new Vector3f(across).mul(half).add(0, armY, 0);
            Vector3f mid = new Vector3f(0, armY, 0);
            light(pose, out, mid, l, tall, w * .74F, w * .5F, PINK, alpha);
            light(pose, out, mid, r, tall, w * .74F, w * .5F, PINK, alpha);
        }
        poses.popPose();
    }

    /**
     * A beam of light from {@code start} to {@code end}: its glow in {@code colour} and over it, a third as wide,
     * what makes its heart white. Two lights added, not one white one: the shader pack dims what is given to it
     * nearly white (its guard against over-bright eyes), and a white heart came out duller than the glow about it.
     */
    private static void light(Matrix4f pose, VertexConsumer out, Vector3f start, Vector3f end, Vector3f wide, float startWidth, float endWidth,
                              float[] colour, float alpha)
    {
        beam(pose, out, start, end, wide, startWidth, endWidth, colour, alpha);
        beam(pose, out, start, end, wide, startWidth * .36F, endWidth * .36F, HEART, alpha);
    }

    /**
     * One sheet of light from {@code start} to {@code end}, flat to the camera, {@code wide} being the direction of
     * its width; {@link BeamLayer}'s picture across it. R29's cross was ribbons of four sheets crossed about the
     * beam's line: two of them stood 55 blocks out toward the camera and whited out Unit-01 in front of the cross
     * (second review capture, 2026-12-04).
     */
    private static void beam(Matrix4f pose, VertexConsumer out, Vector3f start, Vector3f end, Vector3f wide, float startWidth, float endWidth,
                             float[] colour, float alpha)
    {
        Vector3f axis = new Vector3f(end).sub(start);
        if (axis.lengthSquared() < 1e-4F || alpha <= .003F) return;
        // The game's own entity shaders leave out what is under a tenth opaque: below that it is the colour that dims.
        float a = Mth.clamp(alpha, .11F, 1), dim = Math.min(1, alpha / a);
        float r = colour[0] * dim, g = colour[1] * dim, b = colour[2] * dim;
        // in pieces along its length: a sheet that narrows, drawn as one quad, would have its picture bent at the diagonal
        int pieces = 10;
        float edge = .5F / BeamLayer.SIZE;
        for (int i = 0; i < pieces; i++)
        {
            float k0 = i / (float) pieces, k1 = (i + 1F) / pieces;
            float w0 = Mth.lerp(k0, startWidth, endWidth), w1 = Mth.lerp(k1, startWidth, endWidth);
            float v0 = Mth.lerp(k0, edge, 1 - edge), v1 = Mth.lerp(k1, edge, 1 - edge);
            Vector3f c0 = new Vector3f(axis).mul(k0).add(start), c1 = new Vector3f(axis).mul(k1).add(start);
            lit(pose, out, new Vector3f(wide).mul(-w0).add(c0), edge, v0, r, g, b, a);
            lit(pose, out, new Vector3f(wide).mul(w0).add(c0), 1 - edge, v0, r, g, b, a);
            lit(pose, out, new Vector3f(wide).mul(w1).add(c1), 1 - edge, v1, r, g, b, a);
            lit(pose, out, new Vector3f(wide).mul(-w1).add(c1), edge, v1, r, g, b, a);
        }
    }

    private static void lit(Matrix4f pose, VertexConsumer out, Vector3f p, float u, float v, float r, float g, float b, float a)
    {
        out.vertex(pose, p.x, p.y, p.z).color(r, g, b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(skyward.x, skyward.y, skyward.z).endVertex();
    }

    private static float smooth(float k)
    {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** A quad seen from both sides, each corner with its own colour and strength. */
    private static void sheet(Matrix4f pose, VertexConsumer out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float[] ca, float[] cb, float[] cc, float[] cd,
                              float aa, float ab, float ac, float ad)
    {
        RibbonRenderer.putColorVertex(pose, out, a, ca[0], ca[1], ca[2], aa);
        RibbonRenderer.putColorVertex(pose, out, b, cb[0], cb[1], cb[2], ab);
        RibbonRenderer.putColorVertex(pose, out, c, cc[0], cc[1], cc[2], ac);
        RibbonRenderer.putColorVertex(pose, out, d, cd[0], cd[1], cd[2], ad);
        RibbonRenderer.putColorVertex(pose, out, d, cd[0], cd[1], cd[2], ad);
        RibbonRenderer.putColorVertex(pose, out, c, cc[0], cc[1], cc[2], ac);
        RibbonRenderer.putColorVertex(pose, out, b, cb[0], cb[1], cb[2], ab);
        RibbonRenderer.putColorVertex(pose, out, a, ca[0], ca[1], ca[2], aa);
    }

    private static void rings(VertexConsumer out, PoseStack poses, Vec3 cam, float t, float strength)
    {
        t = grounded(t);
        poses.pushPose();
        poses.translate(ground.x - cam.x, ground.y - cam.y + .4, ground.z - cam.z);
        for (int i = 0; i < 3; i++)
        {
            float u = (t - 1 - i * 7) / (58F + i * 16);
            if (u <= 0 || u >= 1) continue;
            float radius = (300 - i * 50) * easeOut(u);
            RibbonRenderer.drawGroundRing(poses.last().pose(), out, radius, 5 + 9 * u, 1, .66F - .1F * i, .36F - .08F * i, (1 - u) * (.6F - .12F * i) * strength);
        }
        poses.popPose();
    }

    // ------------------------------------------------------------------ fire and smoke

    private static double hash(int i, int salt)
    {
        int n = i * 374761393 + salt * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0x7fffffff) / (double) 0x7fffffff;
    }

    private static double fireballRadius(double t) { return 78 * (1 - Math.exp(-t / 7)); }

    /** How far the cloud has climbed: the fireball lifts off the ground with it and is the fire inside its cap. */
    private static double climb(double t) { return 150 * (1 - Math.exp(-Math.max(0, t - 12) / 95)); }

    private static Vec3 fireballCentre(double t) { return ground.add(0, Math.max(fireballRadius(t) * .5, lift) + Math.min(t, 26) * .32 + climb(t) * .9, 0); }

    /** The cap's height: the fireball is the fire inside it. */
    private static double capHeight(double t) { return t < 12 ? 0 : Math.max(36, lift) + climb(t); }

    /** The stem's top: the cap; under a burst high in the air the stem takes four seconds to climb to it. */
    private static double stemHeight(double t) { return capHeight(t) * (lift <= 36 ? 1 : smooth((float) ((t - 12) / 80))); }

    /** The blast's time on the ground: the shock front comes down to it from the core, 11 a tick as the shell grows. */
    private static float grounded(float t) { return t - lift / 11; }

    private static double capRadius(double t) { return t < 24 ? 0 : 26 + 62 * (1 - Math.exp(-(t - 24) / 100)); }

    /** What is left of the smoke: all of it until tick 270, gone at LIFE. */
    private static float lasting(double t) { return (float) Mth.clamp((LIFE - t) / 130, 0, 1); }

    /** Fire cools from white through yellow and orange to a dull red as {@code heat} falls from 1 to 0. */
    private static float[] heat(float heat)
    {
        heat = Mth.clamp(heat, 0, 1);
        if (heat > .75F) { float k = (heat - .75F) / .25F; return new float[] {1, .82F + .16F * k, .45F + .45F * k}; }
        if (heat > .4F) { float k = (heat - .4F) / .35F; return new float[] {1, .5F + .32F * k, .14F + .31F * k}; }
        float k = heat / .4F;
        return new float[] {.45F + .55F * k, .12F + .38F * k, .04F + .1F * k};
    }

    private static void fire(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float t, float strength)
    {
        if (t > 330) return;
        double r = fireballRadius(t);
        Vec3 c = fireballCentre(t);
        // the glare: a sun on the ground for the first seconds, and where the cross's beams meet while it stands
        if (t < 56)
        {
            float g = (float) Math.pow(1 - t / 56, 2) * strength;
            quad(out, pose, rel(c, cam), right, up, (float) (r * 2.6 + 70), 0, 1, .95F, .84F, .8F * g);
            quad(out, pose, rel(c, cam), right, up, (float) (r * 1.3 + 30), 1.3F, 1, 1, .96F, g);
        }
        if (t < GONE)
        {
            float g = (t <= HOLD ? 1 : 1 - (t - HOLD) / (float) (GONE - HOLD)) * easeOut((t - RISE_AT - 4) / RISE) * strength;
            quad(out, pose, rel(ground.add(0, CROSS_HEIGHT * ARM_AT, 0), cam), right, up, 60, t * .02F, 1, .88F, .9F, .5F * g);
        }
        int n = 84;
        for (int i = 0; i < n; i++)
        {
            double y = 1 - 2 * (i + .5) / n, rr = Math.sqrt(1 - y * y), phi = i * 2.39996 + t * .012 * (hash(i, 1) - .5);
            double depth = .3 + .7 * hash(i, 2);
            Vec3 d = new Vec3(Math.cos(phi) * rr, y * (y < 0 ? .55 : 1), Math.sin(phi) * rr);
            Vec3 at = c.add(d.scale(r * depth));
            // white at the heart, orange and red toward the skin
            float h = (float) (Math.exp(-t / (54 + 40 * (1 - depth))) * (1.25 - .7 * depth));
            float[] col = heat(h);
            float a = (float) (Mth.clamp(1 - (t - 50 - 95 * (1 - depth)) / 180, 0, 1) * (.34 + .56 * (1 - depth))) * strength;
            quad(out, pose, rel(at, cam), right, up, (float) (r * (.34 + .24 * hash(i, 3))), (float) (hash(i, 4) * 6.28 + t * .012), col[0], col[1], col[2], a);
        }
        // fire inside the rising stem and under the cap
        double hs = stemHeight(t), top = capHeight(t), rc = capRadius(t);
        for (int i = 0; i < 22 && t > 14; i++)
        {
            double k = hash(i, 9), ang = i * 2.39996 + t * .02;
            Vec3 at = ground.add(Math.cos(ang) * (8 + 11 * k), k * hs * .85, Math.sin(ang) * (8 + 11 * k));
            float[] col = heat((float) (.62 * Math.exp(-t / 150)));
            quad(out, pose, rel(at, cam), right, up, (float) (17 + 11 * k), (float) (k * 6.28), col[0], col[1], col[2], (float) (.75 * Math.exp(-t / 170)) * strength);
        }
        for (int i = 0; i < 22 && t > 26; i++)
        {
            double ang = i * Mth.TWO_PI / 22 + t * .006;
            Vec3 at = ground.add(Math.cos(ang) * rc * .8, top - rc * .25, Math.sin(ang) * rc * .8);
            float[] col = heat((float) (.56 * Math.exp(-(t - 26) / 120)));
            quad(out, pose, rel(at, cam), right, up, (float) (rc * .46), (float) (hash(i, 5) * 6.28), col[0], col[1], col[2], (float) (.65 * Math.exp(-(t - 26) / 150)) * strength);
        }
        // The ground burning where the dust wall has passed: thirty fires of four tongues each over a bed of embers,
        // to a Unit's knee, going out one by one. As round sprites they were orange balls lying on the ground, and
        // as low wide ones alone orange stains on it (second and fifth review capture, 2026-12-04).
        // Not under Ramiel: it breaks in the air over a city that is left standing.
        for (int i = 0; i < 30 && lift <= 0 && t > 4 && t < 320; i++)
        {
            double ang = i * 2.39996, reach = (18 + 120 * hash(i, 11)) * Math.min(1, t / 40);
            float left = (float) Mth.clamp((320 - t - 110 * hash(i, 16)) / 50, 0, 1) * Mth.clamp((t - 4) / 8, 0, 1) * strength;
            if (left <= 0) continue;
            // its bed of embers, a glow lying on the ground
            Vec3 bed = ground.add(Math.cos(ang) * reach, 1.6, Math.sin(ang) * reach);
            quad(out, pose, rel(bed, cam), right, new Vector3f(up).mul(.3F), (float) (9 + 5 * hash(i, 13)), 0, 1, .42F, .1F, .3F * left);
            for (int j = 0; j < 4; j++)
            {
                int tongue = i * 4 + j;
                float lick = .7F + .3F * Mth.sin(t * (.55F + .35F * (float) hash(tongue, 15)) + tongue);
                float wide = (float) (2.2 + 1.8 * hash(tongue, 13)), tall = (float) (5 + 5.5 * hash(tongue, 12)) * lick;
                Vec3 at = ground.add(Math.cos(ang) * reach + (hash(tongue, 17) - .5) * 11, tall * .82, Math.sin(ang) * reach + (hash(tongue, 18) - .5) * 11);
                float[] col = heat((float) (.4 + .22 * hash(tongue, 14)));
                quad(out, pose, rel(at, cam), new Vector3f(right).mul(wide / tall), up, tall, (float) (hash(tongue, 19) - .5) * .3F, col[0], col[1], col[2], .7F * left);
            }
        }
    }

    /**
     * The fireball's own body, laid over the picture before its light is added: against a noon sky the added light
     * alone is a pale haze with no edge.
     */
    private static void body(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float t, float strength)
    {
        if (t > 230) return;
        double r = fireballRadius(t);
        Vec3 c = fireballCentre(t);
        int n = 46;
        for (int i = 0; i < n; i++)
        {
            double y = 1 - 2 * (i + .5) / n, rr = Math.sqrt(1 - y * y), phi = i * 2.39996 + 1.3 + t * .006;
            double depth = .55 + .45 * hash(i, 81);
            Vec3 at = c.add(Math.cos(phi) * rr * r * depth, y * r * depth * (y < 0 ? .55 : 1), Math.sin(phi) * rr * r * depth);
            float[] col = heat((float) (Math.exp(-t / 70) * (1.1 - .5 * depth)));
            float a = (float) Mth.clamp(1 - (t - 60 - 60 * (1 - depth)) / 150, 0, 1) * .8F * strength;
            quad(out, pose, rel(at, cam), right, up, (float) (r * (.36 + .2 * hash(i, 82))), (float) (hash(i, 83) * 6.28 + t * .008), col[0], col[1], col[2], a);
        }
    }

    /**
     * Fire and smoke between the camera and where the blast was are left out once the first burst is over. The
     * directed shot of Unit-01 getting up in it is taken from 84 blocks: with all of it drawn that shot was a flat
     * yellow wash (first review capture, 2026-12-04). And Unit-01 kneels 11 blocks before the blast: under the fire
     * of the ground and the stem drawn over it, it was a pale yellow figure in the far shot, not Unit-01 (second
     * capture). So what is low over the ground is left out before the blast from any distance; what is high, the
     * fireball and the cap, only for a camera under it, up to 150 blocks. Nothing is left out for who stands in it.
     */
    private static float clearBefore(Vector3f centre)
    {
        if (now < 10) return 1;
        double dx = ground.x - eye.x, dz = ground.z - eye.z, flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < 26) return 1;
        double along = (centre.x * dx + centre.z * dz) / flat;
        float behind = Mth.clamp((float) ((along - (flat - 6)) / 12), 0, 1);
        float high = Mth.clamp((float) ((centre.y + eye.y - ground.y - 64) / 30), 0, 1);
        // what is low goes as the flash clears (the far shot of the cross begins at 14); what is high, later
        float low = Mth.clamp((now - 10) / 10F, 0, 1), over = Mth.clamp((now - 44) / 16F, 0, 1) * Mth.clamp((float) ((150 - flat) / 30), 0, 1);
        return 1 - Mth.lerp(high, low, over) * (1 - behind);
    }

    private static void smoke(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float t, float daylight, float strength)
    {
        float left = lasting(t) * strength;
        if (left <= 0) return;
        double r = fireballRadius(t), hs = stemHeight(t), top = capHeight(t), rc = capRadius(t);
        float g = grounded(t);
        Vec3 c = fireballCentre(t);
        // the fireball going dark from the outside in
        for (int i = 0; i < 40 && t > 36; i++)
        {
            double y = 1 - 2 * (i + .5) / 40, rr = Math.sqrt(1 - y * y), phi = i * 2.39996 + t * .004;
            Vec3 at = c.add(Math.cos(phi) * rr * r * 1.02, y * r * (y < 0 ? .5 : 1.02), Math.sin(phi) * rr * r * 1.02);
            float tone = (float) (.16 + .16 * hash(i, 21)) * daylight;
            dark(out, pose, rel(at, cam), right, up, (float) (r * (.42 + .2 * hash(i, 22))), (float) (hash(i, 23) * 6.28 + t * .003), tone,
                    (float) Mth.clamp((t - 36) / 70, 0, 1) * .8F * left);
        }
        // the wall of dust behind the shock front, and the surge that follows it over the ground
        double front = 30 + 235 * (1 - Math.exp(-g / 40));
        for (int i = 0; i < 44 && g > 2; i++)
        {
            double ang = i * Mth.TWO_PI / 44 + hash(i, 31) * .1, at0 = front * (.86 + .14 * hash(i, 32));
            Vec3 at = ground.add(Math.cos(ang) * at0, 6 + 7 * hash(i, 33), Math.sin(ang) * at0);
            low(out, pose, rel(at, cam), right, up, (float) (17 + 12 * hash(i, 34) + g * .05), (float) (hash(i, 35) - .5), (.62F + .1F * (float) hash(i, 36)) * daylight,
                    (float) Mth.clamp(1.1 - g / 210, 0, 1) * .62F * left);
        }
        for (int i = 0; i < 34 && g > 8; i++)
        {
            double ang = i * 2.39996, reach = (12 + 150 * hash(i, 41)) * Math.min(1, (g - 8) / 70);
            Vec3 at = ground.add(Math.cos(ang) * reach, 4 + 9 * hash(i, 42), Math.sin(ang) * reach);
            low(out, pose, rel(at, cam), right, up, (float) (16 + 14 * hash(i, 43)), (float) (hash(i, 44) - .5), (.52F + .12F * (float) hash(i, 45)) * daylight, .55F * left);
        }
        // the stem and the cap rolling over on itself
        for (int i = 0; i < 18 && t > 12; i++)
        {
            double k = (i + .5) / 18, ang = i * 2.39996 + t * .01;
            Vec3 at = ground.add(Math.cos(ang) * (7 + 6 * hash(i, 51)), k * hs, Math.sin(ang) * (7 + 6 * hash(i, 51)));
            dark(out, pose, rel(at, cam), right, up, (float) (15 + 9 * hash(i, 52) + 6 * (1 - k)), (float) (hash(i, 53) * 6.28 + t * .004), (.26F + .14F * (float) hash(i, 54)) * daylight, .8F * left);
        }
        for (int i = 0; i < 26 && t > 24; i++)
        {
            double ang = i * Mth.TWO_PI / 26 + t * .003, roll = t * .02 + i;
            Vec3 at = ground.add(Math.cos(ang) * rc * (.9 + .12 * Math.cos(roll)), top + rc * .16 * Math.sin(roll), Math.sin(ang) * rc * (.9 + .12 * Math.cos(roll)));
            dark(out, pose, rel(at, cam), right, up, (float) (rc * (.5 + .14 * hash(i, 61))), (float) (hash(i, 62) * 6.28 + t * .005), (.24F + .16F * (float) hash(i, 63)) * daylight, .85F * left);
        }
        for (int i = 0; i < 10 && t > 24; i++)
        {
            double ang = i * 2.39996, k = hash(i, 71);
            Vec3 at = ground.add(Math.cos(ang) * rc * .45 * k, top + rc * (.28 + .2 * k), Math.sin(ang) * rc * .45 * k);
            dark(out, pose, rel(at, cam), right, up, (float) (rc * .55), (float) (hash(i, 72) * 6.28), (.3F + .12F * (float) k) * daylight, .8F * left);
        }
    }

    private static void dark(VertexConsumer out, Matrix4f pose, Vector3f centre, Vector3f right, Vector3f up, float size, float angle, float tone, float alpha)
    {
        quad(out, pose, centre, right, up, size, angle, tone, tone * .96F, tone * .9F, alpha);
    }

    /**
     * Dust over the ground: wide, low, pale and thin, one bank running into the next. As round puffs it was a row of
     * grey balls on the ground for who sat in the plug after the blast, and darker and flatter than this, stains on
     * it (second and fifth review capture, 2026-12-04).
     */
    private static void low(VertexConsumer out, Matrix4f pose, Vector3f centre, Vector3f right, Vector3f up, float size, float tilt, float tone, float alpha)
    {
        Vector3f level = new Vector3f(up).mul(.62F);
        quad(out, pose, centre, right, level, size * 1.7F, tilt * .5F, tone, tone * .97F, tone * .93F, alpha * .6F);
    }

    private static Vector3f rel(Vec3 p, Vec3 cam)
    {
        return new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Vector3f centre, Vector3f right, Vector3f up, float size, float angle,
                             float r, float g, float b, float a)
    {
        // A sprite on top of the camera would blank the whole picture: it fades out as the camera comes into it.
        a *= Mth.clamp((centre.length() - size * .6F) / (size * .8F), 0, 1) * clearBefore(centre);
        if (a <= .004F || size <= .01F) return;
        float c = Mth.cos(angle) * size, s = Mth.sin(angle) * size;
        Vector3f ax = new Vector3f(right).mul(c).add(new Vector3f(up).mul(s));
        Vector3f ay = new Vector3f(up).mul(c).sub(new Vector3f(right).mul(s));
        Vector3f normal = glowing ? skyward : new Vector3f(right).cross(up).normalize();
        float[][] corners = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
        for (float[] k : corners)
        {
            Vector3f p = new Vector3f(centre).add(new Vector3f(ax).mul(k[0])).add(new Vector3f(ay).mul(k[1]));
            out.vertex(pose, p.x, p.y, p.z).color(Mth.clamp(r, 0, 1), Mth.clamp(g, 0, 1), Mth.clamp(b, 0, 1), Mth.clamp(a, 0, 1))
                    .uv(k[2], k[3]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(normal.x, normal.y, normal.z).endVertex();
        }
    }

    /** The condensation shell of the shock front: a dome seen only at its rim. */
    private static void shell(VertexConsumer out, PoseStack poses, Vec3 cam, Vec3 c, float radius, float base)
    {
        poses.pushPose();
        poses.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
        Matrix4f pose = poses.last().pose();
        Vector3f eye = new Vector3f((float) (cam.x - c.x), (float) (cam.y - c.y), (float) (cam.z - c.z));
        // The front is a shell seen from outside, bright at its rim. From inside there is no rim: every piece of it
        // was a facet of its own across the whole sky (fourth review capture, 2026-12-04). It goes as it reaches the
        // camera, and each corner takes its own strength.
        base *= Mth.clamp((eye.length() / Math.max(1, radius) - 1.05F) / .25F, 0, 1);
        if (base <= .004F) { poses.popPose(); return; }
        eye.normalize();
        int lat = 14, lon = 36;
        float[] tone = {.92F, .93F, .95F};
        for (int i = 0; i < lat; i++)
            for (int j = 0; j < lon; j++)
            {
                Vector3f[] p = new Vector3f[4];
                float[] a = new float[4];
                int[][] k = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int q = 0; q < 4; q++)
                {
                    double th = Math.PI * (k[q][0] / (double) lat) * .62, ph = Mth.TWO_PI * k[q][1] / lon;
                    p[q] = new Vector3f((float) (Math.sin(th) * Math.cos(ph)), (float) Math.cos(th), (float) (Math.sin(th) * Math.sin(ph)));
                    float rim = 1 - Math.abs(p[q].dot(eye));
                    a[q] = base * rim * rim;
                    p[q].mul(radius);
                }
                sheet(pose, out, p[0], p[1], p[2], p[3], tone, tone, tone, tone, a[0], a[1], a[2], a[3]);
            }
        poses.popPose();
    }
}
