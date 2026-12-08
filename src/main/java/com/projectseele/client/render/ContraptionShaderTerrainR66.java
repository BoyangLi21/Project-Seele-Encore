package com.projectseele.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.projectseele.ProjectSeele;
import com.projectseele.client.CityBodiesR66;
import com.projectseele.config.SeeleConfig;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * A moving Create contraption under a shader pack, drawn as the pack's terrain instead of Create's fallback.
 *
 * <p>Flywheel has no backend while a pack is in use, so Create draws the contraption's blocks into the entity buffers.
 * Oculus shades every one of those draws with its moving-block program (gbuffers_block: alpha test, no smooth light,
 * no block ids) and flushes them before its deferred passes, so a sinking tower's glass is opaque, its walls lose their
 * materials, and Create's level light (sampled where the tower no longer stands) is daylight everywhere.
 *
 * <p>Here the contraption's blocks are meshed once on a worker, exactly as the chunk builder meshes them: the pack's
 * block id and block-local position on each quad (Oculus fills mid-block, tangent and normal), smooth light from a
 * light field flooded through the contraption's own blocks, the pack's directional-shade setting. The opaque layers
 * are drawn after entities, before the pack's deferred passes, with the program the pack gives solid/cutout terrain;
 * translucent and tripwire after the translucent terrain with the pack's water program. Create is told the structure
 * is drawn elsewhere for that frame only when a current mesh was drawn; until then (and in the shadow pass) it draws
 * its own fallback as before.
 */
@Mod.EventBusSubscriber(modid = "projectseele", value = Dist.CLIENT)
public final class ContraptionShaderTerrainR66
{
    /** Contraptions not rendered for this many frames give their meshes back. */
    private static final int IDLE_FRAMES = 600;
    private static final int UPLOADS_PER_FRAME = 2;
    private static final int SNAPSHOTS_PER_FRAME = 2;
    /** Padded light box cells; a larger contraption keeps Create's own fallback. */
    private static final long MAX_LIGHT_CELLS = 4_000_000L;
    private static final int FAILURES_BEFORE_OFF = 3;
    private static final int SAMPLE = 64;
    /** A new travelling tower waits this long for its mesh; its blocks still stand (CityCreateDistrictR45 AHEAD_TICKS). */
    private static final long TOWER_WAIT_NANOS = 2_000_000_000L;
    private static final List<RenderType> LAYERS = RenderType.chunkBufferLayers();
    /** Solid, cutout-mipped and cutout come before the pack's deferred passes; translucent and tripwire after. */
    private static final int OPAQUE_LAYERS = 3;

    private static final Map<Object, Entry> ENTRIES = new IdentityHashMap<>();
    private static final List<Draw> DRAWS = new ArrayList<>();
    private static final ConcurrentLinkedQueue<Job> FINISHED = new ConcurrentLinkedQueue<>();
    private static final ThreadLocal<BufferBuilder> WORKER_BUFFER = ThreadLocal.withInitial(() -> new BufferBuilder(1 << 20));
    private static final Matrix4f capturedPose = new Matrix4f();
    private static Entity capturedEntity;
    private static ExecutorService workers;
    // One shared upload builder: a new native builder per upload is never freed in 1.20.1.
    private static BufferBuilder uploadBuffer;
    private static long frame;
    private static int generation;
    private static boolean opaqueDrawn;
    private static boolean off;
    private static boolean loggedMesh;
    private static boolean loggedDraw;
    private static boolean loggedLarge;
    private static int failures;
    private static int snapshotsThisFrame;

    private ContraptionShaderTerrainR66() {}

    /** Called at the head of Create's contraption render: the entity and the pose Create is about to draw with. */
    public static void capture(Entity entity, PoseStack pose)
    {
        if (!RenderSystem.isOnRenderThread()) return;
        capturedEntity = entity;
        capturedPose.set(pose.last().pose());
    }

    /**
     * Replaces Create's {@code VisualizationManager.supportsVisualization(level)}: true when Flywheel draws the
     * structure (no pack) or when this frame's structure is drawn here.
     */
    public static boolean structureDrawnElsewhere(LevelAccessor level)
    {
        if (Flywheel.supports(level)) return true;
        Entity entity = capturedEntity;
        capturedEntity = null;
        if (entity == null || off) return false;
        try
        {
            return takeOver(entity);
        }
        catch (Throwable error)
        {
            fail("drawing a moving contraption as terrain", error);
            return false;
        }
    }

    private static boolean takeOver(Entity entity) throws Throwable
    {
        if (!SeeleConfig.MOVING_CONTRAPTION_SHADER_TERRAIN.get() || !ShaderShadowPassR44.enabled()
                || !RenderSystem.isOnRenderThread() || !Iris.READY || !Create.ready())
            return false;
        Object contraption = Create.CONTRAPTION.invoke(entity);
        if (ShaderShadowPassR44.active())
        {
            Entry shadow = contraption == null ? null : ENTRIES.get(contraption);
            return shadow != null && shadow.blocks.stand();
        }
        // Train carriages hide and show blocks per portal; they keep Create's own path.
        if (contraption == null || contraption.getClass().getName().contains("Carriage")) return false;
        Object client = Create.CLIENT.invoke(contraption);
        int version = (int) Create.VERSION.invoke(client);
        Object ids = Iris.ids();
        boolean extended = Iris.extended();
        Object models = Minecraft.getInstance().getModelManager().getMissingModel();
        Entry entry = ENTRIES.computeIfAbsent(contraption, ignored -> new Entry(entity));
        entry.seen = frame;
        if (entry.sample != null) entry.blocks.look(entity.level().getGameTime(), entity.tickCount, () -> entry.blocksStand(entity));
        if (entry.failed) return entry.blocks.stand();
        if (!entry.current(version, ids, extended, models))
        {
            // The whole city starts at once; spread the render-thread snapshots over frames.
            if (entry.job == null && snapshotsThisFrame < SNAPSHOTS_PER_FRAME)
            {
                snapshotsThisFrame++;
                schedule(entry, contraption, client, version, ids, extended, models, entity);
            }
            // Create's fallback builds a whole tower on this thread, and the city comes a tower a tick.
            if (entry.blocks.stand()) return true;
            return !entry.built && entity.tickCount < 60 && System.nanoTime() - entry.born < TOWER_WAIT_NANOS
                    && CityBodiesR66.movingTower(entity);
        }
        if (entry.blocks.stand()) return true;
        // Stage events that never come would leave Create's structure undrawn; give it back instead.
        if (DRAWS.size() > ENTRIES.size() * 2 + 64)
        {
            fail("render stage events not arriving", new IllegalStateException(DRAWS.size() + " draws pending"));
            DRAWS.clear();
            return false;
        }
        PoseStack model = (PoseStack) Create.MODEL.invoke(Create.MATRICES.invoke(client));
        DRAWS.add(new Draw(entry, new Matrix4f(capturedPose).mul(model.last().pose())));
        if (!loggedDraw)
        {
            loggedDraw = true;
            ProjectSeele.LOGGER.info("R66 moving contraption drawn as shader terrain: {} layers, {} quads",
                    entry.layerCount(), entry.quads);
        }
        return true;
    }

    private static void schedule(Entry entry, Object contraption, Object client, int version, Object ids, boolean extended,
                                 Object models, Entity entity) throws Throwable
    {
        Object rendered = Create.BLOCKS.invoke(client);
        @SuppressWarnings("unchecked")
        var lookup = (Function<BlockPos, BlockState>) Create.LOOKUP.invoke(rendered);
        @SuppressWarnings("unchecked")
        var positions = (Iterable<BlockPos>) Create.POSITIONS.invoke(rendered);
        var at = new it.unimi.dsi.fastutil.longs.LongArrayList();
        var states = new ArrayList<BlockState>();
        var data = new ArrayList<ModelData>();
        for (BlockPos pos : positions)
        {
            BlockState state = lookup.apply(pos);
            if (state == null || state.isAir()) continue;
            at.add(pos.asLong());
            states.add(state);
            data.add((ModelData) Create.MODEL_DATA.invoke(client, pos));
        }
        BlockPos anchor = (BlockPos) Create.ANCHOR.invoke(contraption);
        var level = (ClientLevel) entity.level();
        @SuppressWarnings("unchecked")
        var job = new Job(entry, contraption, generation, version, ids, extended, models, at.toLongArray(),
                states.toArray(new BlockState[0]), data.toArray(new ModelData[0]), anchor == null ? BlockPos.ZERO : anchor,
                level, (Object2IntMap<BlockState>) ids, Iris.noDirectionalShade());
        entry.job = job;
        if (entry.sample == null && CityBodiesR66.movingTower(entity)) entry.sample(job.at, job.states);
        workers().execute(job);
    }

    private static ExecutorService workers()
    {
        if (workers == null)
        {
            workers = Executors.newFixedThreadPool(Math.max(2, Math.min(5, Runtime.getRuntime().availableProcessors() / 4)), task ->
            {
                Thread thread = new Thread(task, "SEELE contraption terrain");
                thread.setDaemon(true);
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            });
        }
        return workers;
    }

    @SubscribeEvent
    public static void renderLevel(RenderLevelStageEvent event)
    {
        var stage = event.getStage();
        boolean opaque = stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (!opaque && stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (ShaderShadowPassR44.active()) return;
        try
        {
            if (opaque)
            {
                if (!DRAWS.isEmpty()) draw(0, OPAQUE_LAYERS);
                opaqueDrawn = true;
                return;
            }
            if (!DRAWS.isEmpty())
            {
                if (!opaqueDrawn) draw(0, OPAQUE_LAYERS);
                draw(OPAQUE_LAYERS, LAYERS.size());
            }
        }
        catch (Throwable error)
        {
            fail("drawing contraption terrain", error);
        }
        finally
        {
            if (!opaque) endFrame();
        }
    }

    private static void endFrame()
    {
        DRAWS.clear();
        opaqueDrawn = false;
        snapshotsThisFrame = 0;
        frame++;
        try
        {
            upload();
        }
        catch (Throwable error)
        {
            fail("uploading contraption terrain", error);
        }
        sweep(false);
    }

    private static void draw(int from, int to)
    {
        BufferUploader.reset();
        try
        {
            for (int layer = from; layer < to; layer++)
            {
                boolean any = false;
                for (Draw draw : DRAWS) any |= draw.entry.buffers[layer] != null;
                if (!any) continue;
                RenderType type = LAYERS.get(layer);
                type.setupRenderState();
                try
                {
                    ShaderInstance shader = RenderSystem.getShader();
                    if (!packProgram(shader))
                    {
                        // Oculus only hands out its programs while the main target is bound.
                        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
                        type.setupRenderState();
                        shader = RenderSystem.getShader();
                    }
                    if (!packProgram(shader))
                    {
                        fail("no shader pack program for " + type, new IllegalStateException(String.valueOf(shader)));
                        return;
                    }
                    // Terrain programs add the chunk offset; nothing has set it for this draw.
                    if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0F, 0F, 0F);
                    Matrix4f view = RenderSystem.getModelViewMatrix();
                    Matrix4f projection = RenderSystem.getProjectionMatrix();
                    for (Draw draw : DRAWS)
                    {
                        VertexBuffer buffer = draw.entry.buffers[layer];
                        if (buffer == null || buffer.isInvalid()) continue;
                        if (!shader.getVertexFormat().equals(buffer.getFormat()))
                        {
                            // A rebuild would give the same format; this contraption goes back to Create.
                            draw.entry.failed = true;
                            fail("matching the pack's vertex format for " + type,
                                    new IllegalStateException(buffer.getFormat() + " vs " + shader.getVertexFormat()));
                            continue;
                        }
                        buffer.bind();
                        buffer.drawWithShader(new Matrix4f(view).mul(draw.pose), projection, shader);
                    }
                }
                finally
                {
                    VertexBuffer.unbind();
                    type.clearRenderState();
                }
            }
        }
        finally
        {
            BufferUploader.reset();
        }
    }

    private static boolean packProgram(ShaderInstance shader)
    {
        return shader != null && shader.getClass().getName().startsWith("net.irisshaders.");
    }

    private static void upload()
    {
        int budget = UPLOADS_PER_FRAME;
        Job job;
        while (budget > 0 && (job = FINISHED.poll()) != null)
        {
            Entry entry = job.entry;
            boolean live = job.generation == generation && ENTRIES.get(job.contraption) == entry && entry.job == job;
            if (!live)
            {
                job.free();
                continue;
            }
            entry.job = null;
            if (job.error != null)
            {
                entry.failed = true;
                job.free();
                fail("meshing a moving contraption", job.error);
                continue;
            }
            if (job.tooLarge)
            {
                entry.failed = true;
                if (!loggedLarge)
                {
                    loggedLarge = true;
                    ProjectSeele.LOGGER.info("R66 contraption terrain: a contraption of {} light cells keeps Create's fallback", job.cells);
                }
                continue;
            }
            entry.close();
            var builder = uploadBuffer();
            for (int layer = 0; layer < job.layers.length; layer++)
            {
                Layer data = job.layers[layer];
                if (data == null) continue;
                builder.begin(VertexFormat.Mode.QUADS, data.format);
                builder.putBulkData(data.bytes);
                var vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                vertexBuffer.bind();
                vertexBuffer.upload(builder.end());
                VertexBuffer.unbind();
                entry.buffers[layer] = vertexBuffer;
            }
            BufferUploader.reset();
            job.free();
            entry.version = job.version;
            entry.ids = job.ids;
            entry.extended = job.extended;
            entry.models = job.models;
            entry.quads = job.quads;
            entry.built = true;
            budget--;
            if (!loggedMesh)
            {
                loggedMesh = true;
                ProjectSeele.LOGGER.info("R66 contraption terrain mesh: {} blocks, {} quads ({} with a pack block id), {} light cells, stride {}, built in {} ms",
                        job.at.length, job.quads, job.taggedQuads, job.cells, job.stride, job.nanos / 1_000_000L);
            }
        }
    }

    private static BufferBuilder uploadBuffer()
    {
        if (uploadBuffer == null) uploadBuffer = new BufferBuilder(1 << 20);
        return uploadBuffer;
    }

    private static void sweep(boolean all)
    {
        var iterator = ENTRIES.values().iterator();
        while (iterator.hasNext())
        {
            Entry entry = iterator.next();
            Entity entity = entry.entity.get();
            if (all || entity == null || entity.isRemoved() || frame - entry.seen > IDLE_FRAMES)
            {
                entry.close();
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void levelUnload(LevelEvent.Unload event)
    {
        if (!event.getLevel().isClientSide() || !RenderSystem.isOnRenderThread()) return;
        generation++;
        DRAWS.clear();
        sweep(true);
        Job job;
        while ((job = FINISHED.poll()) != null) job.free();
    }

    private static void fail(String what, Throwable error)
    {
        failures++;
        ProjectSeele.LOGGER.warn("R66 contraption terrain: {} failed ({}); Create's own fallback draws it", what, error.toString());
        if (failures >= FAILURES_BEFORE_OFF && !off)
        {
            off = true;
            ProjectSeele.LOGGER.warn("R66 contraption terrain off for this session after {} failures", failures);
        }
    }

    private record Draw(Entry entry, Matrix4f pose) {}

    private static final class Entry
    {
        final WeakReference<Entity> entity;
        final VertexBuffer[] buffers = new VertexBuffer[LAYERS.size()];
        int version = Integer.MIN_VALUE;
        Object ids, models;
        boolean extended, failed, built;
        final long born = System.nanoTime();
        long seen;
        int quads;
        Job job;
        /** A travelling tower's own blocks, some of them: while they stand in the world nothing is drawn over them. */
        long[] sample;
        BlockState[] sampleStates;
        final StandingBlocks blocks = new StandingBlocks();

        Entry(Entity entity) { this.entity = new WeakReference<>(entity); }

        boolean current(int version, Object ids, boolean extended, Object models)
        {
            return built && this.version == version && this.ids == ids && this.extended == extended && this.models == models;
        }

        void sample(long[] at, BlockState[] states)
        {
            int count = Math.min(SAMPLE, at.length);
            sample = new long[count];
            sampleStates = new BlockState[count];
            for (int i = 0; i < count; i++)
            {
                int k = count == 1 ? 0 : (int) ((long) i * (at.length - 1) / (count - 1));
                sample[i] = at[k];
                sampleStates[i] = states[k];
            }
        }

        /** The entity rests on the block grid and every sampled block of it is in the world, at its own place. */
        boolean blocksStand(Entity entity)
        {
            long y = Math.round(entity.getY());
            if (sample.length == 0 || entity.getY() != entity.yo || Math.abs(entity.getY() - y) > 1e-3) return false;
            int x = entity.getBlockX(), z = entity.getBlockZ();
            var at = new BlockPos.MutableBlockPos();
            for (int i = 0; i < sample.length; i++)
            {
                at.set(x + BlockPos.getX(sample[i]), (int) y + BlockPos.getY(sample[i]), z + BlockPos.getZ(sample[i]));
                if (!entity.level().getBlockState(at).is(sampleStates[i].getBlock())) return false;
            }
            return true;
        }

        int layerCount()
        {
            int count = 0;
            for (VertexBuffer buffer : buffers) if (buffer != null) count++;
            return count;
        }

        void close()
        {
            for (int i = 0; i < buffers.length; i++)
            {
                if (buffers[i] != null) buffers[i].close();
                buffers[i] = null;
            }
            built = false;
        }
    }

    private record Layer(ByteBuffer bytes, VertexFormat format, int vertices) {}

    /** Snapshot taken on the render thread; meshed on a worker. */
    private static final class Job implements Runnable
    {
        final Entry entry;
        final Object contraption, ids, models;
        final int generation, version;
        final boolean extended, flatShade;
        final long[] at;
        final BlockState[] states;
        final ModelData[] data;
        final BlockPos anchor;
        final ClientLevel level;
        final Object2IntMap<BlockState> blockIds;
        final Layer[] layers = new Layer[LAYERS.size()];
        volatile Throwable error;
        volatile boolean tooLarge;
        long cells, nanos;
        int quads, taggedQuads, stride;

        Job(Entry entry, Object contraption, int generation, int version, Object ids, boolean extended, Object models,
            long[] at, BlockState[] states, ModelData[] data, BlockPos anchor, ClientLevel level,
            Object2IntMap<BlockState> blockIds, boolean flatShade)
        {
            this.entry = entry; this.contraption = contraption; this.generation = generation; this.version = version;
            this.ids = ids; this.extended = extended; this.models = models; this.at = at; this.states = states;
            this.data = data; this.anchor = anchor; this.level = level; this.blockIds = blockIds; this.flatShade = flatShade;
        }

        @Override
        public void run()
        {
            long start = System.nanoTime();
            BufferBuilder builder = WORKER_BUFFER.get();
            try
            {
                var view = LitView.of(this);
                if (view == null)
                {
                    tooLarge = true;
                    return;
                }
                cells = view.cells();
                mesh(view, builder);
                nanos = System.nanoTime() - start;
            }
            catch (Throwable failure)
            {
                error = failure;
                free();
                // A builder left mid-batch cannot begin again; this worker takes a new one.
                if (builder.building()) WORKER_BUFFER.remove();
            }
            finally
            {
                FINISHED.add(this);
            }
        }

        private void mesh(LitView view, BufferBuilder builder)
        {
            BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
            ModelBlockRenderer renderer = dispatcher.getModelRenderer();
            var pose = new PoseStack();
            RandomSource random = RandomSource.create();
            var pos = new BlockPos.MutableBlockPos();
            var world = new BlockPos.MutableBlockPos();
            BakedModel[] models = new BakedModel[at.length];
            ModelData[] modelData = new ModelData[at.length];
            for (int i = 0; i < at.length; i++)
            {
                if (states[i].getRenderShape() != RenderShape.MODEL) continue;
                pos.set(at[i]);
                models[i] = dispatcher.getBlockModel(states[i]);
                modelData[i] = models[i].getModelData(view, pos.immutable(), states[i], data[i] == null ? ModelData.EMPTY : data[i]);
            }
            ModelBlockRenderer.enableCaching();
            try
            {
                for (int layer = 0; layer < LAYERS.size(); layer++)
                {
                    RenderType type = LAYERS.get(layer);
                    builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                    for (int i = 0; i < at.length; i++)
                    {
                        BakedModel model = models[i];
                        if (model == null) continue;
                        BlockState state = states[i];
                        pos.set(at[i]);
                        // The world position the tower stood at: its random texture variants match the static tower.
                        long seed = state.getSeed(world.setWithOffset(anchor, pos));
                        random.setSeed(seed);
                        if (!model.getRenderTypes(state, random, modelData[i]).contains(type)) continue;
                        int id = blockIds == null || !blockIds.containsKey(state) ? -1 : blockIds.getInt(state);
                        boolean tagged = Iris.beginBlock(builder, id, pos.getX(), pos.getY(), pos.getZ());
                        pose.pushPose();
                        pose.translate(pos.getX(), pos.getY(), pos.getZ());
                        try
                        {
                            renderer.tesselateBlock(view, model, state, pos.immutable(), pose, builder, true, random, seed,
                                    OverlayTexture.NO_OVERLAY, modelData[i], type);
                        }
                        finally
                        {
                            pose.popPose();
                            if (tagged) Iris.endBlock(builder);
                        }
                    }
                    var rendered = builder.endOrDiscardIfEmpty();
                    if (rendered == null) continue;
                    try
                    {
                        var state = rendered.drawState();
                        ByteBuffer source = rendered.vertexBuffer();
                        ByteBuffer copy = MemoryUtil.memAlloc(source.remaining());
                        MemoryUtil.memCopy(source, copy);
                        layers[layer] = new Layer(copy, state.format(), state.vertexCount());
                        count(copy, state.format(), state.vertexCount());
                    }
                    finally
                    {
                        rendered.release();
                    }
                }
            }
            finally
            {
                ModelBlockRenderer.clearCache();
            }
        }

        /** Quads, and quads whose first vertex carries a pack block id (Oculus's GENERIC short pair after the normal). */
        private void count(ByteBuffer bytes, VertexFormat format, int vertices)
        {
            int size = format.getVertexSize();
            stride = size;
            quads += vertices / 4;
            int offset = 0, entity = -1;
            for (VertexFormatElement element : format.getElements())
            {
                if (element.getUsage() == VertexFormatElement.Usage.GENERIC && element.getType() == VertexFormatElement.Type.SHORT)
                {
                    entity = offset;
                    break;
                }
                offset += element.getByteSize();
            }
            if (entity < 0) return;
            for (int vertex = 0; vertex < vertices; vertex += 4)
                if (bytes.getShort(vertex * size + entity) >= 0) taggedQuads++;
        }

        void free()
        {
            for (int i = 0; i < layers.length; i++)
            {
                if (layers[i] != null) MemoryUtil.memFree(layers[i].bytes);
                layers[i] = null;
            }
        }
    }

    /**
     * The contraption's blocks at their contraption positions, with a light field flooded through them alone: sky 15
     * around and above the blocks, 15 straight down through clear blocks, then one less per step (more through
     * filtering blocks); block light from the contraption's own emitters. A tower inside is dark and lit by its
     * lamps, its outside in daylight, as the chunk builder would light it standing in open air.
     */
    private static final class LitView implements BlockAndTintGetter
    {
        private final Job job;
        private final int x0, y0, z0, sx, sy, sz;
        private final BlockState[] states;
        private final byte[] sky, block;
        private final BlockPos.MutableBlockPos tint = new BlockPos.MutableBlockPos();

        private LitView(Job job, int x0, int y0, int z0, int sx, int sy, int sz)
        {
            this.job = job;
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.sx = sx; this.sy = sy; this.sz = sz;
            int cells = sx * sy * sz;
            states = new BlockState[cells];
            sky = new byte[cells];
            block = new byte[cells];
        }

        static LitView of(Job job)
        {
            if (job.at.length == 0) return null;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (long packed : job.at)
            {
                int x = BlockPos.getX(packed), y = BlockPos.getY(packed), z = BlockPos.getZ(packed);
                minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
            }
            long sx = maxX - minX + 3L, sy = maxY - minY + 3L, sz = maxZ - minZ + 3L;
            job.cells = sx * sy * sz;
            if (job.cells > MAX_LIGHT_CELLS) return null;
            var view = new LitView(job, minX - 1, minY - 1, minZ - 1, (int) sx, (int) sy, (int) sz);
            for (int i = 0; i < job.at.length; i++)
            {
                long packed = job.at[i];
                view.states[view.index(BlockPos.getX(packed), BlockPos.getY(packed), BlockPos.getZ(packed))] = job.states[i];
            }
            view.light();
            return view;
        }

        long cells() { return (long) sx * sy * sz; }

        private int index(int x, int y, int z)
        {
            x -= x0; y -= y0; z -= z0;
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return -1;
            return (y * sz + z) * sx + x;
        }

        private void light()
        {
            int cells = states.length;
            byte[] opacity = new byte[cells];
            var pos = new BlockPos.MutableBlockPos();
            var skyQueue = new IntArrayFIFOQueue();
            var blockQueue = new IntArrayFIFOQueue();
            for (int i = 0; i < cells; i++)
            {
                BlockState state = states[i];
                if (state == null) continue;
                at(i, pos);
                opacity[i] = (byte) Math.max(0, Math.min(15, state.getLightBlock(this, pos)));
                int emission = state.getLightEmission(this, pos);
                if (emission > 0)
                {
                    block[i] = (byte) Math.min(15, emission);
                    blockQueue.enqueue(i);
                }
            }
            for (int z = 0; z < sz; z++)
                for (int x = 0; x < sx; x++)
                    for (int y = sy - 1; y >= 0; y--)
                    {
                        int i = (y * sz + z) * sx + x;
                        if (opacity[i] != 0) break;
                        sky[i] = 15;
                        skyQueue.enqueue(i);
                    }
            // The padding shell is open air on every side.
            for (int y = 0; y < sy; y++)
                for (int z = 0; z < sz; z++)
                    for (int x = 0; x < sx; x++)
                    {
                        if (x != 0 && y != 0 && z != 0 && x != sx - 1 && y != sy - 1 && z != sz - 1) continue;
                        int i = (y * sz + z) * sx + x;
                        if (sky[i] == 15) continue;
                        sky[i] = 15;
                        skyQueue.enqueue(i);
                    }
            flood(sky, opacity, skyQueue, true);
            flood(block, opacity, blockQueue, false);
        }

        private void flood(byte[] light, byte[] opacity, IntArrayFIFOQueue queue, boolean skylight)
        {
            int layer = sx * sz;
            while (!queue.isEmpty())
            {
                int i = queue.dequeueInt();
                int level = light[i];
                if (level <= 1) continue;
                int x = i % sx, z = (i / sx) % sz, y = i / layer;
                for (int face = 0; face < 6; face++)
                {
                    int n;
                    switch (face)
                    {
                        case 0 -> n = y > 0 ? i - layer : -1;
                        case 1 -> n = y < sy - 1 ? i + layer : -1;
                        case 2 -> n = z > 0 ? i - sx : -1;
                        case 3 -> n = z < sz - 1 ? i + sx : -1;
                        case 4 -> n = x > 0 ? i - 1 : -1;
                        default -> n = x < sx - 1 ? i + 1 : -1;
                    }
                    if (n < 0) continue;
                    int through = opacity[n];
                    if (through >= 15) continue;
                    int next = skylight && face == 0 && level == 15 && through == 0 ? 15 : level - Math.max(1, through);
                    if (next > light[n])
                    {
                        light[n] = (byte) next;
                        queue.enqueue(n);
                    }
                }
            }
        }

        private void at(int i, BlockPos.MutableBlockPos pos)
        {
            int layer = sx * sz;
            pos.set(x0 + i % sx, y0 + i / layer, z0 + (i / sx) % sz);
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos)
        {
            int i = index(pos.getX(), pos.getY(), pos.getZ());
            if (i < 0) return layer == LightLayer.SKY ? 15 : 0;
            return layer == LightLayer.SKY ? sky[i] : block[i];
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening)
        {
            return Math.max(getBrightness(LightLayer.SKY, pos) - darkening, getBrightness(LightLayer.BLOCK, pos));
        }

        @Override
        public boolean canSeeSky(BlockPos pos)
        {
            return getBrightness(LightLayer.SKY, pos) >= 15;
        }

        @Override
        public float getShade(Direction direction, boolean shade)
        {
            return job.flatShade ? 1F : job.level.getShade(direction, shade);
        }

        @Override
        public LevelLightEngine getLightEngine()
        {
            return job.level.getLightEngine();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver)
        {
            return job.level.getBlockTint(tint.setWithOffset(job.anchor, pos), resolver);
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos)
        {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos)
        {
            int i = index(pos.getX(), pos.getY(), pos.getZ());
            BlockState state = i < 0 ? null : states[i];
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override
        public FluidState getFluidState(BlockPos pos)
        {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight()
        {
            return 4096;
        }

        @Override
        public int getMinBuildHeight()
        {
            return -2048;
        }
    }

    /** Create's contraption API as 6.0.8 declares it; Create is only on the runtime classpath. */
    private static final class Create
    {
        static MethodHandle CONTRAPTION, CLIENT, ANCHOR, VERSION, MATRICES, MODEL, BLOCKS, LOOKUP, POSITIONS, MODEL_DATA;
        private static Boolean ready;

        static boolean ready()
        {
            if (ready == null)
            {
                try
                {
                    var lookup = MethodHandles.publicLookup();
                    Class<?> entity = Class.forName("com.simibubi.create.content.contraptions.AbstractContraptionEntity");
                    Class<?> contraption = Class.forName("com.simibubi.create.content.contraptions.Contraption");
                    Class<?> client = Class.forName("com.simibubi.create.content.contraptions.render.ClientContraption");
                    Class<?> matrices = Class.forName("com.simibubi.create.content.contraptions.render.ContraptionMatrices");
                    Class<?> blocks = Class.forName("com.simibubi.create.content.contraptions.render.ClientContraption$RenderedBlocks");
                    CONTRAPTION = lookup.findVirtual(entity, "getContraption", MethodType.methodType(contraption)).asType(MethodType.methodType(Object.class, Entity.class));
                    CLIENT = lookup.findVirtual(contraption, "getOrCreateClientContraptionLazy", MethodType.methodType(client));
                    ANCHOR = lookup.findGetter(contraption, "anchor", BlockPos.class);
                    VERSION = lookup.findVirtual(client, "structureVersion", MethodType.methodType(int.class));
                    MATRICES = lookup.findVirtual(client, "getMatrices", MethodType.methodType(matrices));
                    MODEL = lookup.findVirtual(matrices, "getModel", MethodType.methodType(PoseStack.class));
                    BLOCKS = lookup.findVirtual(client, "getRenderedBlocks", MethodType.methodType(blocks));
                    LOOKUP = lookup.findVirtual(blocks, "lookup", MethodType.methodType(Function.class));
                    POSITIONS = lookup.findVirtual(blocks, "positions", MethodType.methodType(Iterable.class));
                    MODEL_DATA = lookup.findVirtual(client, "getModelData", MethodType.methodType(ModelData.class, BlockPos.class));
                    ready = true;
                }
                catch (ReflectiveOperationException | LinkageError absent)
                {
                    ready = false;
                    ProjectSeele.LOGGER.warn("R66 contraption terrain: Create's contraption API differs ({}); Create's fallback stays", absent.toString());
                }
            }
            return ready;
        }
    }

    private static final class Flywheel
    {
        private static final MethodHandle SUPPORTS;

        static
        {
            MethodHandle supports = null;
            try
            {
                Class<?> manager = Class.forName("dev.engine_room.flywheel.api.visualization.VisualizationManager");
                supports = MethodHandles.publicLookup().findStatic(manager, "supportsVisualization",
                        MethodType.methodType(boolean.class, LevelAccessor.class));
            }
            catch (ReflectiveOperationException | LinkageError absent)
            {
                supports = null;
            }
            SUPPORTS = supports;
        }

        static boolean supports(LevelAccessor level)
        {
            if (SUPPORTS == null) return !ShaderShadowPassR44.enabled();
            try
            {
                return (boolean) SUPPORTS.invokeExact(level);
            }
            catch (Throwable error)
            {
                return !ShaderShadowPassR44.enabled();
            }
        }
    }

    /** Oculus's block ids, vertex-format and shading settings, and its per-block vertex tag. */
    private static final class Iris
    {
        static final boolean READY;
        private static final MethodHandle SETTINGS, IDS, EXTENDED, FLAT_SHADE, BEGIN, END;

        static
        {
            MethodHandle settings = null, ids = null, extended = null, flat = null, begin = null, end = null;
            try
            {
                var lookup = MethodHandles.publicLookup();
                Class<?> world = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
                settings = lookup.findStaticGetter(world, "INSTANCE", world);
                ids = lookup.findVirtual(world, "getBlockStateIds", MethodType.methodType(Object2IntMap.class));
                extended = lookup.findVirtual(world, "shouldUseExtendedVertexFormat", MethodType.methodType(boolean.class));
                flat = lookup.findVirtual(world, "shouldDisableDirectionalShading", MethodType.methodType(boolean.class));
                Class<?> tagged = Class.forName("net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder");
                begin = lookup.findVirtual(tagged, "beginBlock", MethodType.methodType(void.class, short.class, short.class, int.class, int.class, int.class));
                end = lookup.findVirtual(tagged, "endBlock", MethodType.methodType(void.class));
            }
            catch (ReflectiveOperationException | LinkageError absent)
            {
                settings = null;
            }
            SETTINGS = settings; IDS = ids; EXTENDED = extended; FLAT_SHADE = flat; BEGIN = begin; END = end;
            READY = settings != null;
        }

        static Object ids() throws Throwable
        {
            return IDS.invoke(SETTINGS.invoke());
        }

        static boolean extended() throws Throwable
        {
            return (boolean) EXTENDED.invoke(SETTINGS.invoke());
        }

        static boolean noDirectionalShade() throws Throwable
        {
            return (boolean) FLAT_SHADE.invoke(SETTINGS.invoke());
        }

        /** Block id and block position for the vertices that follow, as the chunk builder tags a block (render type -1). */
        static boolean beginBlock(BufferBuilder buffer, int id, int x, int y, int z)
        {
            try
            {
                BEGIN.invoke((Object) buffer, (short) Math.max(-1, Math.min(Short.MAX_VALUE, id)), (short) -1, x, y, z);
                return true;
            }
            catch (Throwable unsupported)
            {
                return false;
            }
        }

        static void endBlock(BufferBuilder buffer)
        {
            try { END.invoke((Object) buffer); }
            catch (Throwable ignored) { }
        }
    }
}
