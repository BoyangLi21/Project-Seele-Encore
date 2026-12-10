package com.projectseele.client.render;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.BiPredicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.mesh.MeshAssets;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Optional local-only triangle geometry driven by a GeckoLib bone hierarchy.
 * The public jar contains the loader but no third-party mesh or texture.
 */
public class LocalTriangleMeshLayer<T extends GeoAnimatable> extends GeoRenderLayer<T>
{

    private static final Map<ResourceLocation, MeshData> CACHE = new HashMap<>();
    private static final Set<ResourceLocation> LOAD_ATTEMPTED = new HashSet<>();
    /** Parses started by prewarm; like CACHE, only the render thread touches the map. */
    private static final Map<ResourceLocation, CompletableFuture<MeshData>> PENDING = new HashMap<>();
    private static final Set<Class<?>> GPU_DIAGNOSTICS = new HashSet<>();
    private static final Map<JointSkin, PosedMeshCacheR52> SKIN_POSES = new java.util.IdentityHashMap<>();
    private static final Map<MeshPart, Object> STANDALONE_GPU_KEYS = new java.util.IdentityHashMap<>();
    private final Function<T, ResourceLocation> meshSelector;
    private final Function<T, ResourceLocation> textureSelector;
    private final BiPredicate<T, GeoBone> partVisibility;
    private final boolean fullBright;

    public LocalTriangleMeshLayer(GeoRenderer<T> renderer,
                                  Function<T, ResourceLocation> meshSelector)
    {
        this(renderer, meshSelector, null, (entity, bone) -> true, false);
    }

    public LocalTriangleMeshLayer(GeoRenderer<T> renderer,
                                  Function<T, ResourceLocation> meshSelector,
                                  Function<T, ResourceLocation> textureSelector)
    {
        this(renderer, meshSelector, textureSelector,
                (entity, bone) -> true, false);
    }

    public LocalTriangleMeshLayer(GeoRenderer<T> renderer,
                                  Function<T, ResourceLocation> meshSelector,
                                  Function<T, ResourceLocation> textureSelector,
                                  BiPredicate<T, GeoBone> partVisibility)
    {
        this(renderer, meshSelector, textureSelector, partVisibility, false);
    }

    public LocalTriangleMeshLayer(GeoRenderer<T> renderer,
                                  Function<T, ResourceLocation> meshSelector,
                                  Function<T, ResourceLocation> textureSelector,
                                  BiPredicate<T, GeoBone> partVisibility,
                                  boolean fullBright)
    {
        super(renderer);
        this.meshSelector = meshSelector;
        this.textureSelector = textureSelector;
        this.partVisibility = partVisibility;
        this.fullBright = fullBright;
    }

    @Override
    public void renderForBone(PoseStack poseStack, T animatable, GeoBone bone,
                              RenderType renderType, MultiBufferSource bufferSource,
                              VertexConsumer buffer, float partialTick, int packedLight,
                              int packedOverlay)
    {
        if(!this.fullBright&&bone.getName().equals("root")&&animatable instanceof net.minecraft.world.entity.Entity entity)
            FirstBattlePoseRenderer.remember(entity,bone);
        // R66: the first bone of a body. Whatever of its skin has to be done again is done now, side by side.
        if(bone.getParent()==null&&SkinWorkersR66.available())skinAhead(animatable,bone,partialTick);
        if (bone.isHidden() || !this.partVisibility.test(animatable, bone))
        {
            return;
        }
        ResourceLocation meshLocation = this.meshSelector.apply(animatable);
        MeshData mesh = getMesh(meshLocation);
        if (mesh == null)
        {
            return;
        }
        MeshPart part = mesh.parts().get(bone.getName());
        if (part == null)
        {
            return;
        }

        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        if (animatable instanceof EvaUnit01Entity eva
                && eva.getWeapon() == EvaUnit01Entity.WEAPON_RIFLE
                && "cannon".equals(bone.getName())
                && meshLocation.getPath().endsWith("eva_pallet_smg.mesh.json"))
        {
            if (this.getRenderer() instanceof EvaUnit01Renderer renderer)
            {
                var muzzle=renderer.renderedMeshPoint(pose,new Vector3f(part.muzzleX(),part.muzzleY(),part.muzzleZ()),eva,partialTick);
                EvaUnit01Renderer.rememberRifleMuzzle(eva.getId(),muzzle);
            }
        }
        ResourceLocation selectedTexture=this.textureSelector==null?null:this.textureSelector.apply(animatable);
        boolean optics=selectedTexture!=null&&ModelRenderTypesR49.opticTexture(selectedTexture);
        // The vanilla outline companion is QUADS. Its combined consumer and
        // inherited Gecko buffers retain the original four-point contract.
        boolean triangles=selectedTexture!=null&&!(bufferSource instanceof OutlineBufferSource);
        VertexConsumer targetBuffer = selectedTexture == null ? buffer
                : bufferSource.getBuffer(optics
                ?(triangles?ModelRenderTypesR49.opticsTriangles(selectedTexture,this.fullBright)
                :ModelRenderTypesR49.optics(selectedTexture,this.fullBright))
                :(triangles?ModelRenderTypesR49.entityTriangles(selectedTexture):ModelRenderTypesR49.entity(selectedTexture)));
        var skin = mesh.joints().get(bone.getName());
        PosedMeshCacheR52 skinPose=skin==null?null:prepareSkin(animatable,bone,skin,partialTick);
        float[] values=posedVertices(mesh,part,bone,skin,skinPose);
        int stride = mesh.stride();
        // R63: a prone body is set on the ground by its drawn surface; see EvaProneSkinR63.
        if(skin!=null&&!this.fullBright&&animatable instanceof EvaUnit01Entity eva&&EvaProneSkinR63.wanted(eva,bone.getName())
                &&!ShaderShadowPassR44.active()&&this.getRenderer() instanceof EvaUnit01Renderer renderer)
            EvaProneSkinR63.measure(eva,bone.getName(),part.vertices(),values,stride,renderer.renderedMeshTransform(pose,eva,partialTick));
        if(!this.fullBright&&animatable instanceof EvaUnit01Entity eva&&eva.isFirstBattleActive()
                &&this.getRenderer() instanceof EvaUnit01Renderer renderer)
            EvaContactShadowsR24.capture(eva,bone.getName(),values,stride,part.pivotX(),part.pivotY(),part.pivotZ(),renderer.renderedMeshTransform(pose,eva,partialTick));
        boolean dormantEye = animatable instanceof EvaUnit01Entity eva && "head".equals(bone.getName())
                && !com.projectseele.entity.EvaDorsalMechanism.eyesEnabled(eva);
        int vertexLight = this.fullBright && !dormantEye
                ? LightTexture.FULL_BRIGHT : packedLight;
        if(GPU_DIAGNOSTICS.add(animatable.getClass()))com.projectseele.ProjectSeele.LOGGER.info(
                "Rigid mesh dispatch: entity={} rigid={} buffer={} texture={}",animatable.getClass().getSimpleName(),values==part.vertices(),targetBuffer.getClass().getName(),this.textureSelector!=null);
        boolean gpu=triangles
                &&(targetBuffer instanceof com.mojang.blaze3d.vertex.BufferBuilder
                    ||targetBuffer.getClass().getName().equals("me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder"))
                &&(optics?RigidCapsuleGpu.drawOptics(values==part.vertices()?part:skin,
                values==part.vertices()?0:skinPose.revision(),values,stride,part.pivotX(),part.pivotY(),part.pivotZ(),
                selectedTexture,poseStack,vertexLight,packedOverlay,part.red(),part.green(),part.blue(),this.fullBright)
                :RigidCapsuleGpu.drawPosed(values==part.vertices()?part:skin,
                values==part.vertices()?0:skinPose.revision(),values,stride,part.pivotX(),part.pivotY(),part.pivotZ(),
                selectedTexture,poseStack,vertexLight,packedOverlay,part.red(),part.green(),part.blue()));
        if(gpu)return;
        for (int index = 0; index + stride * 3 <= values.length; index += stride * 3)
        {
            emitVertex(targetBuffer, pose, normal, values, index, part,
                    vertexLight, packedOverlay);
            emitVertex(targetBuffer, pose, normal, values, index + stride, part,
                    vertexLight, packedOverlay);
            emitVertex(targetBuffer, pose, normal, values, index + stride * 2, part,
                    vertexLight, packedOverlay);
            if(!triangles)
                emitVertex(targetBuffer, pose, normal, values, index + stride * 2, part,
                        vertexLight, packedOverlay);
        }
    }

    private static void emitVertex(VertexConsumer buffer, Matrix4f pose, Matrix3f normal,
                                   float[] values, int index, MeshPart part,
                                   int packedLight, int packedOverlay)
    {
        // Match GeckoLib's Bedrock X reflection so cubes and local triangles
        // occupy the same animated coordinate space.
        float x = -(values[index] + part.pivotX()) / 16.0F;
        float y = (values[index + 1] + part.pivotY()) / 16.0F;
        float z = (values[index + 2] + part.pivotZ()) / 16.0F;
        MeshVertexWriter.emitTinted(buffer,pose,normal,x,y,z,values[index+3],values[index+4],
                packedLight,packedOverlay,-values[index+5],values[index+6],values[index+7],part.red(),part.green(),part.blue());
    }

    /** -Dprojectseele.skinCheckR66=true: every part skinned side by side is skinned again alone and compared. */
    private static final boolean SKIN_CHECK=Boolean.getBoolean("projectseele.skinCheckR66");
    private static long skinChecked,skinDiffered;

    /** A part whose skin this frame's pose has changed: see {@link #skinAhead}. */
    private static final class SkinJob
    {
        final MeshPart part;final GeoBone bone;final JointSkin skin;final PosedMeshCacheR52 cache;boolean done;
        SkinJob(MeshPart part,GeoBone bone,JointSkin skin,PosedMeshCacheR52 cache){this.part=part;this.bone=bone;this.skin=skin;this.cache=cache;}
    }

    /**
     * R66: skins every part of this body that its pose has changed, before the first of them is drawn, shared out
     * over SkinWorkersR66. The parts are found as the bones will be walked (a hidden bone's part is not drawn, and
     * not skinned here), and each is then found done when its bone comes up. A bone turned after this (a later
     * writer in the same pass) is seen by its part's own cache, which skins that part again as it always did.
     */
    private void skinAhead(T animatable,GeoBone root,float partialTick)
    {
        MeshData mesh=getMesh(this.meshSelector.apply(animatable));
        if(mesh==null||mesh.joints().isEmpty())return;
        var jobs=new java.util.ArrayList<SkinJob>();
        gatherSkins(animatable,mesh,root,partialTick,jobs);
        if(jobs.size()<2)return;
        Runnable[] tasks=new Runnable[jobs.size()];
        for(int i=0;i<tasks.length;i++)
        {
            SkinJob job=jobs.get(i);
            tasks[i]=()->job.done=skinVertices(mesh,job.part,job.bone,job.cache.commonAncestor())==job.skin.scratch();
        }
        SkinWorkersR66.run(tasks);
        if(SKIN_CHECK)for(SkinJob job:jobs)if(job.done)
        {
            // Review: the same part once more on this thread alone; the two results are the same numbers or a part was shared.
            float[] shared=job.skin.scratch().clone();
            skinVertices(mesh,job.part,job.bone,job.cache.commonAncestor());
            skinChecked++;
            if(!java.util.Arrays.equals(shared,job.skin.scratch()))skinDiffered++;
            if(skinChecked%20000==0||skinDiffered==1)com.projectseele.ProjectSeele.LOGGER.info("R66SKINCHECK parts {} differing {}",skinChecked,skinDiffered);
        }
        for(SkinJob job:jobs)if(job.done)job.cache.remember(job.skin);
    }

    private void gatherSkins(T animatable,MeshData mesh,GeoBone bone,float partialTick,java.util.List<SkinJob> jobs)
    {
        if(!bone.isHidden()&&this.partVisibility.test(animatable,bone))
        {
            MeshPart part=mesh.parts().get(bone.getName());
            JointSkin skin=part==null?null:mesh.joints().get(bone.getName());
            if(skin!=null)
            {
                PosedMeshCacheR52 cache=prepareSkin(animatable,bone,skin,partialTick);
                if(!cache.sampled(skin))jobs.add(new SkinJob(part,bone,skin,cache));
            }
        }
        if(!bone.isHidingChildren())for(GeoBone child:bone.getChildBones())gatherSkins(animatable,mesh,child,partialTick,jobs);
    }

    private static PosedMeshCacheR52 prepareSkin(Object owner,GeoBone bone,JointSkin skin,float partial)
    {
        var root=bone;while(root.getParent()!=null)root=root.getParent();
        var cache=SKIN_POSES.computeIfAbsent(skin,ignored->new PosedMeshCacheR52(bone.getName(),
                skin.influences().isEmpty()?Set.of(skin.other()):skin.influences().keySet(),
                skin.corrective()==null?Set.of():skin.corrective().targets().keySet()));
        cache.prepare(owner,root,com.projectseele.entity.FirstBattleSignals.clientFrameTime(),partial);
        return cache;
    }

    private static float[] posedVertices(MeshData mesh,MeshPart part,GeoBone bone,JointSkin skin,PosedMeshCacheR52 cache)
    {
        if(skin==null)return part.vertices();
        if(cache.sampled(skin))return skin.scratch();
        float[] vertices=skinVertices(mesh,part,bone,cache.commonAncestor());
        if(vertices==skin.scratch())cache.remember(skin);
        return vertices;
    }

    /** Lowest point of the actuated fingers and palm together, in the current world pose. */
    static Vector3f lowestHand(EvaUnit01Entity eva,GeoBone bone,Matrix4f root,float partial)
    {
        MeshData mesh=getMesh(EvaHandSurfaceR45.mesh(eva));if(mesh==null)return null;
        String name=bone.getName();var part=mesh.parts().get(name);if(part==null)return null;
        var skin=mesh.joints().get(name);
        float[] points=posedVertices(mesh,part,bone,skin,skin==null?null:prepareSkin(eva,bone,skin,partial));
        var world=new Matrix4f(root).mul(EvaRigTransforms.model(bone));
        float a=-world.m01(),b=world.m11(),c=world.m21(),low=Float.POSITIVE_INFINITY;int at=0;
        for(int i=0;i<points.length;i+=mesh.stride())
        {
            float y=a*points[i]+b*points[i+1]+c*points[i+2];
            if(y<low){low=y;at=i;}
        }
        return world.transformPosition(new Vector3f(-points[at]-part.pivotX(),points[at+1]+part.pivotY(),points[at+2]+part.pivotZ()).div(16));
    }

    public static void clearCache()
    {
        EvaEyeMaterialsR42.reload();
        RigidCapsuleGpu.clear();
        STANDALONE_GPU_KEYS.clear();
        ModelRenderTypesR49.clear();
        CACHE.clear();
        PENDING.clear();
        SKIN_POSES.clear();
        LOAD_ATTEMPTED.clear();
        EvaHeadClearance.clear();
    }

    static float[] nativeTrianglePositions(ResourceLocation resource,String name)
    {
        MeshData mesh=getMesh(resource);return mesh==null?null:positions(mesh,name);
    }

    /**
     * A part's vertices where the mesh holds them, read in place: x, y, z in blocks of the model, the pivot in, as
     * nativeTrianglePositions gives them. UN-00's parts are four million vertices; a copy of them made while the
     * mesh was still being parsed stood on top of the heap's highest point.
     */
    record PartView(float[] vertices,int stride,float pivotX,float pivotY,float pivotZ)
    {
        int count(){return vertices.length/stride;}
        float x(int vertex){return -(vertices[vertex*stride]+pivotX)/16;}
        float y(int vertex){return (vertices[vertex*stride+1]+pivotY)/16;}
        float z(int vertex){return (vertices[vertex*stride+2]+pivotZ)/16;}
    }
    /** Render thread only, as the mesh itself is. */
    static PartView partView(ResourceLocation resource,String name)
    {
        MeshData mesh=getMesh(resource);return mesh==null?null:view(mesh,name);
    }
    private static PartView view(MeshData mesh,String name)
    {
        MeshPart part=mesh.parts().get(name);
        return part==null?null:new PartView(part.vertices(),mesh.stride(),part.pivotX(),part.pivotY(),part.pivotZ());
    }

    /** x, y, z of every vertex of a part in blocks of the model, the pivot in; touches no shared state. */
    private static float[] positions(MeshData mesh,String name)
    {
        MeshPart part=mesh.parts().get(name);if(part==null)return null;
        float[] source=part.vertices(),result=new float[source.length/mesh.stride()*3];
        for(int i=0,j=0;i<source.length;i+=mesh.stride(),j+=3)
        {
            result[j]=-(source[i]+part.pivotX())/16;
            result[j+1]=(source[i+1]+part.pivotY())/16;
            result[j+2]=(source[i+2]+part.pivotZ())/16;
        }
        return result;
    }

    /**
     * Starts parsing the large local EVA shells on background workers during
     * the resource reload; the first draw joins its parse. Lazy parsing when an
     * EVA first enters view stalls frames for up to seconds, and parsing them
     * one by one here held the loading screen for ~12 s (eva_prototype alone
     * is 860 MB of JSON).
     */
    public static void prewarm(ResourceManager resourceManager,
                               ResourceLocation... meshResources)
    {
        for (ResourceLocation meshResource : meshResources)
        {
            if (!LOAD_ATTEMPTED.contains(meshResource) && !PENDING.containsKey(meshResource))
            {
                int started=EvaMeshPointsR63.generation();
                PENDING.put(meshResource, CompletableFuture.supplyAsync(() ->
                {
                    MeshData mesh=read(resourceManager, meshResource);
                    // A unit's body: what standing on the ground needs of it is taken here, off the render thread.
                    if(mesh!=null&&mesh.parts().containsKey("foot_l")&&mesh.parts().containsKey("torso_lower"))
                        EvaMeshPointsR63.prepare(meshResource,started,name->view(mesh,name));
                    return mesh;
                }, Util.backgroundExecutor()));
            }
        }
    }

    public static boolean hasPart(ResourceLocation meshResource, String boneName)
    {
        MeshData mesh = getMesh(meshResource);
        return mesh != null && mesh.parts().containsKey(boneName);
    }

    /** Rigid attachments share the bone frame, but are not the actor's skin/contact surface. */
    static void renderRigidAttachment(PoseStack poses,MultiBufferSource buffers,ResourceLocation resource,
                                      ResourceLocation texture,String bone,int light,int overlay)
    {
        MeshData mesh=getMesh(resource);if(mesh==null)return;
        MeshPart part=mesh.parts().get(bone);if(part==null)return;
        float[] values=part.vertices();int stride=mesh.stride();
        boolean triangles=!(buffers instanceof OutlineBufferSource);
        VertexConsumer buffer=buffers.getBuffer(triangles?ModelRenderTypesR49.entityTriangles(texture,false)
                :RenderType.entityCutoutNoCull(texture));
        if(triangles&&(buffer instanceof com.mojang.blaze3d.vertex.BufferBuilder
                ||buffer.getClass().getName().equals("me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder"))
                &&RigidCapsuleGpu.draw(part,values,stride,part.pivotX(),part.pivotY(),part.pivotZ(),texture,poses,
                    light,overlay,part.red(),part.green(),part.blue()))return;
        for(int index=0;index+stride*3<=values.length;index+=stride*3)
            for(int corner=0;corner<(triangles?3:4);corner++)emitVertex(buffer,poses.last().pose(),poses.last().normal(),
                    values,index+Math.min(corner,2)*stride,part,light,overlay);
    }

    /**
     * Renders a local attachment mesh as one independent world object.
     * Weapon elevators use this path so the payload stays a real persistent
     * entity before it is handed to the EVA skeleton.  The mesh is centred on
     * X/Z and rests on local Y=0; caller scale/orientation remains explicit.
     */
    public static boolean renderStandalone(PoseStack poseStack,
                                           MultiBufferSource bufferSource,
                                           ResourceLocation meshResource,
                                           ResourceLocation textureResource,
                                           int packedLight,
                                           int packedOverlay)
    {
        MeshData mesh = getMesh(meshResource);
        if (mesh == null)
        {
            return false;
        }
        boolean triangles=!(bufferSource instanceof OutlineBufferSource);
        VertexConsumer target = bufferSource.getBuffer(triangles
                ?ModelRenderTypesR49.entityTriangles(textureResource,false):RenderType.entityCutoutNoCull(textureResource));
        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        for (MeshPart part : mesh.parts().values())
        {
            float[] values = part.vertices();
            // Standalone meshes use a different origin from bone attachments.
            // Keep a separate buffer identity so neither origin replaces the other.
            if (triangles && (target instanceof com.mojang.blaze3d.vertex.BufferBuilder
                    || target.getClass().getName().equals("me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder"))
                    && RigidCapsuleGpu.draw(STANDALONE_GPU_KEYS.computeIfAbsent(part, key -> new Object()),
                        values, mesh.stride(), part.pivotX() - mesh.centreX(),
                        part.pivotY() - mesh.minimumY(), part.pivotZ() - mesh.centreZ(),
                        textureResource, poseStack, packedLight, packedOverlay))
                continue;
            for (int index = 0; index + mesh.stride() * 3 <= values.length;
                 index += mesh.stride() * 3)
            {
                emitStandaloneVertex(target, pose, normal, values, index,
                        part, mesh, packedLight, packedOverlay);
                emitStandaloneVertex(target, pose, normal, values,
                        index + mesh.stride(), part, mesh,
                        packedLight, packedOverlay);
                emitStandaloneVertex(target, pose, normal, values,
                        index + mesh.stride() * 2, part, mesh,
                        packedLight, packedOverlay);
                if(!triangles)
                    emitStandaloneVertex(target, pose, normal, values,
                            index + mesh.stride() * 2, part, mesh,
                            packedLight, packedOverlay);
            }
        }
        return true;
    }

    /**
     * {@link #renderStandalone} for glass: the same origin, drawn translucent with the given alpha (each triangle as a
     * quad with its last corner twice, since the translucent entity type takes quads).
     */
    public static boolean renderStandaloneTranslucent(PoseStack poseStack, MultiBufferSource bufferSource,
                                                      ResourceLocation meshResource, ResourceLocation textureResource,
                                                      int packedLight, int packedOverlay, float alpha)
    {
        return renderStandaloneTranslucent(poseStack, bufferSource, RenderType.entityTranslucent(textureResource),
                meshResource, packedLight, packedOverlay, alpha);
    }

    /** {@link #renderStandaloneTranslucent} with the caller's translucent type (QUADS, NEW_ENTITY format). */
    public static boolean renderStandaloneTranslucent(PoseStack poseStack, MultiBufferSource bufferSource, RenderType type,
                                                      ResourceLocation meshResource, int packedLight, int packedOverlay, float alpha)
    {
        MeshData mesh = getMesh(meshResource);
        if (mesh == null) return false;
        VertexConsumer target = bufferSource.getBuffer(type);
        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        int stride = mesh.stride();
        for (MeshPart part : mesh.parts().values())
        {
            float[] values = part.vertices();
            for (int index = 0; index + stride * 3 <= values.length; index += stride * 3)
                for (int corner = 0; corner < 4; corner++)
                {
                    int i = index + Math.min(corner, 2) * stride;
                    float x = -(values[i] + part.pivotX() - mesh.centreX()) / 16.0F;
                    float y = (values[i + 1] + part.pivotY() - mesh.minimumY()) / 16.0F;
                    float z = (values[i + 2] + part.pivotZ() - mesh.centreZ()) / 16.0F;
                    float px = pose.m00() * x + pose.m10() * y + pose.m20() * z + pose.m30();
                    float py = pose.m01() * x + pose.m11() * y + pose.m21() * z + pose.m31();
                    float pz = pose.m02() * x + pose.m12() * y + pose.m22() * z + pose.m32();
                    float nx = -values[i + 5], ny = values[i + 6], nz = values[i + 7];
                    target.vertex(px, py, pz, 1, 1, 1, alpha, values[i + 3], values[i + 4], packedOverlay, packedLight,
                            normal.m00() * nx + normal.m10() * ny + normal.m20() * nz,
                            normal.m01() * nx + normal.m11() * ny + normal.m21() * nz,
                            normal.m02() * nx + normal.m12() * ny + normal.m22() * nz);
                }
        }
        return true;
    }

    static net.minecraft.world.phys.AABB standaloneBounds(ResourceLocation resource)
    {
        MeshData mesh = getMesh(resource);
        return mesh == null ? null : mesh.standaloneBounds();
    }

    private static void emitStandaloneVertex(VertexConsumer buffer,
                                             Matrix4f pose, Matrix3f normal,
                                             float[] values, int index,
                                             MeshPart part, MeshData mesh,
                                             int packedLight,
                                             int packedOverlay)
    {
        float absoluteX = values[index] + part.pivotX();
        float absoluteY = values[index + 1] + part.pivotY();
        float absoluteZ = values[index + 2] + part.pivotZ();
        float x = -(absoluteX - mesh.centreX()) / 16.0F;
        float y = (absoluteY - mesh.minimumY()) / 16.0F;
        float z = (absoluteZ - mesh.centreZ()) / 16.0F;
        MeshVertexWriter.emit(buffer,pose,normal,x,y,z,values[index+3],values[index+4],
                packedLight,packedOverlay,-values[index+5],values[index+6],values[index+7]);
    }

    /** Whether a mesh resource exists and parsed (cached, including absence). */
    public static boolean available(ResourceLocation meshResource)
    {
        return getMesh(meshResource) != null;
    }

    public static String captureTag(ResourceLocation meshResource)
    {
        MeshData mesh = getMesh(meshResource);
        return mesh == null ? "mesh-missing" : mesh.captureTag();
    }

    private static MeshData getMesh(ResourceLocation meshLocation)
    {
        return getMesh(Minecraft.getInstance().getResourceManager(),
                meshLocation);
    }

    private static MeshData getMesh(ResourceManager resourceManager,
                                    ResourceLocation meshLocation)
    {
        if (LOAD_ATTEMPTED.contains(meshLocation))
        {
            return CACHE.get(meshLocation);
        }
        CompletableFuture<MeshData> pending = PENDING.remove(meshLocation);
        MeshData mesh = pending != null ? pending.join() : read(resourceManager, meshLocation);
        LOAD_ATTEMPTED.add(meshLocation);
        if (mesh != null)
        {
            CACHE.put(meshLocation, mesh);
        }
        return mesh;
    }

    /** Parses one mesh resource; touches no shared state, so it may run off-thread. */
    private static MeshData read(ResourceManager resourceManager,
                                 ResourceLocation meshLocation)
    {
        var resource = MeshAssets.select(resourceManager, meshLocation);
        if (resource.isEmpty())
        {
            return null;
        }
        try (var stream = resource.get().resource().open())
        {
            var document = resource.get().binary() ? LocalMeshJsonR53.readBinary(stream) : LocalMeshJsonR53.read(stream);
            JsonObject root = document.metadata();
            int stride = root.get("stride").getAsInt();
            if (stride != 8)
            {
                throw new IOException("Unsupported local mesh stride " + stride);
            }
            Map<String, MeshPart> parts = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("parts").entrySet())
            {
                JsonObject object = entry.getValue().getAsJsonObject();
                JsonArray pivot = object.getAsJsonArray("pivot");
                float[] vertices = document.vertices().get(entry.getKey());
                if (pivot.size() != 3 || vertices.length == 0)
                {
                    throw new IOException("Invalid local mesh part " + entry.getKey());
                }
                if (vertices.length % (stride * 3) != 0)
                {
                    throw new IOException("Incomplete triangles in " + entry.getKey());
                }
                float pivotX = pivot.get(0).getAsFloat();
                float pivotY = pivot.get(1).getAsFloat();
                float pivotZ = pivot.get(2).getAsFloat();
                float[] muzzle = farCap(vertices, stride,
                        pivotX, pivotY, pivotZ);
                parts.put(entry.getKey(), new MeshPart(
                        pivotX, pivotY, pivotZ, vertices,
                        muzzle[0], muzzle[1], muzzle[2],
                        object.has("tint")?object.getAsJsonArray("tint").get(0).getAsFloat():1,
                        object.has("tint")?object.getAsJsonArray("tint").get(1).getAsFloat():1,
                        object.has("tint")?object.getAsJsonArray("tint").get(2).getAsFloat():1));
            }
            int triangleCount = parts.values().stream()
                    .mapToInt(part -> part.vertices().length / (stride * 3)).sum();
            String captureTag = String.format("triangle-mesh-%d-p%d-%08x",
                    triangleCount, parts.size(), document.crc());
            float minimumX = Float.POSITIVE_INFINITY;
            float minimumY = Float.POSITIVE_INFINITY;
            float minimumZ = Float.POSITIVE_INFINITY;
            float maximumX = Float.NEGATIVE_INFINITY;
            float maximumY = Float.NEGATIVE_INFINITY;
            float maximumZ = Float.NEGATIVE_INFINITY;
            for (MeshPart part : parts.values())
            {
                float[] values = part.vertices();
                for (int index = 0; index < values.length; index += stride)
                {
                    float x = values[index] + part.pivotX();
                    float y = values[index + 1] + part.pivotY();
                    float z = values[index + 2] + part.pivotZ();
                    minimumX = Math.min(minimumX, x);
                    minimumY = Math.min(minimumY, y);
                    minimumZ = Math.min(minimumZ, z);
                    maximumX = Math.max(maximumX, x);
                    maximumY = Math.max(maximumY, y);
                    maximumZ = Math.max(maximumZ, z);
                }
            }
            MeshData mesh = new MeshData(stride, Map.copyOf(parts),
                    triangleCount, captureTag,
                    (minimumX + maximumX) * 0.5F, minimumY,
                    (minimumZ + maximumZ) * 0.5F, resolvedJointSkins(document,parts,stride),
                    new net.minecraft.world.phys.AABB((minimumX - maximumX) / 32F, 0,
                        (minimumZ - maximumZ) / 32F, (maximumX - minimumX) / 32F,
                        (maximumY - minimumY) / 16F, (maximumZ - minimumZ) / 32F));
            ProjectSeele.LOGGER.info("Loaded local triangle mesh {}: {}",
                    meshLocation, captureTag);
            return mesh;
        }
        catch (Exception exception)
        {
            ProjectSeele.LOGGER.error("Failed to load local triangle mesh " + meshLocation,
                    exception);
            return null;
        }
    }

    private static float[] farCap(float[] vertices, int stride,
                                  float pivotX, float pivotY, float pivotZ)
    {
        float minimumY = Float.POSITIVE_INFINITY;
        for (int index = 0; index < vertices.length; index += stride)
        {
            minimumY = Math.min(minimumY, vertices[index + 1]);
        }
        float sumX = 0.0F;
        float sumY = 0.0F;
        float sumZ = 0.0F;
        int samples = 0;
        for (int index = 0; index < vertices.length; index += stride)
        {
            if (vertices[index + 1] > minimumY + 0.85F)
            {
                continue;
            }
            sumX += vertices[index] + pivotX;
            sumY += vertices[index + 1] + pivotY;
            sumZ += vertices[index + 2] + pivotZ;
            samples++;
        }
        if (samples == 0)
        {
            return new float[] {-pivotX / 16.0F,
                    pivotY / 16.0F, pivotZ / 16.0F};
        }
        return new float[] {-(sumX / samples) / 16.0F,
                (sumY / samples) / 16.0F,
                (sumZ / samples) / 16.0F};
    }

    private record MeshData(int stride, Map<String, MeshPart> parts,
                            int triangleCount, String captureTag,
                            float centreX, float minimumY,
                            float centreZ,Map<String,JointSkin> joints,
                            net.minecraft.world.phys.AABB standaloneBounds) {}

    private record ContactCorrective(Map<String,org.joml.Quaternionf> targets,float activationRadians,float[] sparse) {}
    private record JointSkin(String other,float[] weights,float[] rest,float[] scratch,Map<String,float[]> influences,Map<String,Matrix4f> inverseBind,ContactCorrective corrective,AuthoredInfluencesR53 sparse)
    {
        JointSkin(String other,float[] weights,float[] rest,float[] scratch,Map<String,float[]> influences,Map<String,Matrix4f> inverseBind,ContactCorrective corrective)
        {this(other,weights,rest,scratch,influences,inverseBind,corrective,new AuthoredInfluencesR53(influences.values()));}
        JointSkin(String other,float[] weights,float[] rest,float[] scratch){this(other,weights,rest,scratch,Map.of(),Map.of(),null);}
        JointSkin(String other,float[] weights,float[] rest,float[] scratch,Map<String,float[]> influences)
        {this(other,weights,rest,scratch,influences,Map.of(),null);}
    }

    private static Map<String,JointSkin> resolvedJointSkins(LocalMeshJsonR53.Document document,Map<String,MeshPart> parts,int stride) throws IOException
    {
        JsonObject root=document.metadata();
        if(!root.has("jointSkins"))return jointSkins(parts,stride,Map.of(),true);
        var authored=authoredJointSkins(document,parts,stride);
        // Authored skins stay on top. A part the mesh left rigid beside a
        // skinned neighbour (the feet of all three units) is welded onto that
        // neighbour's own weights. Welds between two unskinned parts and the
        // neck sleeve stay with the mesh that already had them (Unit-01's jaw
        // marker): the prototype's shells skin none of their limbs and must
        // stay rigid.
        var merged=new HashMap<>(jointSkins(parts,stride,authored,root.has("r37_mouth")));merged.putAll(authored);return Map.copyOf(merged);
    }

    private static boolean influenced(Map<String,JointSkin> skins,String name)
    {
        var skin=skins.get(name);return skin!=null&&!skin.influences().isEmpty();
    }

    private static Map<String,JointSkin> authoredJointSkins(LocalMeshJsonR53.Document document,Map<String,MeshPart> parts,int stride) throws IOException
    {
        JsonObject root=document.metadata(),definitions=root.getAsJsonObject("jointSkins");
        Map<String,JointSkin> result=new HashMap<>();
        for(var entry:definitions.entrySet())
        {
            var part=parts.get(entry.getKey());var definition=entry.getValue().getAsJsonObject();
            if(part==null)throw new IOException("Authored joint part missing");
            if(definition.has("influences"))
            {
                int count=part.vertices().length/stride;Map<String,float[]> influences=new HashMap<>();float[] sums=new float[count];
                for(var row:document.influences().get(entry.getKey()).entrySet())
                {
                    float[] weights=row.getValue();if(weights.length!=count)throw new IOException("Joint influence length");
                    for(int i=0;i<count;i++){float w=weights[i];if(!Float.isFinite(w)||w<0||w>1)throw new IOException("Invalid joint influence");sums[i]+=w;}
                    influences.put(row.getKey(),weights);
                }
                for(float sum:sums)if(Math.abs(sum-1)>.0002)throw new IOException("Joint influences must sum to one");
                if(entry.getKey().equals("torso_lower") && !definition.has("inverseBindColumnMajor")
                        && root.has("skin_revision") && "motion3-field-v1".equals(root.get("skin_revision").getAsString()))
                    anchorPelvicShell(influences);
                Map<String,Matrix4f> inverseBind=new java.util.TreeMap<>();
                if(definition.has("inverseBindColumnMajor"))
                {
                    for(var row:definition.getAsJsonObject("inverseBindColumnMajor").entrySet())
                    {
                        if(!influences.containsKey(row.getKey())||row.getValue().getAsJsonArray().size()!=16)
                            throw new IOException("Authored skin inverse bind does not match its palette");
                        float[] values=new float[16];for(int i=0;i<16;i++)
                        {values[i]=row.getValue().getAsJsonArray().get(i).getAsFloat();if(!Float.isFinite(values[i]))throw new IOException("Non-finite inverse bind");}
                        var matrix=new Matrix4f().set(values);
                        if(Math.abs(matrix.determinant())<.0001F)throw new IOException("Singular inverse bind");
                        inverseBind.put(row.getKey(),matrix);
                    }
                    if(inverseBind.size()!=influences.size())throw new IOException("Incomplete authored inverse-bind palette");
                }
                float[] rest=part.vertices().clone();result.put(entry.getKey(),new JointSkin("",new float[0],rest,rest.clone(),java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(influences)),Map.copyOf(inverseBind),readContactCorrective(definition,rest.length/stride,influences.keySet())));continue;
            }
            float[] weights=document.pairWeights().get(entry.getKey());
            if(weights==null||weights.length!=part.vertices().length/stride)throw new IOException("Authored joint weight length: "+entry.getKey());
            for(float weight:weights)if(!Float.isFinite(weight)||weight<0||weight>1)throw new IOException("Invalid joint weight");
            float[] rest=part.vertices().clone();result.put(entry.getKey(),new JointSkin(definition.get("otherBone").getAsString(),weights,rest,rest.clone()));
        }
        return Map.copyOf(result);
    }

    private static ContactCorrective readContactCorrective(JsonObject definition,int vertices,Set<String> palette)
    {
        try{return readContactCorrectiveStrict(definition,vertices,palette);}
        catch(RuntimeException invalid)
        {
            ProjectSeele.LOGGER.warn("Optional hand contact corrective rejected; coherent base skin retained",invalid);
            return null;
        }
    }

    private static ContactCorrective readContactCorrectiveStrict(JsonObject definition,int vertices,Set<String> palette)
    {
        if(!definition.has("contactCorrectiveR45"))return null;
        var data=definition.getAsJsonObject("contactCorrectiveR45");
        float positionLimit=data.has("position_limit_model")?data.get("position_limit_model").getAsFloat():2;
        if(!Float.isFinite(positionLimit)||positionLimit<=0||positionLimit>8)
            throw new IllegalArgumentException("Contact corrective position limit");
        float degrees=data.get("activation_degrees").getAsFloat();
        if(!Float.isFinite(degrees)||degrees<=0||degrees>60)throw new IllegalArgumentException("Contact corrective activation");
        Map<String,org.joml.Quaternionf> targets=new java.util.TreeMap<>();
        for(var entry:data.getAsJsonObject("local_quaternion_xyzw").entrySet())
        {
            var row=entry.getValue().getAsJsonArray();
            if(!entry.getKey().startsWith("r45_hand_")||row.size()!=4
                    ||!palette.contains(entry.getKey()))throw new IllegalArgumentException("Contact corrective driver");
            var q=new org.joml.Quaternionf(row.get(0).getAsFloat(),row.get(1).getAsFloat(),row.get(2).getAsFloat(),row.get(3).getAsFloat());
            if(!Float.isFinite(q.lengthSquared())||Math.abs(q.lengthSquared()-1)>.001F)throw new IllegalArgumentException("Contact corrective quaternion");
            targets.put(entry.getKey(),q.normalize());
        }
        if(targets.isEmpty())throw new IllegalArgumentException("Contact corrective has no drivers");
        var rows=data.getAsJsonArray("vertex_index_position_normal_delta");float[] sparse=new float[rows.size()*7];Set<Integer> unique=new HashSet<>();
        for(int i=0;i<rows.size();i++)
        {
            var row=rows.get(i).getAsJsonArray();if(row.size()!=7)throw new IllegalArgumentException("Contact corrective row");
            float raw=row.get(0).getAsFloat();int vertex=(int)raw;
            if(raw!=vertex||vertex<0||vertex>=vertices||!unique.add(vertex))throw new IllegalArgumentException("Contact corrective vertex");
            for(int k=0;k<7;k++)
            {
                float value=row.get(k).getAsFloat();if(!Float.isFinite(value)||k>0&&Math.abs(value)>(k<=3?positionLimit:2))throw new IllegalArgumentException("Unbounded contact corrective");
                sparse[i*7+k]=value;
            }
        }
        return new ContactCorrective(Map.copyOf(targets),(float)Math.toRadians(degrees),sparse);
    }

    private static Vector3f restPoint(MeshPart p,int offset)
    {
        return new Vector3f(p.vertices()[offset]+p.pivotX(),
                p.vertices()[offset+1]+p.pivotY(),p.vertices()[offset+2]+p.pivotZ());
    }

    /** The three field-v1 Tiger body meshes have a separate rigid pelvic shell.
     * The broad hip weight field reaches its front plate from both thighs. */
    static void anchorPelvicShell(Map<String,float[]> influences)
    {
        float[] pelvis=influences.get("torso_lower");
        if(pelvis==null)return;
        pelvis=pelvis.clone();
        influences.put("torso_lower",pelvis);
        for(String leg:new String[]{"leg_l","leg_r"})
        {
            float[] thigh=influences.remove(leg);
            if(thigh!=null)for(int i=0;i<pelvis.length;i++)pelvis[i]+=thigh[i];
        }
    }

    /**
     * Seam welds for the parts a mesh did not skin itself. {@code authored}
     * holds the mesh's own skins: a part beside one of them follows that
     * neighbour's weights. {@code automatic} admits the half-and-half welds
     * between two unskinned parts and the neck sleeve.
     */
    private static Map<String,JointSkin> jointSkins(Map<String,MeshPart> parts,int stride,Map<String,JointSkin> authored,boolean automatic)
    {
        Map<String,JointSkin> result=new HashMap<>();
            for(String joint:new String[]{"elbow","ankle","wrist","hip","waist"})for(String side:new String[]{"l","r"})
        {
                if(joint.equals("waist")&&side.equals("r"))continue;
                String upper=switch(joint){case "hip","waist"->"torso_lower";case "elbow"->"arm_"+side;case "ankle"->"shin_"+side;default->"forearm_"+side;};
                String lower=switch(joint){case "waist"->"torso_upper";case "hip"->"leg_"+side;case "elbow"->"forearm_"+side;case "ankle"->"foot_"+side;default->"hand_"+side;};
            var a=parts.get(upper);var b=parts.get(lower);if(a==null||b==null)continue;
            // Decided before the seam search, which compares every vertex pair:
            // both sides skinned by the mesh leaves nothing to weld, and two
            // unskinned sides are welded only where automatic welds are admitted.
            boolean upperSkinned=influenced(authored,upper),lowerSkinned=influenced(authored,lower);
            if(upperSkinned&&lowerSkinned||!upperSkinned&&!lowerSkinned&&!automatic)continue;
            // Pivot + relative coordinates can round to opposite sides of a
            // quantization cell. Match spatially and give BOTH copies the same
            // rest point and exactly half weight; a near-half weight still tears.
            float epsilonSquared=.002F*.002F;
            var seam=new ArrayList<Vector3f>();var seamUpper=new ArrayList<Integer>();var seamLower=new ArrayList<Integer>();
            for(int i=0;i<a.vertices().length;i+=stride)
            {
                var point=restPoint(a,i);
                for(int j=0;j<b.vertices().length;j+=stride)
                {
                    var other=restPoint(b,j);if(point.distanceSquared(other)>epsilonSquared)continue;
                    var centre=new Vector3f(point).add(other).mul(.5F);
                    if(seam.stream().noneMatch(v->v.distanceSquared(centre)<epsilonSquared)){seam.add(centre);seamUpper.add(i/stride);seamLower.add(j/stride);}
                    break;
                }
            }
            if(seam.size()<3)continue;
            for(String name:new String[]{upper,lower})
            {
                if(authored.containsKey(name))continue;
                String other=name.equals(upper)?lower:upper;
                // A skinned neighbour is not moved, so this part takes the
                // neighbour's own vertex and weights at each shared point:
                // half weight against an authored blend left the seam open.
                var followed=influenced(authored,other)?authored.get(other):null;
                var neighbour=parts.get(other);var neighbourVertices=name.equals(upper)?seamLower:seamUpper;
                var p=parts.get(name);var previous=result.get(name);float full=followed==null?.5F:1F;
                float[] weights=new float[p.vertices().length/stride],rest=followed!=null&&previous!=null?previous.rest().clone():p.vertices().clone();
                int[] source=new int[weights.length];
                for(int i=0;i<weights.length;i++)
                {
                    var point=restPoint(p,i*stride);float distanceSquared=Float.POSITIVE_INFINITY;int nearest=0;
                    for(int k=0;k<seam.size();k++){float d=point.distanceSquared(seam.get(k));if(d<distanceSquared){distanceSquared=d;nearest=k;}}
                    source[i]=neighbourVertices.get(nearest);
                    if(distanceSquared<epsilonSquared)
                    {
                        var at=followed==null?seam.get(nearest):restPoint(neighbour,source[i]*stride);
                        weights[i]=full;rest[i*stride]=at.x-p.pivotX();
                        rest[i*stride+1]=at.y-p.pivotY();rest[i*stride+2]=at.z-p.pivotZ();
                    }
                    else
                    {
                        float t=Math.max(0,1-(float)Math.sqrt(distanceSquared)/6);weights[i]=full*t*t*(3-2*t);
                    }
                }
                if(followed==null)mergeJointSkin(result,name,p,other,weights,rest);
                else mergeFollowingSkin(result,name,weights,rest,source,followed.influences());
            }
            ProjectSeele.LOGGER.info("EVA joint skin seam: joint={} side={} sharedVertices={} follows={}",joint,side,seam.size(),
                    upperSkinned?upper:lowerSkinned?lower:"none");
        }
            if(automatic&&parts.containsKey("head")&&parts.containsKey("torso_upper"))
            {
                var p=parts.get("head");float[] weights=new float[p.vertices().length/stride];
                for(int i=0;i<weights.length;i++)
                {
                    float y=p.vertices()[i*stride+1]+p.pivotY(),z=p.vertices()[i*stride+2]+p.pivotZ();
                    float blend=Math.max(0,Math.min(1,(p.pivotY()+1.5F-y)/7F));
                    if(y>p.pivotY()-3&&z<-6)blend=0; // Helmet and new jaw stay rigid; only the neck sleeve bends.
                    weights[i]=blend*blend*(3-2*blend);
                }
                mergeJointSkin(result,"head",p,"torso_upper",weights,p.vertices().clone());
            }
            return Map.copyOf(result);
    }

    private static void mergeJointSkin(Map<String,JointSkin> result,String name,MeshPart part,String other,float[] weights,float[] rest)
    {
        var previous=result.get(name);
        if(previous==null){result.put(name,new JointSkin(other,weights,rest,rest.clone()));return;}
        Map<String,float[]> all=new java.util.TreeMap<>();int count=weights.length;
        if(previous.influences().isEmpty())
        {
            all.put(previous.other(),previous.weights().clone());float[] own=new float[count];for(int i=0;i<count;i++)own[i]=1-previous.weights()[i];all.put(name,own);
        }
        else previous.influences().forEach((n,w)->all.put(n,w.clone()));
        float[] own=all.get(name),added=all.computeIfAbsent(other,n->new float[count]);
        for(int i=0;i<count;i++){float take=Math.min(own[i],weights[i]);own[i]-=take;added[i]+=take;}
        result.put(name,new JointSkin("",new float[0],rest,rest.clone(),Map.copyOf(all)));
    }

    /** A weld whose vertices copy the skinned neighbour's weights at their nearest shared point. */
    private static void mergeFollowingSkin(Map<String,JointSkin> result,String name,float[] weights,float[] rest,int[] source,Map<String,float[]> neighbour)
    {
        int count=weights.length;Map<String,float[]> all=new java.util.TreeMap<>();var previous=result.get(name);
        if(previous==null){float[] whole=new float[count];java.util.Arrays.fill(whole,1);all.put(name,whole);}
        else if(previous.influences().isEmpty())
        {
            all.put(previous.other(),previous.weights().clone());float[] rigid=new float[count];for(int i=0;i<count;i++)rigid[i]=1-previous.weights()[i];all.put(name,rigid);
        }
        else previous.influences().forEach((n,w)->all.put(n,w.clone()));
        float[] own=all.get(name);
        for(int i=0;i<count;i++)
        {
            float take=Math.min(own[i],weights[i]);if(take<=0)continue;
            own[i]-=take;
            for(var entry:neighbour.entrySet())
            {
                float share=take*entry.getValue()[source[i]];
                if(share!=0)all.computeIfAbsent(entry.getKey(),n->new float[count])[i]+=share;
            }
        }
        result.put(name,new JointSkin("",new float[0],rest,rest.clone(),Map.copyOf(all)));
    }

    private static GeoBone findBone(GeoBone bone,String name)
    {
        if(bone.getName().equals(name))return bone;
        for(var child:bone.getChildBones()){var found=findBone(child,name);if(found!=null)return found;}
        return null;
    }

    /** Dual-quaternion blending keeps both copies of every seam vertex coincident. */
    private static float[] skinVertices(MeshData mesh,MeshPart part,GeoBone bone)
    {return skinVertices(mesh,part,bone,null);}
    private static float[] skinVertices(MeshData mesh,MeshPart part,GeoBone bone,GeoBone commonAncestor)
    {
        var skin=mesh.joints().get(bone.getName());if(skin==null)return part.vertices();
        if(!skin.influences().isEmpty())return skinAuthored(mesh,part,bone,skin,commonAncestor);
        var root=bone;while(root.getParent()!=null)root=root.getParent();var other=findBone(root,skin.other());if(other==null)return part.vertices();
        var matrix=EvaRigTransforms.model(bone,commonAncestor).invert().mul(EvaRigTransforms.model(other,commonAncestor));
        var q=EvaRigTransforms.rotation(matrix);if(q.w<0)q.mul(-1);
        var dual=new org.joml.Quaternionf(matrix.m30(),matrix.m31(),matrix.m32(),0).mul(q).mul(.5F);
        float[] source=skin.rest(),out=skin.scratch();int stride=mesh.stride();
        for(int vertex=0;vertex<skin.weights().length;vertex++)
        {
            float weight=skin.weights()[vertex];if(weight==0)continue;int i=vertex*stride;
            float rx=q.x*weight,ry=q.y*weight,rz=q.z*weight,rw=1-weight+q.w*weight;
            float inv=1F/(float)Math.sqrt(rx*rx+ry*ry+rz*rz+rw*rw);rx*=inv;ry*=inv;rz*=inv;rw*=inv;
            float dx=dual.x*weight*inv,dy=dual.y*weight*inv,dz=dual.z*weight*inv,dw=dual.w*weight*inv;
            float dot=rx*dx+ry*dy+rz*dz+rw*dw;dx-=rx*dot;dy-=ry*dot;dz-=rz*dot;dw-=rw*dot;
            float tx=2*(-dw*rx+dx*rw-dy*rz+dz*ry),ty=2*(-dw*ry+dx*rz+dy*rw-dz*rx),tz=2*(-dw*rz-dx*ry+dy*rx+dz*rw);
            float x=-(source[i]+part.pivotX())/16,y=(source[i+1]+part.pivotY())/16,z=(source[i+2]+part.pivotZ())/16;
            float ax=2*(ry*z-rz*y),ay=2*(rz*x-rx*z),az=2*(rx*y-ry*x);
            out[i]=-(x+rw*ax+ry*az-rz*ay+tx)*16-part.pivotX();
            out[i+1]=(y+rw*ay+rz*ax-rx*az+ty)*16-part.pivotY();out[i+2]=(z+rw*az+rx*ay-ry*ax+tz)*16-part.pivotZ();
            x=-source[i+5];y=source[i+6];z=source[i+7];ax=2*(ry*z-rz*y);ay=2*(rz*x-rx*z);az=2*(rx*y-ry*x);
            out[i+5]=-(x+rw*ax+ry*az-rz*ay);out[i+6]=y+rw*ay+rz*ax-rx*az;out[i+7]=z+rw*az+rx*ay-ry*ax;
        }
        return out;
    }

    /** Generated bodies can have three-way shoulder/hip junctions. All
     * copies share the complete authored weights, avoiding pairwise tears. */
    private static float[] skinAuthored(MeshData mesh,MeshPart part,GeoBone bone,JointSkin skin,GeoBone commonAncestor)
    {
        var root=bone;while(root.getParent()!=null)root=root.getParent();
        var inverse=EvaRigTransforms.model(bone,commonAncestor).invert();var inverseRotation=EvaRigTransforms.rotation(inverse);int palette=skin.influences().size(),slot=0;
        var sparse=skin.sparse();
        float[][] transforms=new float[palette][8],weights=sparse.paletteWeights;
        int[] stableBones=new int[palette];
        var stableNames=skin.influences().keySet().stream().sorted().toList();
        for(var entry:skin.influences().entrySet())
        {
            var other=findBone(root,entry.getKey());if(other==null)throw new IllegalStateException("Authored seam bone missing: "+entry.getKey());
            var model=EvaRigTransforms.model(other,commonAncestor);
            var bind=skin.inverseBind().get(entry.getKey());if(bind!=null)model.mul(bind);
            var global=EvaRigTransforms.rotation(model);if(global.w<0)global.mul(-1);
            var relative=new Matrix4f(inverse).mul(model);var q=EvaRigTransforms.rotation(relative);
            // All seam copies use the same global quaternion hemisphere.
            // Choosing a separate short arc around each owning part tears
            // three-way junctions when limbs fold past 180 degrees.
            if(q.dot(new org.joml.Quaternionf(inverseRotation).mul(global))<0)q.mul(-1);
            var dual=new org.joml.Quaternionf(relative.m30(),relative.m31(),relative.m32(),0).mul(q).mul(.5F);
            stableBones[slot]=stableNames.indexOf(entry.getKey());
            transforms[slot++]=new float[]{q.x,q.y,q.z,q.w,dual.x,dual.y,dual.z,dual.w};
        }
        float[] rest=skin.rest(),out=skin.scratch();int stride=mesh.stride();
        int[] leaders=sparse.leaders(rest,stride);float[] spins=sparse.spins();
        for(int vertex=0;vertex<rest.length/stride;vertex++)
        {
            int i=vertex*stride,lead=leaders[vertex];
            float rx=0,ry=0,rz=0,rw=0,dx=0,dy=0,dz=0,dw=0;
            if(lead!=vertex)
            {
                // A repeated corner of an already skinned surface point:
                // same position, only its own normal still turns.
                int s=lead*4,j=lead*stride;rx=spins[s];ry=spins[s+1];rz=spins[s+2];rw=spins[s+3];
                out[i]=out[j];out[i+1]=out[j+1];out[i+2]=out[j+2];
                float x=-rest[i+5],y=rest[i+6],z=rest[i+7],ax=2*(ry*z-rz*y),ay=2*(rz*x-rx*z),az=2*(rx*y-ry*x);
                out[i+5]=-(x+rw*ax+ry*az-rz*ay);out[i+6]=y+rw*ay+rz*ax-rx*az;out[i+7]=z+rw*az+rx*ay-ry*ax;
                continue;
            }
            int dominant=sparse.dominant[vertex];
            var reference=transforms[dominant];
            for(int at=sparse.offsets[vertex];at<sparse.offsets[vertex+1];at++)
            {
                float weight=sparse.weights[at];var t=transforms[sparse.slots[at]];
                if(t[0]*reference[0]+t[1]*reference[1]+t[2]*reference[2]+t[3]*reference[3]<0)weight=-weight;
                rx+=t[0]*weight;ry+=t[1]*weight;rz+=t[2]*weight;rw+=t[3]*weight;
                dx+=t[4]*weight;dy+=t[5]*weight;dz+=t[6]*weight;dw+=t[7]*weight;
            }
            float inv=1F/(float)Math.sqrt(rx*rx+ry*ry+rz*rz+rw*rw);rx*=inv;ry*=inv;rz*=inv;rw*=inv;dx*=inv;dy*=inv;dz*=inv;dw*=inv;
            float dot=rx*dx+ry*dy+rz*dz+rw*dw;dx-=rx*dot;dy-=ry*dot;dz-=rz*dot;dw-=rw*dot;
            float tx=2*(-dw*rx+dx*rw-dy*rz+dz*ry),ty=2*(-dw*ry+dx*rz+dy*rw-dz*rx),tz=2*(-dw*rz-dx*ry+dy*rx+dz*rw);
            int s=vertex*4;spins[s]=rx;spins[s+1]=ry;spins[s+2]=rz;spins[s+3]=rw;
            float x=-(rest[i]+part.pivotX())/16,y=(rest[i+1]+part.pivotY())/16,z=(rest[i+2]+part.pivotZ())/16;
            float ax=2*(ry*z-rz*y),ay=2*(rz*x-rx*z),az=2*(rx*y-ry*x);
            out[i]=-(x+rw*ax+ry*az-rz*ay+tx)*16-part.pivotX();out[i+1]=(y+rw*ay+rz*ax-rx*az+ty)*16-part.pivotY();out[i+2]=(z+rw*az+rx*ay-ry*ax+tz)*16-part.pivotZ();
            x=-rest[i+5];y=rest[i+6];z=rest[i+7];ax=2*(ry*z-rz*y);ay=2*(rz*x-rx*z);az=2*(rx*y-ry*x);
            out[i+5]=-(x+rw*ax+ry*az-rz*ay);out[i+6]=y+rw*ay+rz*ax-rx*az;out[i+7]=z+rw*az+rx*ay-ry*ax;
        }
        applyContactCorrective(skin.corrective(),root,out,stride);
        return out;
    }

    /** Pose-space skin correction follows the final local bones, including a
     * saved powerless pose. No new skeleton transform or hand owner is added. */
    private static void applyContactCorrective(ContactCorrective corrective,GeoBone root,float[] vertices,int stride)
    {
        if(corrective==null)return;
        float distance=0;
        for(var entry:corrective.targets().entrySet())
        {
            var driver=findBone(root,entry.getKey());if(driver==null)throw new IllegalStateException("Contact corrective bone missing");
            var actual=new org.joml.Quaternionf().rotationZYX(driver.getRotZ(),driver.getRotY(),driver.getRotX());
            float dot=Math.min(1,Math.abs(actual.dot(entry.getValue())));
            distance=Math.max(distance,2*(float)Math.acos(dot));
        }
        float weight=Math.max(0,1-distance/corrective.activationRadians());weight=weight*weight*(3-2*weight);
        if(weight<=0)return;
        var rows=corrective.sparse();
        for(int i=0;i<rows.length;i+=7)
        {
            int at=(int)rows[i]*stride;
            for(int k=0;k<3;k++){vertices[at+k]+=weight*rows[i+1+k];vertices[at+5+k]+=weight*rows[i+4+k];}
            float x=vertices[at+5],y=vertices[at+6],z=vertices[at+7];float length=(float)Math.sqrt(x*x+y*y+z*z);
            if(length>1e-8F){vertices[at+5]/=length;vertices[at+6]/=length;vertices[at+7]/=length;}
        }
    }

    private record MeshPart(float pivotX, float pivotY, float pivotZ,
                            float[] vertices, float muzzleX,
                            float muzzleY, float muzzleZ,float red,float green,float blue) {}
}
