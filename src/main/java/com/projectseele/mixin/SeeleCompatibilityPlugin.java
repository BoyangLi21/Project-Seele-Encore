package com.projectseele.mixin;

import java.util.*;
import com.projectseele.compat.CityUnionActivationR45;
import com.projectseele.compat.CityUnionPortableBootstrapR45;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.extensibility.*;

/** Keep optional-mod client receivers out of dedicated-server verification. */
public final class SeeleCompatibilityPlugin implements IMixinConfigPlugin
{
    private Boolean cityAbiAccepted;
    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig(){return null;}
    @Override public boolean shouldApplyMixin(String target,String mixin)
    {
        // Lockstep film capture: not even woven in without -Dprojectseele.cinema (read here, not via CinemaClock,
        // which belongs to the game's class loader).
        if(mixin.contains(".Cinema"))return FMLLoader.getDist()==Dist.CLIENT
                &&!System.getProperty("projectseele.cinema","").isBlank();
        if(mixin.endsWith("client.MtrRailMathCacheR51Mixin"))return FMLLoader.getDist()==Dist.CLIENT
                &&com.projectseele.compat.MtrRailMathCompatibilityR51.accepted(getClass().getClassLoader());
        if(mixin.endsWith("CreateContraptionFlagsMixin"))return createFlagsAbi();
        if(mixin.contains("client.YashimaBlackout"))return blackoutAbiR64(mixin);
        if(mixin.endsWith("client.DhGeoFrontFarViewR65Mixin"))return geofrontFarViewAbiR65();
        if(mixin.endsWith("client.MtrBenchR65Mixin")||mixin.endsWith("client.AreaMapWriterMixin"))return shadowedFieldsR66(mixin);
        if (!mixin.endsWith("CityExactUnionCreateMixinR45") && !mixin.endsWith("CitySavedOwnerUnionMixinR45")) return true;
        if (!CityUnionPortableBootstrapR45.requested()) return false;
        if(cityAbiAccepted!=null)return cityAbiAccepted;
        // Inspect the actual producer contract without initializing Create or
        // comparing mapped/native class bytes to historical QA resources.
        try
        {
            ClassNode base=readCityClass("Contraption"),owner=readCityClass("AbstractContraptionEntity");
            String level="Lnet/minecraft/world/level/Level;",nbt="Lnet/minecraft/nbt/CompoundTag;";
            MethodNode supplier=method(base,"lambda$gatherBBsOffThread$24","()Ljava/util/List;");
            boolean accepted=supplier!=null && method(base,"getBlocks","()Ljava/util/Map;")!=null
                    && method(base,"readNBT","("+level+nbt+"Z)V")!=null
                    && method(base,"writeNBT","(Z)"+nbt)!=null
                    && method(base,"gatherBBsOffThread","()V")!=null
                    && field(base,"blocks","Ljava/util/Map;")
                    && field(base,"collisionLevel","Lcom/simibubi/create/content/contraptions/ContraptionWorld;")
                    && field(base,"simplifiedEntityColliderProvider","Ljava/util/concurrent/CompletableFuture;")
                    && originalShapeBody(supplier)
                    && hasCall(method(owner,"readAdditional","("+nbt+"Z)V"),
                       "com/simibubi/create/content/contraptions/Contraption","fromNBT","("+level+nbt+"Z)Lcom/simibubi/create/content/contraptions/Contraption;");
            var resource=getClass().getClassLoader().getResource("com/simibubi/create/content/contraptions/Contraption.class");
            CityUnionActivationR45.backendAbi(String.valueOf(resource),accepted,
                    accepted?"Actual complete input/OR supplier, NBT ownership and future ABI accepted":"Actual Create input/OR/future ABI differs; original implementation retained");
            return cityAbiAccepted=accepted;
        }
        catch (Exception unavailable) { CityUnionActivationR45.backendAbi("",false,unavailable.toString());return cityAbiAccepted=false; }
    }
    /** The flag map and its reader as Create 6.0.8 declares them; any other shape keeps Create's own map. */
    private boolean createFlagsAbi()
    {
        try
        {
            ClassNode base=readCityClass("Contraption");
            return field(base,"isLegacy","Lit/unimi/dsi/fastutil/objects/Object2BooleanMap;")
                    &&method(base,"readBlocksCompound","(Lnet/minecraft/nbt/Tag;Lnet/minecraft/world/level/Level;Z)V")!=null;
        }
        catch(Exception absent){return false;}
    }
    /**
     * R64 blackout: a hook into another mod is applied only where that mod's class has the members the hook names, as
     * the installed Embeddium 0.3.31, Oculus 1.8.0 and Distant Horizons 2.3.4 have them. Any other shape keeps that
     * mod's own drawing (the blackout then shows less), and nothing fails to load.
     */
    private boolean blackoutAbiR64(String mixin)
    {
        try
        {
            String tint="Lnet/minecraft/world/level/BlockAndTintGetter;",state="Lnet/minecraft/world/level/block/state/BlockState;";
            if(mixin.endsWith("YashimaBlackoutEmbeddiumR64Mixin"))
            {
                ClassNode c=readClass("me/jellysquid/mods/sodium/client/model/light/data/LightDataAccess");
                return c!=null&&field(c,"world",tint)&&method(c,"compute","(III)I")!=null
                        &&method(c,"packBL","(I)I")!=null&&method(c,"unpackBL","(I)I")!=null&&method(c,"unpackSL","(I)I")!=null
                        &&method(c,"packLU","(I)I")!=null&&method(c,"unpackLU","(I)I")!=null
                        &&method(c,"packEM","(Z)I")!=null&&method(c,"unpackEM","(I)Z")!=null;
            }
            if(mixin.endsWith("YashimaBlackoutEmbeddiumBlockR64Mixin"))
            {
                ClassNode c=readClass("me/jellysquid/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderContext");
                return c!=null&&field(c,"localSlice",tint)&&method(c,"update","(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;"+state
                        +"Lnet/minecraft/client/resources/model/BakedModel;JLnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V")!=null;
            }
            if(mixin.endsWith("YashimaBlackoutOculusR64Mixin"))
            {
                ClassNode c=readClass("net/irisshaders/iris/compat/sodium/impl/block_context/BlockContextHolder");
                return c!=null&&field(c,"blockId","S")&&field(c,"lightValue","B")&&method(c,"set","("+state+"SB)V")!=null;
            }
            if(mixin.endsWith("YashimaBlackoutDhR64Mixin"))
            {
                ClassNode c=readClass("com/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder");
                return c!=null&&method(c,"addQuadUp","(SSSSSIBBB)V")!=null&&method(c,"addQuadDown","(SSSSSIBBB)V")!=null
                        &&method(c,"addQuadAdj","(Lcom/seibel/distanthorizons/core/enums/EDhDirection;SSSSSIBBB)V")!=null;
            }
            if(mixin.endsWith("YashimaBlackoutDhTreeR64Mixin"))
            {
                ClassNode c=readClass("com/seibel/distanthorizons/core/render/LodQuadTree");
                ClassNode node=readClass("com/seibel/distanthorizons/core/util/objects/quadTree/QuadNode");
                ClassNode tree=readClass("com/seibel/distanthorizons/core/util/objects/quadTree/QuadTree");
                return c!=null&&node!=null&&tree!=null&&field(c,"treeReadWriteLock","Ljava/util/concurrent/locks/ReentrantLock;")
                        &&method(c,"reloadPos","(J)V")!=null&&field(node,"sectionPos","J")&&method(tree,"nodeIterator","()Ljava/util/Iterator;")!=null;
            }
            return true;
        }
        catch(Exception unreadable){return false;}
    }
    /** R65 GeoFront far view: Distant Horizons' per-frame entry points as 2.3.4 has them; any other shape draws as before. */
    private boolean geofrontFarViewAbiR65()
    {
        try
        {
            ClassNode c=readClass("com/seibel/distanthorizons/core/api/internal/ClientApi");
            ClassNode gl=readClass("com/seibel/distanthorizons/core/render/glObject/GLProxy");
            String levelMats="(Lcom/seibel/distanthorizons/core/wrapperInterfaces/world/IClientLevelWrapper;Lcom/seibel/distanthorizons/core/util/math/Mat4f;Lcom/seibel/distanthorizons/core/util/math/Mat4f;F)V";
            String fade="(Lcom/seibel/distanthorizons/core/util/math/Mat4f;Lcom/seibel/distanthorizons/core/util/math/Mat4f;FLcom/seibel/distanthorizons/core/wrapperInterfaces/world/IClientLevelWrapper;)V";
            return c!=null&&method(c,"renderLods",levelMats)!=null&&method(c,"renderDeferredLodsForShaders",levelMats)!=null
                    &&method(c,"renderFade",fade)!=null&&method(c,"renderFadeOpaque",fade)!=null
                    // the queued GL work the skipped passes would have run (GeoFrontDomeFarViewR65.runDistantHorizonsTasks)
                    &&gl!=null&&method(gl,"getInstance","()Lcom/seibel/distanthorizons/core/render/glObject/GLProxy;")!=null
                    &&method(gl,"runRenderThreadTasks","()V")!=null;
        }
        catch(Exception unreadable){return false;}
    }
    /**
     * R66: hooks that shadow another mod's fields fail the whole load when that mod renames one, which require = 0 does
     * not cover. Apply them only where the installed MTR 4.0.5 and Xaero's World Map 1.47.0 have every member they name.
     */
    private boolean shadowedFieldsR66(String mixin)
    {
        try
        {
            if(mixin.endsWith("MtrBenchR65Mixin"))
            {
                ClassNode c=readClass("org/mtr/mod/client/VehicleRidingMovement");
                return c==null||field(c,"ridingVehicleX","D")&&field(c,"ridingVehicleY","D")&&field(c,"ridingVehicleZ","D")
                        &&field(c,"ridingVehicleId","J")&&field(c,"ridingVehicleCarNumber","I")&&field(c,"isOnGangway","Z")
                        &&method(c,"sendUpdate","(Z)V")!=null;
            }
            ClassNode c=readClass("xaero/map/MapWriter");
            return c==null||field(c,"writingLayer","I")&&field(c,"startTileChunkX","I")&&field(c,"startTileChunkZ","I")
                    &&field(c,"X","I")&&field(c,"Z","I")&&field(c,"insideX","I")&&field(c,"insideZ","I");
        }
        catch(Exception unreadable){return false;}
    }
    /** Another mod's class as it is installed, read without loading it; null when that mod is not there. */
    private ClassNode readClass(String internalName)throws Exception
    {
        try(var stream=getClass().getClassLoader().getResourceAsStream(internalName+".class"))
        {
            if(stream==null)return null;
            var node=new ClassNode();new ClassReader(stream).accept(node,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return node;
        }
    }
    private ClassNode readCityClass(String name)throws Exception
    {
        try(var stream=getClass().getClassLoader().getResourceAsStream("com/simibubi/create/content/contraptions/"+name+".class"))
        {
            if(stream==null)throw new IllegalStateException("Create producer absent: "+name);
            var node=new ClassNode();new ClassReader(stream).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return node;
        }
    }
    private static MethodNode method(ClassNode c,String name,String desc)
    {for(var m:c.methods)if(m.name.equals(name)&&m.desc.equals(desc))return m;return null;}
    private static boolean field(ClassNode c,String name,String desc)
    {return c.fields.stream().anyMatch(f->f.name.equals(name)&&f.desc.equals(desc));}
    private static boolean hasCall(MethodNode m,String owner,String name,String desc)
    {
        if(m==null)return false;
        for(var i:m.instructions)if(i instanceof MethodInsnNode call&&call.owner.equals(owner)&&call.name.equals(name)&&call.desc.equals(desc))return true;
        return false;
    }
    private static boolean originalShapeBody(MethodNode supplier)
    {
        String shapes="net/minecraft/world/phys/shapes/",shape="L"+shapes+"VoxelShape;";
        Map<String,String> names=Map.of("m_83040_","empty","m_82749_","empty","m_60742_","getCollisionShape",
                "m_83281_","isEmpty","m_83216_","move","m_83148_","joinUnoptimized","m_83296_","optimize","m_83299_","toAabbs");
        Set<String> required=new HashSet<>(List.of("empty_shape","context_empty","actual_block_shape","isEmpty","move","joinUnoptimized","optimize","toAabbs","OR","view","original_map"));
        for(var instruction:supplier.instructions)
        {
            if(instruction instanceof FieldInsnNode f)
            {
                if(f.owner.equals(shapes+"BooleanOp"))
                {
                    if(!f.name.equals("OR")&&!f.name.equals("f_82695_"))return false;
                    required.remove("OR");
                }
                if(f.name.equals("collisionLevel"))required.remove("view");
                if(f.owner.equals("com/simibubi/create/content/contraptions/Contraption")&&f.name.equals("blocks")&&f.desc.equals("Ljava/util/Map;"))required.remove("original_map");
            }
            if(!(instruction instanceof MethodInsnNode c))continue;
            String name=names.getOrDefault(c.name,c.name);
            if(c.owner.equals(shapes+"Shapes"))
            {
                if(name.equals("empty")&&c.desc.equals("()"+shape))required.remove("empty_shape");
                else if(name.equals("joinUnoptimized")&&c.desc.equals("("+shape+shape+"L"+shapes+"BooleanOp;)"+shape))required.remove("joinUnoptimized");
                else return false;
            }
            else if(c.owner.equals(shapes+"CollisionContext"))
            {if(!name.equals("empty"))return false;required.remove("context_empty");}
            else if(c.owner.equals(shapes+"VoxelShape"))
            {if(!Set.of("isEmpty","move","optimize","toAabbs").contains(name))return false;required.remove(name);}
            else if(c.owner.equals("net/minecraft/world/level/block/state/BlockState")&&name.equals("getCollisionShape")
                    &&c.desc.equals("(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;L"+shapes+"CollisionContext;)"+shape))required.remove("actual_block_shape");
        }
        return required.isEmpty();
    }
    private static void guardDhUnloadedLevelLogoutR53(ClassNode node)
    {
        String world="com/seibel/distanthorizons/core/world/AbstractDhServerWorld";
        String level="com/seibel/distanthorizons/core/level/AbstractDhServerLevel";
        String wrapper="Lcom/seibel/distanthorizons/core/wrapperInterfaces/misc/IServerPlayerWrapper;";
        String removeDesc="("+wrapper+")V";
        var remove=method(node,"removePlayer",removeDesc);
        var code=new ArrayList<AbstractInsnNode>();
        if(remove!=null)for(var instruction:remove.instructions)if(instruction.getOpcode()>=0)code.add(instruction);
        // Match the installed DH 2.3.4-b producer, retaining the original
        // invocation and the following player-state cleanup without reflection.
        if(!node.name.equals(world)||code.size()!=11
            ||!(code.get(3) instanceof MethodInsnNode lookup)||lookup.getOpcode()!=Opcodes.INVOKEVIRTUAL
            ||!lookup.owner.equals(world)||!lookup.name.equals("getLevel")
            ||!lookup.desc.equals("(Lcom/seibel/distanthorizons/core/wrapperInterfaces/world/ILevelWrapper;)L"+level+";")
            ||!(code.get(4) instanceof VarInsnNode player)||player.getOpcode()!=Opcodes.ALOAD||player.var!=1
            ||!(code.get(5) instanceof MethodInsnNode call)||call.getOpcode()!=Opcodes.INVOKEVIRTUAL
            ||!call.owner.equals(level)||!call.name.equals("removePlayer")||!call.desc.equals(removeDesc)
            ||!(code.get(6) instanceof VarInsnNode self)||self.getOpcode()!=Opcodes.ALOAD||self.var!=0
            ||!(code.get(9) instanceof MethodInsnNode unregister)||unregister.getOpcode()!=Opcodes.INVOKEVIRTUAL
            ||!unregister.owner.equals("com/seibel/distanthorizons/core/multiplayer/server/ServerPlayerStateManager")
            ||!unregister.name.equals("unregisterLeftPlayer")||!unregister.desc.equals(removeDesc)
            ||code.get(10).getOpcode()!=Opcodes.RETURN)
            throw new IllegalStateException("DH optional logout compatibility: installed removePlayer contract changed");
        var present=new LabelNode();var cleanup=new LabelNode();var guard=new InsnList();
        guard.add(new InsnNode(Opcodes.DUP));guard.add(new JumpInsnNode(Opcodes.IFNONNULL,present));
        guard.add(new InsnNode(Opcodes.POP));guard.add(new JumpInsnNode(Opcodes.GOTO,cleanup));
        guard.add(present);guard.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{level}));
        remove.instructions.insert(code.get(3),guard);
        var continuation=new InsnList();continuation.add(cleanup);continuation.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
        remove.instructions.insertBefore(code.get(6),continuation);
        remove.maxStack=Math.max(remove.maxStack,2);
    }
    /**
     * DhMeshBuildR66Mixin: makeAdjVerticalQuad works out the light between a layer's bottom (local 6) and top (local 13)
     * from every point of the neighbour column (locals 15 count, 16 index), and walks each of them from its bottom to its
     * top and on to the next one above. The points are brought down to those beside the layer (DhNeighbourWalkR66) and the
     * walks to its height. The second getYMax, a cave culling test, keeps the real height.
     */
    private static void clipDhNeighbourWalkR66(ClassNode node)
    {
        String data="com/seibel/distanthorizons/core/util/RenderDataPointUtil",view="com/seibel/distanthorizons/core/dataObjects/render/columnViews/ColumnArrayView";
        MethodNode walk=null;
        for(var m:node.methods)if(m.name.equals("makeAdjVerticalQuad"))walk=m;
        var bottoms=new ArrayList<MethodInsnNode>();var tops=new ArrayList<MethodInsnNode>();
        AbstractInsnNode count=null,start=null;
        if(walk!=null)for(var i:walk.instructions)
        {
            if(i instanceof MethodInsnNode c&&c.owner.equals(data)&&c.desc.equals("(J)S"))
            {if(c.name.equals("getYMin"))bottoms.add(c);else if(c.name.equals("getYMax"))tops.add(c);}
            if(i instanceof MethodInsnNode c&&c.owner.equals(view)&&c.name.equals("size")&&c.getNext() instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ISTORE&&v.var==15)count=c;
            if(start==null&&i.getOpcode()==Opcodes.ICONST_0&&i.getNext() instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ISTORE&&v.var==16)start=i;
        }
        if(walk==null||!walk.desc.equals("(Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder;L"+view
                +";ZILcom/seibel/distanthorizons/core/enums/EDhDirection;SSSSSIBB)V")
                ||bottoms.size()!=2||tops.size()!=2||count==null||start==null)
        {
            System.getLogger("Project SEELE compatibility").log(System.Logger.Level.WARNING,"Distant Horizons' mesh builder differs from 2.3.4; its own neighbour walk stays");
            return;
        }
        walk.instructions.insert(bottoms.get(0),bound(6,"max"));
        var top=bound(6,"max");top.add(bound(13,"min"));
        walk.instructions.insert(tops.get(0),top);
        walk.instructions.insert(bottoms.get(1),bound(13,"min"));
        var end=points(view,"end",6);end.insert(new InsnNode(Opcodes.POP));  // the view size() was called on
        walk.instructions.insert(count,end);walk.instructions.remove(count);
        walk.instructions.insert(start,points(view,"first",13));walk.instructions.remove(start);
        walk.maxStack+=4;
    }
    private static InsnList points(String view,String pick,int local)
    {
        var code=new InsnList();
        code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new FieldInsnNode(Opcodes.GETFIELD,view,"data","Lit/unimi/dsi/fastutil/longs/LongArrayList;"));
        code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new FieldInsnNode(Opcodes.GETFIELD,view,"offset","I"));
        code.add(new VarInsnNode(Opcodes.ALOAD,1));code.add(new FieldInsnNode(Opcodes.GETFIELD,view,"size","I"));
        code.add(new VarInsnNode(Opcodes.ILOAD,local));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"com/projectseele/client/DhNeighbourWalkR66",pick,"(Lit/unimi/dsi/fastutil/longs/LongArrayList;III)I",false));
        return code;
    }
    private static InsnList bound(int local,String pick)
    {
        var code=new InsnList();code.add(new VarInsnNode(Opcodes.ILOAD,local));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"java/lang/Math",pick,"(II)I",false));return code;
    }
    @Override public void acceptTargets(Set<String> own,Set<String> others) {}
    @Override public List<String> getMixins(){return null;}
    @Override public void preApply(String name,ClassNode node,String mixin,IMixinInfo info) {}
    @Override public void postApply(String name,ClassNode node,String mixin,IMixinInfo info)
    {
        if(mixin.endsWith("DhServerLogoutR53Mixin"))
        {guardDhUnloadedLevelLogoutR53(node);return;}
        if(mixin.endsWith("client.DhMeshBuildR66Mixin"))
        {clipDhNeighbourWalkR66(node);return;}
        if(mixin.endsWith("client.MtrRailMathCacheR51Mixin"))
        {com.projectseele.compat.MtrRailMathCompatibilityR51.apply(node);return;}
        CityUnionActivationR45.applied(mixin);
        if(FMLLoader.getDist()!=Dist.DEDICATED_SERVER||!name.equals("com.solvane.grandpiano.network.PianoSyncPacket"))return;
        int changed=0;
        for(var method:node.methods)
        {
            if(!method.name.equals("lambda$handle$0")||!method.desc.equals("(Lcom/solvane/grandpiano/network/PianoSyncPacket;)V"))continue;
            // This is solely the PLAY_TO_CLIENT receiver's queued lambda.
            // Its encoder, decoder, discriminator and server key handling stay
            // intact. The original body is retained on every physical client.
            method.instructions.clear();method.instructions.add(new InsnNode(Opcodes.RETURN));
            method.tryCatchBlocks.clear();if(method.localVariables!=null)method.localVariables.clear();
            method.visibleLocalVariableAnnotations=null;method.invisibleLocalVariableAnnotations=null;
            method.maxLocals=1;method.maxStack=0;changed++;
        }
        if(changed!=1)throw new IllegalStateException("Pinned piano receiver contract changed");
        System.getLogger("Project SEELE compatibility").log(System.Logger.Level.INFO,"Piano 1.0.0 client-only sync receiver stripped on dedicated server; wire protocol retained");
    }
}
