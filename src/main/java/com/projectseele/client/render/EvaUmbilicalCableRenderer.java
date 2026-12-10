package com.projectseele.client.render;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaPowerPortsR48;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.UmbilicalRulesR66;
import com.projectseele.entity.UmbilicalTrailR66;
import com.projectseele.network.ClientboundUmbilicalTrailR66;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * R66 umbilical cables (UMBILICAL_AUDIT_R66 4.4): a thick black ribbed tube along the path the server sends
 * ({@link ClientboundUmbilicalTrailR66}), shaped by {@link UmbilicalCableGeometryR66}, plus the carrier rack's short
 * lead. Drawn through the vanilla entity render types, so it is lit, fogged and passes through a shader pack's
 * entity programs (a mod ShaderInstance draws nothing under Oculus). A cable that leaves the Unit stays where it lay,
 * its hanging part falls flat, and after a minute it fades.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EvaUmbilicalCableRenderer
{
    private static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "textures/entity/umbilical_cable_r66.png");
    private static final double CULL_DISTANCE = 320, OUTLET_HEIGHT = 1.15;
    private static final int DEAD_TICKS = 1200, FADE_TICKS = 40, MAX_DEAD = 16, ARC_TICKS = 20, PRUNE_FRAMES = 200;
    private static final int SIDES = UmbilicalCableGeometryR66.SIDES;
    private static final float[] COS = new float[SIDES + 1], SIN = new float[SIDES + 1];

    static
    {
        for (int k = 0; k <= SIDES; k++)
        {
            COS[k] = (float) Math.cos(k * Math.PI * 2 / SIDES);
            SIN[k] = (float) Math.sin(k * Math.PI * 2 / SIDES);
        }
    }

    /** One Unit's cable as the server last described it. */
    private static final class Cable
    {
        final UmbilicalTrailR66 trail = new UmbilicalTrailR66();
        final UmbilicalCableGeometryR66 shape = new UmbilicalCableGeometryR66();
        BlockPos socket;
        /** The server's path has arrived (until then the cable runs straight from the synchronized socket). */
        boolean known;
        /** The cable left the Unit; drawn again only once the server sends a new live path. */
        boolean dead;
        long built = Long.MIN_VALUE;
    }

    private static final class Dead
    {
        final UmbilicalCableGeometryR66 shape = new UmbilicalCableGeometryR66();
        long born;
        boolean cut;
        double cutX, cutY, cutZ;
        int seed;
        long sparked = Long.MIN_VALUE;
    }

    private static final Int2ObjectOpenHashMap<Cable> CABLES = new Int2ObjectOpenHashMap<>();
    private static final List<EvaUnit01Entity> UNITS = new ArrayList<>();
    private static final List<Dead> DEAD = new ArrayList<>();
    private static final ClientGround GROUND = new ClientGround();
    private static final int[] LIGHT = new int[UmbilicalCableGeometryR66.MAX_NODES];
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
    private static final Vector3f POSITION = new Vector3f(), NORMAL = new Vector3f();
    private static WeakReference<ClientLevel> lastLevel = new WeakReference<>(null);
    private static int frames;

    private EvaUmbilicalCableRenderer() {}

    // ----- what the server says -----

    public static void accept(ClientboundUmbilicalTrailR66 packet)
    {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        syncLevel(level);
        Cable cable = CABLES.get(packet.entity);
        if (cable == null)
        {
            cable = new Cable();
            CABLES.put(packet.entity, cable);
        }
        BlockPos socket = packet.socket;
        cable.trail.unpack(socket.getX() + .5, socket.getY(), socket.getZ() + .5, packet.points);
        cable.socket = socket;
        cable.known = true;
        if (packet.kind == ClientboundUmbilicalTrailR66.LIVE)
        {
            cable.dead = false;
            return;
        }
        if (cable.dead) return;
        cable.dead = true;
        GROUND.level = level;
        long now = level.getGameTime();
        // Keep the shape last drawn; a cable not drawn lately is laid out now from the final path.
        if (cable.built < now - 2 || cable.shape.count() < 2)
        {
            if (!(level.getEntity(packet.entity) instanceof EvaUnit01Entity unit)) return;
            prepare(unit, cable.shape, socket, 1);
            cable.shape.resetMotion();
            cable.shape.build(cable.trail, GROUND, now, 1);
        }
        Dead dead = new Dead();
        dead.shape.copyFrom(cable.shape);
        dead.cut = packet.cut != null;
        if (dead.cut)
        {
            dead.cutX = socket.getX() + .5 + packet.cut[0] / 2.0;
            dead.cutY = socket.getY() + packet.cut[1] / 2.0;
            dead.cutZ = socket.getZ() + .5 + packet.cut[2] / 2.0;
        }
        dead.shape.kill(dead.cut ? dead.cutX : Double.NaN, dead.cutY, dead.cutZ, GROUND);
        dead.born = now;
        dead.seed = packet.entity * 0x9E3779B1 ^ (int) now;
        if (DEAD.size() >= MAX_DEAD) DEAD.remove(0);
        DEAD.add(dead);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event)
    {
        if (event.getLevel() instanceof ClientLevel level && event.getEntity() instanceof EvaUnit01Entity unit)
        {
            syncLevel(level);
            if (!UNITS.contains(unit)) UNITS.add(unit);
        }
    }

    private static void syncLevel(ClientLevel level)
    {
        if (lastLevel.get() == level) return;
        lastLevel = new WeakReference<>(level);
        CABLES.clear();
        UNITS.clear();
        DEAD.clear();
    }

    // ----- each frame -----

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event)
    {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ShaderShadowPassR44.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        syncLevel(level);
        if (UNITS.isEmpty() && DEAD.isEmpty()) return;
        GROUND.level = level;
        if (++frames % PRUNE_FRAMES == 0) CABLES.int2ObjectEntrySet().removeIf(entry -> level.getEntity(entry.getIntKey()) == null);

        Vec3 camera = event.getCamera().getPosition();
        Frustum frustum = event.getFrustum();
        float partial = event.getPartialTick();
        long now = level.getGameTime();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType solidType = RenderType.entitySolid(TEXTURE);
        VertexConsumer solid = null;

        for (int i = UNITS.size() - 1; i >= 0; i--)
        {
            EvaUnit01Entity unit = UNITS.get(i);
            if (unit.isRemoved() || unit.level() != level)
            {
                UNITS.remove(i);
                continue;
            }
            UmbilicalCableGeometryR66 shape = shape(unit, level, camera, now, partial);
            if (shape == null || !visible(shape, frustum)) continue;
            if (solid == null) solid = buffers.getBuffer(solidType);
            emit(solid, pose, shape, camera, level, 1);
        }

        boolean fading = false;
        for (int i = DEAD.size() - 1; i >= 0; i--)
        {
            Dead dead = DEAD.get(i);
            float age = now - dead.born + partial;
            if (age >= DEAD_TICKS + FADE_TICKS || age < -1)
            {
                DEAD.remove(i);
                continue;
            }
            if (dead.cut && now != dead.sparked && now - dead.born < ARC_TICKS) spark(level, dead, now);
            dead.shape.fall(age);
            if (age >= DEAD_TICKS)
            {
                fading = true;
                continue;
            }
            if (!near(dead.shape, camera) || !visible(dead.shape, frustum)) continue;
            if (solid == null) solid = buffers.getBuffer(solidType);
            emit(solid, pose, dead.shape, camera, level, 1);
        }
        if (solid != null) buffers.endBatch(solidType);
        if (!fading) return;
        RenderType fadingType = RenderType.entityTranslucent(TEXTURE);
        VertexConsumer translucent = buffers.getBuffer(fadingType);
        for (Dead dead : DEAD)
        {
            float age = now - dead.born + partial;
            if (age < DEAD_TICKS || !near(dead.shape, camera) || !visible(dead.shape, frustum)) continue;
            emit(translucent, pose, dead.shape, camera, level, Math.max(0, 1 - (age - DEAD_TICKS) / FADE_TICKS));
        }
        buffers.endBatch(fadingType);
    }

    /** The Unit's cable shaped for this frame: its umbilical, or the carrier rack's lead; null for neither or too far. */
    private static UmbilicalCableGeometryR66 shape(EvaUnit01Entity unit, ClientLevel level, Vec3 camera, long now, float partial)
    {
        boolean rack = unit.isCarrierPowerConnected();
        if (!rack && unit.umbilicalStateR66() != UmbilicalRulesR66.CONNECTED) return null;
        Cable cable = CABLES.get(unit.getId());
        if (cable == null)
        {
            cable = new Cable();
            CABLES.put(unit.getId(), cable);
        }
        if (rack)
        {
            Vec3 reel = TripoMachineryR48.carrierPowerAnchor(unit, partial);
            if (reel == null || unit.position().distanceToSqr(camera) > CULL_DISTANCE * CULL_DISTANCE) return null;
            plug(unit, cable.shape, partial);
            cable.shape.buildRack(reel.x, reel.y, reel.z);
            return cable.shape;
        }
        if (cable.dead) return null;
        BlockPos socket = cable.known ? cable.socket : unit.getUmbilicalAnchor();
        if (socket == null) return null;
        if (!cable.known && !socket.equals(cable.socket))
        {
            // Until the path arrives the cable runs from the socket's foot to the Unit.
            cable.socket = socket;
            cable.trail.reset(socket.getX() + .5, socket.getY(), socket.getZ() + .5);
        }
        double plugY = unit.getY() + unit.getBbHeight() * .8;
        if (camera.distanceToSqr(unit.getX(), plugY, unit.getZ()) > CULL_DISTANCE * CULL_DISTANCE
                && camera.distanceToSqr(socket.getX() + .5, socket.getY(), socket.getZ() + .5) > CULL_DISTANCE * CULL_DISTANCE)
        {
            cable.shape.resetMotion();
            return null;
        }
        prepare(unit, cable.shape, socket, partial);
        cable.shape.build(cable.trail, GROUND, now, partial);
        cable.built = now;
        return cable.shape;
    }

    private static void plug(EvaUnit01Entity unit, UmbilicalCableGeometryR66 shape, float partial)
    {
        var frame = EvaPowerAttachmentR25.frame(unit, partial);
        boolean supplied = EvaPowerPortsR48.usesSuppliedMesh(unit);
        Vec3 tail = frame.socket(), direction = supplied ? frame.cableDirection() : frame.rear(), mount = frame.mount();
        shape.plug(tail.x, tail.y, tail.z, direction.x, direction.y, direction.z).collar(!supplied, mount.x, mount.y, mount.z);
    }

    /** Sets the plug, the Unit and the socket's outlet on the shape. */
    private static void prepare(EvaUnit01Entity unit, UmbilicalCableGeometryR66 shape, BlockPos socket, float partial)
    {
        plug(unit, shape, partial);
        Vec3 at = unit.getPosition(partial), rear = unit.getRearDirection();
        double offset = unit.powerSocketRearOffset();
        double gx = at.x + rear.x * offset, gz = at.z + rear.z * offset;
        double top = GROUND.top((int) Math.floor(gx), (int) Math.floor(gz));
        // As the server measures it: the ground under the plug, or the Unit's feet where the column is covered.
        double gy = Double.isNaN(top) ? at.y : Math.min(at.y, top);
        shape.body(gx, gy, gz, rear.x, rear.z, at.x, at.z, unit.getBbWidth() * .5)
                .outlet(socket.getX() + .5, socket.getY() + OUTLET_HEIGHT, socket.getZ() + .5);
    }

    private static boolean near(UmbilicalCableGeometryR66 shape, Vec3 camera)
    {
        int last = shape.count - 1;
        double far = CULL_DISTANCE * CULL_DISTANCE;
        return last >= 0 && (camera.distanceToSqr(shape.x[0], shape.y[0], shape.z[0]) <= far
                || camera.distanceToSqr(shape.x[last], shape.y[last], shape.z[last]) <= far);
    }

    private static boolean visible(UmbilicalCableGeometryR66 shape, Frustum frustum)
    {
        if (shape.count < 2) return false;
        if (frustum == null) return true;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < shape.count; i++)
        {
            minX = Math.min(minX, shape.x[i]); maxX = Math.max(maxX, shape.x[i]);
            minY = Math.min(minY, shape.y[i]); maxY = Math.max(maxY, shape.y[i]);
            minZ = Math.min(minZ, shape.z[i]); maxZ = Math.max(maxZ, shape.z[i]);
        }
        return frustum.isVisible(new AABB(minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1));
    }

    // ----- the tube -----

    private static void emit(VertexConsumer out, PoseStack.Pose pose, UmbilicalCableGeometryR66 g, Vec3 camera,
            ClientLevel level, float alpha)
    {
        int n = g.count;
        for (int i = 0; i < n; i++)
            LIGHT[i] = LevelRenderer.getLightColor(level, AT.set(Math.floor(g.x[i]), Math.floor(g.y[i]), Math.floor(g.z[i])));
        Matrix4f matrix = pose.pose();
        Matrix3f normal = pose.normal();
        double cx = camera.x, cy = camera.y, cz = camera.z;
        for (int i = 0; i + 1 < n; i++)
        {
            if (i == g.gap) continue;
            float v0 = (float) (g.along[i] / UmbilicalCableGeometryR66.RIB), v1 = (float) (g.along[i + 1] / UmbilicalCableGeometryR66.RIB);
            for (int k = 0; k < SIDES; k++)
            {
                float u0 = k / (float) SIDES, u1 = (k + 1) / (float) SIDES;
                ring(out, matrix, normal, g, i, k, cx, cy, cz, u0, v0, alpha);
                ring(out, matrix, normal, g, i, k + 1, cx, cy, cz, u1, v0, alpha);
                ring(out, matrix, normal, g, i + 1, k + 1, cx, cy, cz, u1, v1, alpha);
                ring(out, matrix, normal, g, i + 1, k, cx, cy, cz, u0, v1, alpha);
            }
        }
        if (g.capStart) cap(out, matrix, normal, g, 0, false, cx, cy, cz, alpha);
        if (g.capEnd) cap(out, matrix, normal, g, n - 1, true, cx, cy, cz, alpha);
        if (g.gap >= 0)
        {
            cap(out, matrix, normal, g, g.gap, true, cx, cy, cz, alpha);
            cap(out, matrix, normal, g, g.gap + 1, false, cx, cy, cz, alpha);
        }
    }

    private static void ring(VertexConsumer out, Matrix4f matrix, Matrix3f normal, UmbilicalCableGeometryR66 g, int i, int k,
            double cx, double cy, double cz, float u, float v, float alpha)
    {
        float c = COS[k], s = SIN[k];
        double ox = c * g.nx[i] + s * g.bx[i], oy = c * g.ny[i] + s * g.by[i], oz = c * g.nz[i] + s * g.bz[i];
        double r = g.radius[i];
        vertex(out, matrix, normal, (float) (g.x[i] + ox * r - cx), (float) (g.y[i] + oy * r - cy), (float) (g.z[i] + oz * r - cz),
                (float) ox, (float) oy, (float) oz, u, v, LIGHT[i], alpha);
    }

    /** An octagon of three quads closing the tube at node {@code i}, facing along the cable or back against it. */
    private static void cap(VertexConsumer out, Matrix4f matrix, Matrix3f normal, UmbilicalCableGeometryR66 g, int i, boolean forward,
            double cx, double cy, double cz, float alpha)
    {
        float v = (float) (g.along[i] / UmbilicalCableGeometryR66.RIB);
        capQuad(out, matrix, normal, g, i, forward, 0, 1, 2, 3, cx, cy, cz, v, alpha);
        capQuad(out, matrix, normal, g, i, forward, 0, 3, 4, 7, cx, cy, cz, v, alpha);
        capQuad(out, matrix, normal, g, i, forward, 4, 5, 6, 7, cx, cy, cz, v, alpha);
    }

    private static void capQuad(VertexConsumer out, Matrix4f matrix, Matrix3f normal, UmbilicalCableGeometryR66 g, int i, boolean forward,
            int a, int b, int c, int d, double cx, double cy, double cz, float v, float alpha)
    {
        if (forward)
        {
            capVertex(out, matrix, normal, g, i, a, 1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, b, 1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, c, 1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, d, 1, cx, cy, cz, v, alpha);
        }
        else
        {
            capVertex(out, matrix, normal, g, i, d, -1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, c, -1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, b, -1, cx, cy, cz, v, alpha);
            capVertex(out, matrix, normal, g, i, a, -1, cx, cy, cz, v, alpha);
        }
    }

    private static void capVertex(VertexConsumer out, Matrix4f matrix, Matrix3f normal, UmbilicalCableGeometryR66 g, int i, int k,
            float facing, double cx, double cy, double cz, float v, float alpha)
    {
        float c = COS[k], s = SIN[k];
        double r = g.radius[i];
        double ox = (c * g.nx[i] + s * g.bx[i]) * r, oy = (c * g.ny[i] + s * g.by[i]) * r, oz = (c * g.nz[i] + s * g.bz[i]) * r;
        vertex(out, matrix, normal, (float) (g.x[i] + ox - cx), (float) (g.y[i] + oy - cy), (float) (g.z[i] + oz - cz),
                (float) g.tx[i] * facing, (float) g.ty[i] * facing, (float) g.tz[i] * facing, .5F, v, LIGHT[i], alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Matrix3f normal, float x, float y, float z,
            float nx, float ny, float nz, float u, float v, int light, float alpha)
    {
        matrix.transformPosition(x, y, z, POSITION);
        normal.transform(nx, ny, nz, NORMAL);
        out.vertex(POSITION.x, POSITION.y, POSITION.z, 1, 1, 1, alpha, u, v, OverlayTexture.NO_OVERLAY, light,
                NORMAL.x, NORMAL.y, NORMAL.z);
    }

    // ----- where a cut cable parted -----

    /** Sparks at both cut ends and a short arc jumping between them, once a tick for the first second. */
    private static void spark(ClientLevel level, Dead dead, long now)
    {
        dead.sparked = now;
        var g = dead.shape;
        int end = g.cutNode();
        double ax = dead.cutX, ay = dead.cutY, az = dead.cutZ, bx = ax, by = ay, bz = az;
        if (g.gap >= 0)
        {
            ax = g.x[g.gap]; ay = g.y[g.gap]; az = g.z[g.gap];
            bx = g.x[g.gap + 1]; by = g.y[g.gap + 1]; bz = g.z[g.gap + 1];
        }
        else if (end >= 0 && end < g.count)
        {
            ax = g.x[end]; ay = g.y[end]; az = g.z[end];
        }
        int age = (int) (now - dead.born);
        // The arc loops up from one end and down to the other (or back to the same end), re-struck every two ticks.
        int strike = dead.seed + age / 2 * 0x2545F491;
        double rise = 1.2 + (age % 2) * .4;
        for (int j = 0; j <= 6; j++)
        {
            double t = j / 6.0;
            double jx = noise(strike, j * 3) * .35, jy = noise(strike, j * 3 + 1) * .35, jz = noise(strike, j * 3 + 2) * .35;
            double px = ax + (bx - ax) * t + jx, py = ay + (by - ay) * t + Math.sin(Math.PI * t) * rise + jy, pz = az + (bz - az) * t + jz;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, px, py, pz, 0, 0, 0);
        }
        if (age % 3 == 0)
        {
            for (int j = 0; j < 3; j++)
            {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, ax, ay, az, noise(strike, 40 + j) * .25, .12 + Math.abs(noise(strike, 50 + j)) * .2, noise(strike, 60 + j) * .25);
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, bx, by, bz, noise(strike, 70 + j) * .25, .12 + Math.abs(noise(strike, 80 + j)) * .2, noise(strike, 90 + j) * .25);
            }
        }
    }

    /** A repeatable value in [-1, 1] for a seed and an index. */
    private static double noise(int seed, int index)
    {
        int h = seed ^ (index * 0x27D4EB2F);
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 32767.5 - 1;
    }

    // ----- the ground, as the client knows it -----

    /**
     * The server's cable ground (motion-blocking blocks, not leaves) from what the client has: the client is sent the
     * motion-blocking heightmap only, so a column topped with leaves is followed down through them. Unknown (NaN) in
     * chunks the client does not have.
     */
    private static final class ClientGround implements UmbilicalTrailR66.Ground
    {
        private static final int LEAF_DEPTH = 32;
        ClientLevel level;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

        @Override
        public double top(int x, int z)
        {
            ClientLevel level = this.level;
            if (level == null || !level.hasChunk(x >> 4, z >> 4)) return Double.NaN;
            LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1, bottom = level.getMinBuildHeight();
            for (int depth = 0; depth < LEAF_DEPTH && top > bottom; depth++)
            {
                BlockState state = chunk.getBlockState(at.set(x, top - 1, z));
                if ((state.blocksMotion() || !state.getFluidState().isEmpty()) && !(state.getBlock() instanceof LeavesBlock)) return top;
                top--;
            }
            return Double.NaN;
        }
    }
}
