package com.projectseele.client.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.client.RamielTerrainDepthR64;
import com.projectseele.client.SachielPrologueClientR66;
import com.projectseele.client.render.EnergyGlowR24;
import com.projectseele.client.render.PrologueMeshesR66;
import com.projectseele.client.render.RibbonRenderer;
import com.projectseele.world.SachielPrologueTimelineR66;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * R66 Sachiel UN prologue, everything the client draws besides the Angel: the gunships, fighters, batteries and guns
 * (PrologueMeshesR66), missiles with their smoke, tracers, the Angel's light lance, fire and smoke from every hit,
 * explosion and crash, burning wrecks, and the N² mine's blast: the flash and its glare, an expanding fireball, two
 * condensation shells, the shock front and its dust wall racing over the ground, the stem and rolling cap of the mushroom
 * cloud, the base surge, the smoke that swallows the Angel and thins to show it regenerating against its own fire, and
 * smoke that lasts to the end. Fire is additive soft sprites, smoke translucent ones (the finale's original density
 * sprite), glows the energy ribbons; all drawn after the weather (see LATE), sized in blocks so they read from far away.
 *
 * Owner 2026-12-02 (playing c849b834): the blast was not big or lasting enough; the fireball, the cloud and the dust
 * now stay about twice as long, the shroud hides the Angel completely until SachielPrologueTimelineR66.HIDE_UNTIL, and
 * the flash, the shock front and the dust wall are larger and brighter.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class SachielPrologueFxR66
{
    private static final int MAX_PUFFS = 2600, MAX_STREAKS = 600;
    /**
     * Fire, smoke and glows go through buffers of their own and are drawn where they are issued, after the clouds and
     * the weather. The owner, 2026-12-04, on the N² blast: clouds lay over the fireball and its smoke wherever one
     * stood in the sky, however far behind it, and the rings on the ground showed through the ridge in front.
     * - Through the level's shared buffers a draw this late is not made at all under Oculus: its explicit flushes do
     *   nothing there, and what is still buffered is drawn in the NEXT frame, before the shader pack's deferred pass.
     *   That pass lays its clouds and sky fog over every pixel whose depth is still the sky's, and these layers write
     *   no depth. (Without a pack the game's own clouds, drawn after the particles, did the same.)
     * - The far ground is Distant Horizons' and not in the world's depth: it is lent for these draws.
     */
    private static final MultiBufferSource.BufferSource LATE = MultiBufferSource.immediate(new BufferBuilder(1 << 18));
    /** Review switch: the old path (the level's shared buffers after the particles, no far ground), to compare pictures. */
    private static final boolean OLD_PATH = Boolean.getBoolean("projectseele.prologueFxOldPathR66");
    private static final List<Puff> PUFFS = new ArrayList<>();
    private static final List<Streak> STREAKS = new ArrayList<>();
    private static final List<Ring> RINGS = new ArrayList<>();
    private static final Random RANDOM = new Random();

    /** A fire or smoke sprite: world position, drift, growth and a life in ticks. */
    private static final class Puff
    {
        final boolean fire;
        Vec3 pos, vel;
        final float size0, growth, tone, alpha0, rotation, spin, rise, drag;
        final int life;
        int age;

        Puff(boolean fire, Vec3 pos, Vec3 vel, float size0, float growth, int life, float tone, float alpha0, float rise, float drag)
        {
            this.fire = fire; this.pos = pos; this.vel = vel; this.size0 = size0; this.growth = growth; this.life = life;
            this.tone = tone; this.alpha0 = alpha0; this.rise = rise; this.drag = drag;
            this.rotation = RANDOM.nextFloat() * Mth.TWO_PI;
            this.spin = (RANDOM.nextFloat() - .5F) * .04F;
        }
    }

    /** A spark or a piece of debris on a ballistic arc, drawn as a short glowing (or dark) streak. */
    private static final class Streak
    {
        Vec3 pos, vel, last;
        final float width, r, g, b;
        final boolean dark;
        final int life;
        int age;

        Streak(Vec3 pos, Vec3 vel, float width, int life, boolean dark, float r, float g, float b)
        {
            this.pos = pos; this.last = pos; this.vel = vel; this.width = width; this.life = life; this.dark = dark;
            this.r = r; this.g = g; this.b = b;
        }
    }

    /** A shock ring: in the air facing the camera (normal null) or flat on the ground. */
    private record Ring(Vec3 pos, Vector3f normal, float speed, float width, int life, int born, float r, float g, float b, float alpha) {}

    private static ClientLevel world;
    private static int now;

    private SachielPrologueFxR66() {}

    // ------------------------------------------------------------------ render types

    /** Fire: the finale's soft density sprite, added to the picture. */
    private abstract static class FireLayer extends RenderType
    {
        private static RenderType type;

        static RenderType get()
        {
            if (type == null)
            {
                var id = FinaleSmokeTextureR42.texture();
                type = create("seele_prologue_fire_r66", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 8192, false, true,
                        CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                                .setTextureState(new TextureStateShard(id, true, false)).setTransparencyState(LIGHTNING_TRANSPARENCY)
                                .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                                .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
            }
            return type;
        }

        private FireLayer() { super("seele_prologue_fire_unused", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, true, () -> {}, () -> {}); }
    }

    // ------------------------------------------------------------------ spawning

    public static void clear()
    {
        PUFFS.clear();
        STREAKS.clear();
        RINGS.clear();
    }

    private static void add(Puff p)
    {
        if (PUFFS.size() >= MAX_PUFFS) PUFFS.remove(0);
        PUFFS.add(p);
    }

    private static void add(Streak s)
    {
        if (STREAKS.size() >= MAX_STREAKS) STREAKS.remove(0);
        STREAKS.add(s);
    }

    private static Vec3 jitter(double spread)
    {
        return new Vec3(RANDOM.nextGaussian() * spread, RANDOM.nextGaussian() * spread, RANDOM.nextGaussian() * spread);
    }

    private static Vec3 unit()
    {
        Vec3 v;
        do v = new Vec3(RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1);
        while (v.lengthSqr() > 1 || v.lengthSqr() < 1e-3);
        return v.normalize();
    }

    /** A missile or rocket bursting on the A.T. Field: a flat flash along the field, fire, sparks, a puff of smoke. */
    public static void impact(Vec3 at, Vec3 normal, float scale)
    {
        for (int i = 0; i < 6; i++)
        {
            Vec3 d = normal.scale(.6).add(unit().scale(.8)).normalize();
            add(new Puff(true, at.add(d.scale(scale * .8)), d.scale(.18 * scale), .9F * scale, .22F * scale, 9 + RANDOM.nextInt(6), 1, .95F, .02F, .86F));
        }
        for (int i = 0; i < 5; i++)
        {
            Vec3 d = normal.scale(.5).add(unit().scale(.7)).normalize();
            add(new Puff(false, at.add(d.scale(scale * 1.5)), d.scale(.06 * scale), 1.0F * scale, .06F * scale, 50 + RANDOM.nextInt(30), .42F, .55F, .03F, .95F));
        }
        for (int i = 0; i < 10; i++)
        {
            Vec3 d = normal.scale(.8).add(unit()).normalize();
            add(new Streak(at, d.scale((.9 + RANDOM.nextDouble()) * scale * .9), .16F * scale, 8 + RANDOM.nextInt(8), false, 1, .82F, .45F));
        }
        RINGS.add(new Ring(at, normal.toVector3f(), 1.0F * scale, .5F * scale, 9, now, 1, .86F, .6F, .55F));
    }

    /** An aircraft or a battery blowing apart: fireball, flung burning debris, a shock ring and smoke that lingers. */
    public static void explosion(Vec3 at, float scale, Vec3 drift)
    {
        for (int i = 0; i < 16; i++)
        {
            Vec3 d = unit();
            add(new Puff(true, at.add(d.scale(scale * 1.2 * RANDOM.nextDouble())), drift.scale(.5).add(d.scale(.3 * scale)), 1.6F * scale, .18F * scale,
                    14 + RANDOM.nextInt(12), 1, 1, .03F, .9F));
        }
        for (int i = 0; i < 14; i++)
        {
            Vec3 d = unit();
            add(new Puff(false, at.add(d.scale(scale * 2)), drift.scale(.3).add(d.scale(.08 * scale)), 1.8F * scale, .06F * scale,
                    90 + RANDOM.nextInt(60), .2F + RANDOM.nextFloat() * .1F, .8F, .05F, .96F));
        }
        for (int i = 0; i < 18; i++)
        {
            Vec3 d = unit().add(0, .4, 0).normalize();
            boolean dark = i % 3 == 0;
            add(new Streak(at, drift.scale(.5).add(d.scale((.6 + RANDOM.nextDouble() * .9) * scale)), (dark ? .35F : .22F) * scale,
                    24 + RANDOM.nextInt(20), dark, 1, .7F, .3F));
        }
        RINGS.add(new Ring(at, null, 1.5F * scale, .8F * scale, 12, now, 1, .9F, .7F, .6F));
    }

    /** A wreck or a fireball hitting the ground: a flat burst, a ground ring, dirt thrown up, a column of smoke. */
    public static void groundBlast(Vec3 at, float scale)
    {
        for (int i = 0; i < 18; i++)
        {
            Vec3 d = unit().multiply(1, .5, 1).add(0, .5, 0).normalize();
            add(new Puff(true, at.add(d.scale(scale * 1.5)), d.scale(.3 * scale), 1.8F * scale, .15F * scale, 14 + RANDOM.nextInt(12), 1, 1, .05F, .88F));
        }
        for (int i = 0; i < 18; i++)
        {
            Vec3 d = unit().multiply(1, .3, 1).add(0, .3, 0).normalize();
            add(new Puff(false, at.add(d.scale(scale * 2.5)), d.scale(.14 * scale), 2.0F * scale, .04F * scale, 120 + RANDOM.nextInt(60),
                    .26F + RANDOM.nextFloat() * .12F, .82F, .06F, .95F));
        }
        for (int i = 0; i < 24; i++)
        {
            Vec3 d = unit().multiply(1, 0, 1).normalize().add(0, .5 + RANDOM.nextDouble() * .9, 0);
            add(new Streak(at.add(0, 1, 0), d.scale((.4 + RANDOM.nextDouble() * .7) * scale), .4F * scale, 22 + RANDOM.nextInt(16), true, .4F, .3F, .2F));
        }
        RINGS.add(new Ring(at.add(0, .5, 0), new Vector3f(0, 1, 0), 2.0F * scale, 1.0F * scale, 16, now, .9F, .75F, .55F, .45F));
    }

    /** One puff of a missile's smoke trail (white) or a burning wreck's smoke (black). */
    public static void trail(Vec3 at, float size, boolean black)
    {
        if (black)
        {
            add(new Puff(false, at.add(jitter(size * .3)), new Vec3(0, .02, 0), size, size * .05F, 70 + RANDOM.nextInt(40), .12F, .78F, .06F, .97F));
            if (RANDOM.nextInt(2) == 0) add(new Puff(true, at.add(jitter(size * .2)), Vec3.ZERO, size * .7F, size * .02F, 8, 1, .8F, .02F, .9F));
        }
        else add(new Puff(false, at.add(jitter(size * .15)), jitter(.02), size, size * .045F, 46 + RANDOM.nextInt(24), .86F, .5F, .012F, .97F));
    }

    /** A launcher's back-blast and the flash at its cells. */
    public static void muzzle(Vec3 at, Vec3 dir, float scale)
    {
        add(new Puff(true, at.add(dir.scale(scale)), dir.scale(.2 * scale), 1.6F * scale, .3F * scale, 5, 1, .9F, 0, .8F));
        for (int i = 0; i < 3; i++)
            add(new Puff(false, at.subtract(dir.scale(scale * (1 + i))), dir.scale(-.12 * scale).add(jitter(.05 * scale)), 1.4F * scale, .07F * scale,
                    36 + RANDOM.nextInt(20), .7F, .5F, .02F, .94F));
    }

    /** Steam and sparks off a regenerating Angel. */
    public static void regen(Vec3 actor)
    {
        Vec3 at = actor.add(RANDOM.nextGaussian() * 5, 12 + RANDOM.nextDouble() * 42, RANDOM.nextGaussian() * 5);
        add(new Puff(false, at, new Vec3(0, .12, 0), 3, .16F, 40, .82F, .35F, .04F, .97F));
        add(new Streak(at, unit().scale(.25).add(0, .15, 0), .12F, 10, false, 1, .4F, .3F));
    }

    // ------------------------------------------------------------------ ageing

    public static void tick(ClientLevel level)
    {
        if (level != world) { clear(); world = level; }
        now++;
        for (var it = PUFFS.iterator(); it.hasNext(); )
        {
            var p = it.next();
            if (++p.age >= p.life) { it.remove(); continue; }
            p.pos = p.pos.add(p.vel);
            p.vel = p.vel.scale(p.drag).add(0, p.rise, 0);
        }
        for (var it = STREAKS.iterator(); it.hasNext(); )
        {
            var s = it.next();
            if (++s.age >= s.life) { it.remove(); continue; }
            s.last = s.pos;
            s.pos = s.pos.add(s.vel);
            s.vel = s.vel.scale(.97).add(0, -.045, 0);
        }
        RINGS.removeIf(r -> now - r.born() >= r.life());
    }

    // ------------------------------------------------------------------ drawing

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean scene = SachielPrologueClientR66.running();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES)
        {
            if (scene) drawMachines(event, mc.level);
            return;
        }
        if (event.getStage() != (OLD_PATH ? RenderLevelStageEvent.Stage.AFTER_PARTICLES : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        if (!scene && PUFFS.isEmpty() && STREAKS.isEmpty() && RINGS.isEmpty()) return;
        if (OLD_PATH)
        {
            draw(event, mc, mc.renderBuffers().bufferSource(), scene);
            return;
        }
        // The game draws its weather with the camera's turn in the model-view matrix, and it is still there at this
        // stage; the event's pose holds the same turn, and what is drawn at once would be turned twice.
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        RenderSystem.applyModelViewMatrix();
        // The scene is seen from hundreds of blocks away, over ground only Distant Horizons draws.
        boolean farGround = scene && RamielTerrainDepthR64.beginScenery(event.getProjectionMatrix());
        try
        {
            draw(event, mc, LATE, scene);
        }
        finally
        {
            if (farGround) RamielTerrainDepthR64.end();
            view.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void draw(RenderLevelStageEvent event, Minecraft mc, MultiBufferSource.BufferSource buffers, boolean scene)
    {
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        Quaternionf rotation = event.getCamera().rotation();
        Vector3f right = rotation.transform(new Vector3f(1, 0, 0)), up = rotation.transform(new Vector3f(0, 1, 0));
        PoseStack poses = event.getPoseStack();
        Matrix4f pose = poses.last().pose();
        float daylight = Mth.clamp(mc.level.getSkyDarken(partial) * 1.1F, .35F, 1);

        // Smoke first (translucent, sorted), then fire and glows added on top.
        VertexConsumer smoke = buffers.getBuffer(FinaleSmokeTextureR42.layer());
        for (var p : PUFFS) if (!p.fire) puff(smoke, pose, cam, right, up, p, partial, daylight);
        if (scene) n2Smoke(smoke, pose, cam, right, up, partial, daylight);
        buffers.endBatch(FinaleSmokeTextureR42.layer());

        VertexConsumer fire = buffers.getBuffer(FireLayer.get());
        for (var p : PUFFS) if (p.fire) puff(fire, pose, cam, right, up, p, partial, 1);
        if (scene) n2Fire(fire, pose, cam, right, up, partial);
        buffers.endBatch(FireLayer.get());

        VertexConsumer glow = buffers.getBuffer(EnergyGlowR24.CROSS);
        for (var s : STREAKS) streak(glow, pose, cam, s, partial);
        for (var r : RINGS) ring(glow, poses, cam, r, partial);
        if (scene) sceneGlows(glow, poses, cam, partial);
        buffers.endBatch(EnergyGlowR24.CROSS);

        if (scene)
        {
            VertexConsumer shell = buffers.getBuffer(EnergyGlowR24.SMOKE);
            n2Shell(shell, poses, cam, partial);
            buffers.endBatch(EnergyGlowR24.SMOKE);
        }
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Vector3f centre, Vector3f right, Vector3f up, float size, float angle,
                             float r, float g, float b, float a)
    {
        // A sprite on top of the camera would blank the whole picture: it fades out as the camera comes into it.
        a *= Mth.clamp((centre.length() - size * .6F) / (size * .8F), 0, 1);
        if (a <= .004F || size <= .01F) return;
        float c = Mth.cos(angle) * size, s = Mth.sin(angle) * size;
        Vector3f ax = new Vector3f(right).mul(c).add(new Vector3f(up).mul(s));
        Vector3f ay = new Vector3f(up).mul(c).sub(new Vector3f(right).mul(s));
        Vector3f normal = new Vector3f(right).cross(up).normalize();
        float[][] corners = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
        for (float[] k : corners)
        {
            Vector3f p = new Vector3f(centre).add(new Vector3f(ax).mul(k[0])).add(new Vector3f(ay).mul(k[1]));
            out.vertex(pose, p.x, p.y, p.z).color(Mth.clamp(r, 0, 1), Mth.clamp(g, 0, 1), Mth.clamp(b, 0, 1), Mth.clamp(a, 0, 1))
                    .uv(k[2], k[3]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(normal.x, normal.y, normal.z).endVertex();
        }
    }

    private static Vector3f rel(Vec3 p, Vec3 cam)
    {
        return new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
    }

    /** Fire cools from white through yellow and orange to a dull red as {@code heat} falls from 1 to 0. */
    private static float[] heat(float heat)
    {
        heat = Mth.clamp(heat, 0, 1);
        if (heat > .75F) { float k = (heat - .75F) / .25F; return new float[] {1, .82F + .16F * k, .45F + .45F * k}; }
        if (heat > .4F) { float k = (heat - .4F) / .35F; return new float[] {1, .5F + .32F * k, .14F + .31F * k}; }
        float k = heat / .4F;
        return new float[] {.45F + .55F * k, .12F + .38F * k, .04F + .1F * k};
    }

    private static void puff(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, Puff p, float partial, float daylight)
    {
        float t = p.age + partial, f = t / p.life;
        Vec3 at = p.pos.add(p.vel.scale(partial));
        float size = p.size0 + p.growth * t;
        float angle = p.rotation + p.spin * t;
        if (p.fire)
        {
            float[] c = heat(1 - f * 1.1F);
            float a = p.alpha0 * (1 - f) * (1 - f) * Math.min(1, t / 1.5F);
            quad(out, pose, rel(at, cam), right, up, size, angle, c[0], c[1], c[2], a);
        }
        else
        {
            float a = p.alpha0 * Math.min(1, t / 4F) * (1 - f) * (1 - f * .3F);
            float tone = p.tone * daylight;
            quad(out, pose, rel(at, cam), right, up, size, angle, tone, tone * .97F, tone * .93F, a);
        }
    }

    private static void streak(VertexConsumer out, Matrix4f pose, Vec3 cam, Streak s, float partial)
    {
        Vec3 head = s.pos.add(s.vel.scale(partial));
        Vec3 tail = head.subtract(s.vel.scale(2.2));
        float f = (s.age + partial) / s.life, a = (1 - f);
        if (s.dark)
        {
            RibbonRenderer.drawStarRibbon(pose, out, rel(tail, cam), rel(head, cam), s.width * .5F, s.width * .2F, 1, .5F, .15F, .5F * a);
            return;
        }
        RibbonRenderer.drawStarRibbon(pose, out, rel(tail, cam), rel(head, cam), s.width * .3F, s.width, s.r, s.g, s.b, a);
    }

    private static void ring(VertexConsumer out, PoseStack poses, Vec3 cam, Ring r, float partial)
    {
        float t = now - r.born() + partial, f = t / r.life();
        if (f >= 1) return;
        float radius = r.speed() * t, a = r.alpha() * (1 - f) * (1 - f);
        poses.pushPose();
        poses.translate(r.pos().x - cam.x, r.pos().y - cam.y, r.pos().z - cam.z);
        Vector3f n = r.normal() != null ? r.normal() : new Vector3f((float) (cam.x - r.pos().x), (float) (cam.y - r.pos().y), (float) (cam.z - r.pos().z));
        Vector3f[] basis = RibbonRenderer.planeBasis(n);
        RibbonRenderer.drawPolyRing(poses.last().pose(), out, basis[0], basis[1], 28, radius, r.width() * (1 + f), r.r(), r.g(), r.b(), a);
        poses.popPose();
    }

    // ------------------------------------------------------------------ the scene from the timeline

    private static int light(ClientLevel level, Vec3 at)
    {
        return LevelRenderer.getLightColor(level, BlockPos.containing(at));
    }

    /** Aircraft, batteries and guns, wrecks and the falling mine, as rigid meshes among the entities. */
    private static void drawMachines(RenderLevelStageEvent event, ClientLevel level)
    {
        var route = SachielPrologueClientR66.route();
        if (route == null) return;
        float partial = event.getPartialTick();
        double t = SachielPrologueClientR66.elapsed(partial);
        Vec3 cam = event.getCamera().getPosition();
        Vec3 actor = SachielPrologueClientR66.actorAt(partial);
        var ground = SachielPrologueClientR66.ground();
        PoseStack poses = event.getPoseStack();
        MultiBufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();

        for (int i = 0; i < SITES.size(); i++)
        {
            if (!siteShown(i, t)) continue;
            var site = SITES.get(i);
            Vec3 base = sitePosition(route, i, ground);
            if (base.distanceToSqr(cam) > 700 * 700) continue;
            boolean wreck = !siteStanding(i, t);
            Vec3 aim = actor.add(0, FIELD_HEIGHT, 0);
            Vec3 d = aim.subtract(base);
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float pitch = site.kind() == SiteKind.LAUNCHER ? 34 : (float) Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            int lit = light(level, base.add(0, 4, 0));
            String basePart = site.kind() == SiteKind.LAUNCHER ? "launcher_base" : "gun_base";
            String head = site.kind() == SiteKind.LAUNCHER ? "launcher_pod" : "gun_head";
            float[] pivot = PrologueMeshesR66.pivot(head);
            poses.pushPose();
            poses.translate(base.x - cam.x, base.y + 1.2 - cam.y, base.z - cam.z);
            if (wreck) { poses.mulPose(Axis.ZP.rotationDegrees(9)); poses.mulPose(Axis.XP.rotationDegrees(-6)); }
            poses.mulPose(Axis.YP.rotationDegrees(-yaw));
            PrologueMeshesR66.draw(basePart, wreck, poses, buffers, lit);
            poses.translate(pivot[0], pivot[1], pivot[2]);
            poses.mulPose(Axis.XP.rotationDegrees(wreck ? -8 : -pitch));
            PrologueMeshesR66.draw(head, wreck, poses, buffers, lit);
            poses.popPose();
        }

        for (int i = 0; i < FIGHTERS; i++)
        {
            Vec3 at = fighter(route, i, t);
            if (at == null) continue;
            Vec3 v = fighterVelocity(route, i, t);
            Vec3 a = fighterVelocity(route, i, t + 1).subtract(fighterVelocity(route, i, t - 1));
            float bank = (float) Mth.clamp(-Math.toDegrees(Math.atan2(a.dot(lateral(v.normalize())) * 6, 1)), -70, 70);
            drawCraft("fighter", false, at, v, bank, 0, poses, buffers, cam, light(level, at));
        }
        var fw = fighterWreck(route);
        double fall = t - fw.hitTick();
        int fighterFall = wreckFall(fw, ground);
        if (fall >= 0 && fall < fighterFall && t < CUT)
        {
            Vec3 at = wreckAt(fw, fall);
            Vec3 v = wreckAt(fw, fall + 1).subtract(at);
            drawCraft("fighter", true, at, v, (float) (fall * 14), (float) (fall * 6), poses, buffers, cam, light(level, at));
        }

        float spin = (float) ((t * 47) % 360);
        float[][] rotors = PrologueMeshesR66.points("rotors");
        for (int i = 0; i < GUNSHIPS; i++)
        {
            Vec3 at = gunship(route, i, t);
            if (at == null) continue;
            // On station it faces the Angel; arriving and leaving it faces where it flies.
            Vec3 toward = actor.subtract(at).multiply(1, 0, 1).normalize();
            Vec3 next = gunship(route, i, t + 1);
            Vec3 flying = next == null ? toward : next.subtract(at).multiply(1, 0, 1);
            flying = flying.lengthSqr() < 1e-6 ? toward : flying.normalize();
            double k = t < GUN_ON_STATION ? Mth.clamp((t - GUN_ARRIVE) / (GUN_ON_STATION - GUN_ARRIVE) * 1.4 - .4, 0, 1)
                    : t >= GUN_DEPART ? 1 - Mth.clamp((t - GUN_DEPART) / 12, 0, 1) : 1;
            Vec3 heading = flying.lerp(toward, k);
            drawGunship(at, heading, false, spin + 40 * i, 0, rotors, poses, buffers, cam, light(level, at));
        }
        var gw = gunshipWreck(route);
        double gFall = t - gw.hitTick();
        int gunshipFall = wreckFall(gw, ground);
        if (gFall >= 0 && gFall < gunshipFall && t < CUT)
        {
            Vec3 at = wreckAt(gw, gFall);
            float yawSpin = (float) (gFall * 16);
            Vec3 heading = new Vec3(Math.sin(Math.toRadians(yawSpin)), 0, Math.cos(Math.toRadians(yawSpin)));
            drawGunship(at, heading, true, spin * .4F, (float) Math.min(40, gFall * 1.4), rotors, poses, buffers, cam, light(level, at));
        }

        Vec3 mine = n2Mine(route, t);
        if (mine != null)
        {
            Vec3 next = n2Mine(route, t + 1);
            Vec3 v = next == null ? new Vec3(0, -1, 0) : next.subtract(mine);
            drawCraft("n2_mine", false, mine, v, (float) (t * 20 % 360), 0, poses, buffers, cam, LightTexture.FULL_BRIGHT);
        }
    }

    private static void drawCraft(String part, boolean wreck, Vec3 at, Vec3 velocity, float roll, float tumble, PoseStack poses,
                                  MultiBufferSource buffers, Vec3 cam, int light)
    {
        if (velocity.lengthSqr() < 1e-8) velocity = new Vec3(0, 0, 1);
        float yaw = (float) Math.toDegrees(Math.atan2(velocity.x, velocity.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-velocity.y, Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z)));
        poses.pushPose();
        poses.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        poses.mulPose(Axis.XP.rotationDegrees(pitch + tumble));
        poses.mulPose(Axis.ZP.rotationDegrees(roll));
        PrologueMeshesR66.draw(part, wreck, poses, buffers, light);
        poses.popPose();
    }

    private static void drawGunship(Vec3 at, Vec3 heading, boolean wreck, float spin, float nose, float[][] rotors, PoseStack poses,
                                    MultiBufferSource buffers, Vec3 cam, int light)
    {
        float yaw = heading.horizontalDistanceSqr() < 1e-8 ? 0 : (float) Math.toDegrees(Math.atan2(heading.x, heading.z));
        poses.pushPose();
        poses.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        poses.mulPose(Axis.XP.rotationDegrees(4 + nose));
        PrologueMeshesR66.draw("gunship", wreck, poses, buffers, light);
        for (float[] r : rotors)
        {
            poses.pushPose();
            poses.translate(r[0], r[1], r[2]);
            poses.mulPose(Axis.YP.rotationDegrees(r[0] < 0 ? spin : -spin));
            PrologueMeshesR66.draw("gunship_rotor", wreck, poses, buffers, light);
            poses.popPose();
        }
        poses.popPose();
    }

    /** Missiles, tracers, afterburners, the lance and the blast's ground glow: additive ribbons. */
    private static void sceneGlows(VertexConsumer out, PoseStack poses, Vec3 cam, float partial)
    {
        var route = SachielPrologueClientR66.route();
        if (route == null) return;
        Matrix4f pose = poses.last().pose();
        double t = SachielPrologueClientR66.elapsed(partial);
        var ground = SachielPrologueClientR66.ground();
        for (var shot : shots(route))
        {
            if (shot.launch() > t) break;
            double k = (t - shot.launch()) / shot.flight();
            if (k >= 1 || k < 0) continue;
            Vec3 from = shotOrigin(route, shot, ground), to = shotTarget(route, shot, ground);
            Vec3 head = shotPoint(from, to, k, shot);
            Vec3 behind = shotPoint(from, to, Math.max(0, k - (shot.tracer() ? .35 : .06)), shot);
            if (shot.tracer())
            {
                RibbonRenderer.drawStarRibbon(pose, out, rel(behind, cam), rel(head, cam), .08F, .22F, 1, .8F, .35F, .95F);
                continue;
            }
            // Motor flame: a hot white core in an orange flare, sized to read from the far shots.
            RibbonRenderer.drawSoftStarRibbon(pose, out, rel(behind, cam), rel(head, cam), 1.6F, .5F, 1, .62F, .22F, .8F);
            RibbonRenderer.drawStarRibbon(pose, out, rel(behind.lerp(head, .5), cam), rel(head, cam), .45F, .22F, 1, .96F, .8F, 1);
        }
        // Afterburners on the fighters, still running.
        float[][] nozzles = PrologueMeshesR66.points("nozzles");
        for (int i = 0; i < FIGHTERS; i++)
        {
            Vec3 at = fighter(route, i, t);
            if (at == null) continue;
            Vec3 v = fighterVelocity(route, i, t).normalize();
            Vec3 side = lateral(v).normalize(), up = side.cross(v).normalize();
            for (float[] n : nozzles)
            {
                Vec3 p = at.add(side.scale(-n[0])).add(up.scale(n[1])).add(v.scale(n[2]));
                RibbonRenderer.drawSoftStarRibbon(pose, out, rel(p, cam), rel(p.subtract(v.scale(5.5)), cam), .9F, .2F, 1, .55F, .25F, .85F);
            }
        }
        // The lance: a charge at the face, then a white core in a rose sheath to the target, flaring where it lands.
        Vec3 actor = SachielPrologueClientR66.actorAt(partial);
        for (var lance : LANCES)
        {
            double d = t - lance.tick();
            if (d < -6 || d > LANCE_TRAVEL + LANCE_BURN) continue;
            Vec3 face = face(actor, forward(route, t));
            if (d < 0)
            {
                float k = (float) ((d + 6) / 6);
                RibbonRenderer.drawSoftStarRibbon(pose, out, rel(face.add(0, -2 * k, 0), cam), rel(face.add(0, 2 * k, 0), cam), 5 * k, 5 * k, 1, .7F, .85F, .7F * k);
                continue;
            }
            Vec3 target = lanceTarget(route, lance, ground);
            double reach = Math.min(1, d / LANCE_TRAVEL);
            Vec3 tip = face.lerp(target, reach);
            float a = (float) (d < LANCE_TRAVEL + 2 ? 1 : 1 - (d - LANCE_TRAVEL - 2) / (LANCE_BURN - 2));
            RibbonRenderer.drawSoftStarRibbon(pose, out, rel(face, cam), rel(tip, cam), 6.5F * a, 4.5F * a, 1, .45F, .62F, .55F * a);
            RibbonRenderer.drawStarRibbon(pose, out, rel(face, cam), rel(tip, cam), 1.6F * a, 1.2F * a, 1, .9F, .95F, a);
            RibbonRenderer.drawSoftStarRibbon(pose, out, rel(face.add(0, -4, 0), cam), rel(face.add(0, 4, 0), cam), 9 * a, 9 * a, 1, .75F, .85F, .8F * a);
        }
        // Ground zero glowing under the cloud.
        double since = t - N2_BLAST;
        Vec3 blast = SachielPrologueClientR66.blast();
        if (blast != null && since > 0 && since < 560)
        {
            float a = (float) Math.exp(-since / 160);
            poses.pushPose();
            poses.translate(blast.x - cam.x, blast.y + .6 - cam.y, blast.z - cam.z);
            // A burning rim spreading out under the smoke, not a painted disc.
            RibbonRenderer.drawGroundRing(poses.last().pose(), out, (float) (34 + since * .3), 13, 1, .42F, .1F, .4F * a);
            RibbonRenderer.drawGroundRing(poses.last().pose(), out, (float) (20 + since * .18), 7, 1, .62F, .22F, .36F * a);
            RibbonRenderer.drawGroundRing(poses.last().pose(), out, (float) (60 + since * .5), 18, 1, .32F, .06F, .22F * a);
            poses.popPose();
            // The shock front: a bright line racing out over the ground for the first seconds, a fainter one after it.
            if (since < 90)
            {
                float r = (float) shockRadius(since), fa = (float) (1 - since / 90);
                poses.pushPose();
                poses.translate(blast.x - cam.x, blast.y + 1.5 - cam.y, blast.z - cam.z);
                RibbonRenderer.drawGroundRing(poses.last().pose(), out, r, 4F + r * .016F, 1, .92F, .78F, .9F * fa * fa);
                RibbonRenderer.drawGroundRing(poses.last().pose(), out, r * .82F, 3F + r * .01F, 1, .8F, .6F, .45F * fa * fa);
                poses.popPose();
            }
        }
    }

    // ------------------------------------------------------------------ the N² blast

    public static double shockRadius(double since)
    {
        return since <= 0 ? 0 : 700 * (1 - Math.exp(-since / 50)) + since * 1.5;
    }

    private static double hash(int i, int salt)
    {
        int n = i * 374761393 + salt * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0x7fffffff) / (double) 0x7fffffff;
    }

    private static double fireballRadius(double since) { return 95 * (1 - Math.exp(-since / 8)); }

    private static double capHeight(double since) { return since < 12 ? 0 : 40 + 330 * (1 - Math.exp(-(since - 12) / 110)); }

    private static double capRadius(double since) { return since < 20 ? 0 : 28 + 92 * (1 - Math.exp(-(since - 20) / 120)); }

    /** How much of the cloud is left: all of it for thirty-seven seconds, then thinning, never gone before the end. */
    private static float cloudAlpha(double since)
    {
        return (float) Mth.clamp(1 - (since - 750) / 600, .55, 1);
    }

    private static Vec3 fireballCentre(Vec3 blast, double since)
    {
        double r = fireballRadius(since);
        return blast.add(0, r * .55 + Math.min(since, 260) * .5, 0);
    }

    private static void n2Fire(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float partial)
    {
        Vec3 blast = SachielPrologueClientR66.blast();
        if (blast == null) return;
        double t = SachielPrologueClientR66.elapsed(partial);
        double since = t - N2_BLAST;
        if (since < 0) return;
        silhouetteGlow(out, pose, cam, right, up, partial, t);
        if (since > 440) return;
        double r = fireballRadius(since);
        Vec3 c = fireballCentre(blast, since);
        // The glare: a sun on the ground for the first seconds, washing over everything round it.
        if (since < 70)
        {
            float g = (float) Math.pow(1 - since / 70, 2);
            quad(out, pose, rel(c, cam), right, up, (float) (r * 2.6 + 60), 0, 1, .95F, .82F, .95F * g);
            quad(out, pose, rel(c, cam), right, up, (float) (r * 1.3 + 25), 1.3F, 1, 1, .95F, g);
        }
        int n = 96;
        for (int i = 0; i < n; i++)
        {
            double y = 1 - 2 * (i + .5) / n, rr = Math.sqrt(1 - y * y), phi = i * 2.39996 + since * .01 * (hash(i, 1) - .5);
            double depth = .3 + .7 * hash(i, 2);
            Vec3 d = new Vec3(Math.cos(phi) * rr, y * (y < 0 ? .55 : 1), Math.sin(phi) * rr);
            Vec3 at = c.add(d.scale(r * depth));
            float h = (float) (Math.exp(-since / (62 + 46 * (1 - depth))) * (1.2 - .35 * depth));
            float[] col = heat(h);
            float a = (float) Mth.clamp(1 - (since - 60 - 110 * (1 - depth)) / 220, 0, 1) * .9F;
            quad(out, pose, rel(at, cam), right, up, (float) (r * (.34 + .24 * hash(i, 3))), (float) (hash(i, 4) * 6.28 + since * .01),
                    col[0], col[1], col[2], a);
        }
        // Fire inside the rising stem and under the cap.
        double hc = capHeight(since), rc = capRadius(since);
        for (int i = 0; i < 26 && since > 15; i++)
        {
            double k = hash(i, 9), ang = i * 2.39996 + since * .02;
            Vec3 at = blast.add(Math.cos(ang) * (9 + 13 * k), k * hc * .85, Math.sin(ang) * (9 + 13 * k));
            float[] col = heat((float) (.6 * Math.exp(-since / 170)));
            quad(out, pose, rel(at, cam), right, up, (float) (19 + 12 * k), (float) (k * 6.28), col[0], col[1], col[2], (float) (.75 * Math.exp(-since / 200)));
        }
        for (int i = 0; i < 26 && since > 25; i++)
        {
            double ang = i * Mth.TWO_PI / 26 + since * .006;
            Vec3 at = blast.add(Math.cos(ang) * rc * .8, hc - rc * .25, Math.sin(ang) * rc * .8);
            float[] col = heat((float) (.55 * Math.exp(-(since - 25) / 140)));
            quad(out, pose, rel(at, cam), right, up, (float) (rc * .45), (float) (hash(i, 5) * 6.28), col[0], col[1], col[2], (float) (.65 * Math.exp(-(since - 25) / 170)));
        }
    }

    /**
     * Fire glowing in the smoke behind the Angel, from where it stands as seen from the camera: while it is hidden the
     * smoke there burns orange, and as the smoke opens the Angel (drawn dark) stands against it. Depth-tested, so the
     * body cuts its own shape out of the glow.
     */
    private static void silhouetteGlow(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float partial, double t)
    {
        if (t < N2_BLAST + 20 || t >= SILHOUETTE_UNTIL + 40) return;
        Vec3 actor = SachielPrologueClientR66.actorAt(partial);
        Vec3 away = actor.subtract(cam).multiply(1, 0, 1);
        away = away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize();
        Vec3 side = lateral(away);
        // The glow sinks low as the body comes back into the picture (it cuts its shape out of the glow, which must not
        // appear at a stroke) and rises behind it as the smoke opens.
        double sink = t < HIDE_UNTIL ? .15 + .4 * (1 - Mth.clamp((t - HIDE_UNTIL + 60) / 60, 0, 1)) : .15 + .85 * Mth.clamp((t - HIDE_UNTIL) / 70, 0, 1);
        float level = (float) (Mth.clamp((t - N2_BLAST - 20) / 40, 0, 1) * sink * (1 - Mth.clamp((t - SILHOUETTE_UNTIL + 40) / 80, 0, 1)));
        float flicker = .85F + .15F * Mth.sin((float) t * .37F) * Mth.sin((float) t * .113F + 1);
        for (int i = 0; i < 9; i++)
        {
            double k = hash(i, 40);
            Vec3 at = actor.add(away.scale(14 + 10 * k)).add(side.scale((hash(i, 41) - .5) * 30)).add(0, 8 + 50 * hash(i, 42), 0);
            float[] col = heat((float) (.42 + .12 * k));
            quad(out, pose, rel(at, cam), right, up, (float) (22 + 12 * k), (float) (k * 6.28 + t * .004), col[0], col[1], col[2], .42F * level * flicker);
        }
        // The burns themselves: hot points on the body that fade as they close.
        float regen = (float) (Mth.clamp((t - Math.max(REGEN_FROM, HIDE_UNTIL)) / 40, 0, 1) * (1 - Mth.clamp((t - REGEN_UNTIL + 60) / 60, 0, 1)));
        if (regen <= 0) return;
        Vec3 toward = away.reverse();
        for (int i = 0; i < 7; i++)
        {
            double k = hash(i, 43);
            Vec3 at = actor.add(toward.scale(5)).add(side.scale((hash(i, 44) - .5) * 14)).add(0, 14 + 40 * hash(i, 45), 0);
            float pulse = .6F + .4F * Mth.sin((float) (t * .21 + i * 1.9));
            quad(out, pose, rel(at, cam), right, up, (float) (3.5 + 3 * k), 0, 1, .55F, .25F, .5F * regen * pulse);
        }
    }

    private static double warm(double since)
    {
        return Math.exp(-since / 300);
    }

    private static void n2Smoke(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float partial, float daylight)
    {
        Vec3 blast = SachielPrologueClientR66.blast();
        if (blast == null) return;
        double since = SachielPrologueClientR66.elapsed(partial) - N2_BLAST;
        if (since < 4) return;
        var ground = SachielPrologueClientR66.ground();
        float fade = cloudAlpha(since);
        // The cloud is lit by its own fire for a long while: at dusk it must still read as a cloud, not a dark blot.
        float glow = (float) Math.exp(-since / 520);
        daylight = Math.max(daylight, .55F + .3F * glow);
        double hc = capHeight(since), rc = capRadius(since), minor = 16 + .36 * rc;
        // Smoke taking over the fireball as it cools and lifts into the cap.
        if (since < 420)
        {
            double r = fireballRadius(since);
            Vec3 c = fireballCentre(blast, since);
            float a = (float) (Mth.clamp((since - 14) / 50, 0, 1) * Mth.clamp(1 - (since - 260) / 160, 0, 1)) * .9F * fade;
            for (int i = 0; i < 56; i++)
            {
                double y = 1 - 2 * (i + .5) / 56, rr = Math.sqrt(1 - y * y), phi = i * 2.39996;
                Vec3 at = c.add(new Vec3(Math.cos(phi) * rr, y * .7, Math.sin(phi) * rr).scale(r * (.55 + .4 * hash(i, 6))));
                float tone = (float) (.22 + .12 * hash(i, 7)) * daylight;
                quad(out, pose, rel(at, cam), right, up, (float) (r * .45), (float) (hash(i, 8) * 6.28), tone * 1.1F, tone * .95F, tone * .82F, a);
            }
        }
        if (since > 14)
        {
            // Stem: smoke climbing a column that narrows to the cap.
            float a = (float) Mth.clamp((since - 14) / 40, 0, 1) * .85F * fade;
            // The stem's foot is the smoke the Angel stands in: it thins with the shroud until the cut takes us away.
            double tick = since + N2_BLAST;
            float foot = tick >= HIDE_UNTIL && tick < CUT ? .35F + .65F * (float) Math.pow(shroud(tick), 1.5) : 1;
            for (int i = 0; i < 40; i++)
            {
                double k = (hash(i, 10) + since * .004) % 1, h = k * hc * .9, ang = i * 2.39996 + since * .015;
                double radius = 14 + 42 * (1 - k) * (1 - k);
                Vec3 at = blast.add(Math.cos(ang) * radius * .6, h + 6, Math.sin(ang) * radius * .6);
                float tone = (float) (.3 + .1 * hash(i, 11)) * daylight;
                float stemWarm = (float) (warm(since) * (1 - k) * .3);
                quad(out, pose, rel(at, cam), right, up, (float) (radius * .9 + 7), (float) (hash(i, 12) * 6.28 + since * .004), tone + stemWarm, tone * .95F + stemWarm * .3F, tone * .88F, h < 80 ? a * foot : a);
            }
        }
        if (since > 20)
        {
            // Cap: a torus rolling up its outside and in over its top, a dome above it; warm underneath while it burns.
            float a = (float) Mth.clamp((since - 20) / 40, 0, 1) * .9F * fade;
            float warm = (float) Math.exp(-(since - 20) / 380);
            int around = 24, tube = 5;
            for (int i = 0; i < around; i++)
                for (int j = 0; j < tube; j++)
                {
                    double phi = (i + .5 * (j % 2)) * Mth.TWO_PI / around + since * .002;
                    double psi = j * Mth.TWO_PI / tube + since * .018 + hash(i, j) * .6;
                    double ring = rc + Math.cos(psi) * minor;
                    Vec3 at = blast.add(Math.cos(phi) * ring, hc + Math.sin(psi) * minor * .8, Math.sin(phi) * ring);
                    double under = Math.max(0, -Math.sin(psi));
                    float tone = (float) (.38 + .22 * Math.max(0, Math.sin(psi)) + .06 * hash(i * 7 + j, 13)) * daylight;
                    float r = tone + (float) (warm * under * .45), g = tone * .95F + (float) (warm * under * .12), b = tone * .9F;
                    quad(out, pose, rel(at, cam), right, up, (float) (minor * 1.05), (float) (hash(i, j + 20) * 6.28 + since * .003), r, g, b, a);
                }
            for (int i = 0; i < 20; i++)
            {
                double ang = i * 2.39996, k = hash(i, 14);
                Vec3 at = blast.add(Math.cos(ang) * rc * .7 * k, hc + minor * .9, Math.sin(ang) * rc * .7 * k);
                float tone = (float) (.55 + .1 * hash(i, 15)) * daylight;
                quad(out, pose, rel(at, cam), right, up, (float) (minor * 1.2), (float) (k * 6.28), tone, tone * .97F, tone * .94F, a);
            }
        }
        // The dust wall the shock front drives over the ground, then the base surge rolling out low and slow.
        double shock = shockRadius(since);
        if (since < 230)
        {
            // The dust wall: lit by the flash at first, two rows high, thick until it has run far out.
            float a = (float) Math.pow(1 - since / 230, .7) * .92F;
            float lit = (float) Math.exp(-since / 40) * .35F;
            for (int row = 0; row < 2; row++)
                for (int i = 0; i < (row == 0 ? 72 : 40); i++)
                {
                    int count = row == 0 ? 72 : 40;
                    double ang = i * Mth.TWO_PI / count + hash(i, 16 + row * 30) * .1;
                    double reach = shock * (row == 0 ? 1 : .93);
                    double x = blast.x + Math.cos(ang) * reach, z = blast.z + Math.sin(ang) * reach;
                    double size = (14 + reach * .04) * (row == 0 ? 1 : .85);
                    // The wall rolls past the camera, not over it: the picture must not go blind.
                    if (Math.hypot(x - cam.x, z - cam.z) < size * 2.2) continue;
                    double y = ground.y(x, z, blast.y) + size * (row == 0 ? .4 : 1.35);
                    float tone = (float) (.62 + .1 * hash(i, 17)) * daylight;
                    quad(out, pose, rel(new Vec3(x, y, z), cam), right, up, (float) size, (float) (hash(i, 18 + row) * 6.28),
                            tone + lit, tone * .9F + lit * .8F, tone * .78F + lit * .5F, a * (row == 0 ? 1 : .75F));
                }
        }
        double surge = 60 + 260 * (1 - Math.exp(-since / 160));
        float sa = (float) (Mth.clamp(since / 30, 0, 1) * Mth.clamp(1 - (since - 200) / 400, .4, 1)) * .7F * fade;
        for (int i = 0; i < 48; i++)
        {
            double ang = i * Mth.TWO_PI / 48 + hash(i, 19) * .2, k = .55 + .45 * hash(i, 20);
            double x = blast.x + Math.cos(ang) * surge * k, z = blast.z + Math.sin(ang) * surge * k;
            double size = 28 + 14 * hash(i, 21);
            double y = ground.y(x, z, blast.y) + size * .5;
            float tone = (float) (.3 + .1 * hash(i, 22)) * daylight;
            quad(out, pose, rel(new Vec3(x, y, z), cam), right, up, (float) size, (float) (hash(i, 23) * 6.28 + since * .002), tone, tone * .93F, tone * .84F, sa);
        }
        drawShroud(out, pose, cam, right, up, partial, since + N2_BLAST, daylight);
    }

    /**
     * The smoke round the Angel (owner 2026-12-02: thick enough to hide it): a ring of heavy smoke all round it and,
     * between it and whoever watches, a wall three puffs deep, solid while SachielPrologueTimelineR66.shroud is 1 and
     * thinning with it. Lit warm from below by the fire at its feet.
     */
    private static void drawShroud(VertexConsumer out, Matrix4f pose, Vec3 cam, Vector3f right, Vector3f up, float partial, double t, float daylight)
    {
        float thick = shroud(t);
        if (thick <= 0) return;
        // Many puffs overlap in front of it: each fades faster than the shroud, or the stack stays opaque until the
        // shroud is nearly gone and the dark shape never shows through it.
        float ringAlpha = .95F * (float) Math.pow(thick, 1.6), wallAlpha = .97F * (float) Math.pow(thick, 2.2);
        Vec3 actor = SachielPrologueClientR66.actorAt(partial);
        double since = t - N2_BLAST;
        float warm = (float) (.22 * Math.exp(-since / 260));
        for (int i = 0; i < 28; i++)
        {
            double ang = i * 2.39996 + since * .006, k = hash(i, 24);
            Vec3 at = actor.add(Math.cos(ang) * (10 + 14 * k), 6 + 58 * hash(i, 25), Math.sin(ang) * (10 + 14 * k));
            float tone = (float) (.2 + .08 * k) * daylight;
            float under = (float) (1 - hash(i, 25));
            quad(out, pose, rel(at, cam), right, up, (float) (17 + 9 * k), (float) (k * 6.28 + since * .003),
                    tone + warm * under, tone * .94F + warm * under * .35F, tone * .86F, ringAlpha);
        }
        Vec3 toward = cam.subtract(actor).multiply(1, 0, 1);
        if (toward.lengthSqr() < 1e-6) return;
        toward = toward.normalize();
        Vec3 side = lateral(toward);
        for (int layer = 0; layer < 3; layer++)
            for (int col = -2; col <= 2; col++)
                for (int row = 0; row < 5; row++)
                {
                    int i = layer * 25 + (col + 2) * 5 + row;
                    double drift = Math.sin(since * .01 + i) * 2;
                    Vec3 at = actor.add(toward.scale(20 + layer * 9 + 4 * hash(i, 26)))
                            .add(side.scale(col * 12 + (hash(i, 27) - .5) * 6 + drift))
                            .add(0, 4 + row * 14 + (hash(i, 28) - .5) * 6, 0);
                    float tone = (float) (.21 + .07 * hash(i, 29)) * daylight;
                    float under = row == 0 ? 1 : row == 1 ? .5F : 0;
                    quad(out, pose, rel(at, cam), right, up, (float) (15 + 4 * hash(i, 30)), (float) (hash(i, 31) * 6.28 + since * .002),
                            tone + warm * under, tone * .95F + warm * under * .35F, tone * .88F, wallAlpha);
                }
    }

    /** The condensation shell: a pale sphere racing out from the fireball for the first second, clearest at its rim. */
    private static void n2Shell(VertexConsumer out, PoseStack poses, Vec3 cam, float partial)
    {
        Vec3 blast = SachielPrologueClientR66.blast();
        if (blast == null) return;
        double since = SachielPrologueClientR66.elapsed(partial) - N2_BLAST;
        if (since < 2 || since > 44) return;
        shell(out, poses, cam, blast.add(0, 20, 0), (float) (since * 13), (float) (1 - (since - 2) / 42) * .5F);
        if (since > 7) shell(out, poses, cam, blast.add(0, 14, 0), (float) ((since - 7) * 8.5), (float) Mth.clamp(1 - (since - 7) / 37, 0, 1) * .3F);
    }

    private static void shell(VertexConsumer out, PoseStack poses, Vec3 cam, Vec3 c, float radius, float base)
    {
        poses.pushPose();
        poses.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
        Matrix4f pose = poses.last().pose();
        Vector3f eye = new Vector3f((float) (cam.x - c.x), (float) (cam.y - c.y), (float) (cam.z - c.z)).normalize();
        int lat = 10, lon = 24;
        for (int i = 0; i < lat; i++)
            for (int j = 0; j < lon; j++)
            {
                Vector3f[] p = new Vector3f[4];
                int[][] k = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int q = 0; q < 4; q++)
                {
                    double th = Math.PI * (k[q][0] / (double) lat) * .62, ph = Mth.TWO_PI * k[q][1] / lon;
                    p[q] = new Vector3f((float) (Math.sin(th) * Math.cos(ph)), (float) Math.cos(th), (float) (Math.sin(th) * Math.sin(ph)));
                }
                Vector3f n = new Vector3f(p[0]).add(p[2]).normalize();
                float rim = 1 - Math.abs(n.dot(eye));
                float a = base * rim * rim;
                for (Vector3f v : p) v.mul(radius);
                RibbonRenderer.quadBothSides(pose, out, p[0], p[1], p[2], p[3], .92F, .93F, .95F, a);
            }
        poses.popPose();
    }
}
