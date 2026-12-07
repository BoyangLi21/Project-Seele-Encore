package com.projectseele.client.render;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.NervStaffEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Optional private artist skins, with the actual arm model and stable per-person variants. */
public final class NervStaffSkins
{
    public record Skin(ResourceLocation texture,boolean slim) {}
    private static final Map<String,List<Skin>> CATALOG=new HashMap<>();
    private static boolean loaded;
    /** The bridge's own two operators (tools/build_staff_skins_r66.py): their skins hold their own heads on the
     *  uniform this mod draws. Where the catalog gives the operators other skins, the heads go onto one of those,
     *  so the two wear what the operators around them wear. */
    private static final Set<String> OWN_HEADS=Set.of("saegusa","kuga");
    private static final Map<String,Optional<Skin>> DRESSED=new HashMap<>();
    public static void reset(){loaded=false;CATALOG.clear();DRESSED.clear();}
    private static void load()
    {
        if(loaded)return;loaded=true;var manager=Minecraft.getInstance().getResourceManager();
        var resource=manager.getResource(new ResourceLocation(ProjectSeele.MODID,"staff/skins.json"));if(resource.isEmpty())return;
        try(var reader=new InputStreamReader(resource.get().open(),StandardCharsets.UTF_8))
        {
            var root=JsonParser.parseReader(reader).getAsJsonObject();
            for(var entry:root.entrySet())
            {
                List<Skin> skins=new ArrayList<>();
                for(var row:entry.getValue().getAsJsonArray())
                {
                    var data=row.getAsJsonObject();String path=data.get("texture").getAsString();
                    if(!path.matches("textures/entity/[a-z0-9_]+\\.png"))throw new IllegalArgumentException("Invalid local skin asset path");
                    var texture=new ResourceLocation(ProjectSeele.MODID,path);if(manager.getResource(texture).isEmpty())throw new IllegalArgumentException("Missing artist skin: "+path);
                    skins.add(new Skin(texture,data.has("slim")&&data.get("slim").getAsBoolean()));
                }
                if(skins.isEmpty())throw new IllegalArgumentException("Empty skin collection");CATALOG.put(entry.getKey(),List.copyOf(skins));
            }
            ProjectSeele.LOGGER.info("Private staff skin catalog loaded: {} role/identity collections",CATALOG.size());
        }
        catch(Exception e){CATALOG.clear();ProjectSeele.LOGGER.error("Private staff skin catalog rejected",e);}
    }
    public static Skin forStaff(NervStaffEntity entity)
    {
        load();var skins=CATALOG.getOrDefault("id:"+entity.memberId(),CATALOG.get(entity.skin()));
        if(skins!=null)return skins.get(Math.floorMod(entity.getUUID().hashCode(),skins.size()));
        var own=new Skin(new ResourceLocation(ProjectSeele.MODID,"textures/entity/staff_"+entity.skin()+".png"),Set.of("misato","ritsuko","maya","saegusa").contains(entity.skin()));
        return OWN_HEADS.contains(entity.skin())?dressed(entity,own):own;
    }
    private static Skin dressed(NervStaffEntity entity,Skin own)
    {
        var uniforms=CATALOG.get("operator");if(uniforms==null)return own;
        return DRESSED.computeIfAbsent(entity.skin(),name->
        {
            var uniform=uniforms.get(Math.floorMod(entity.getUUID().hashCode(),uniforms.size()));
            var manager=Minecraft.getInstance().getResourceManager();
            try(var bodyIn=manager.open(uniform.texture());var headIn=manager.open(own.texture());
                var body=NativeImage.read(bodyIn);var head=NativeImage.read(headIn))
            {
                if(body.getWidth()!=64||body.getHeight()!=64||head.getWidth()!=64||head.getHeight()!=64)throw new IllegalArgumentException("not a 64 x 64 skin");
                var image=new NativeImage(64,64,true);image.copyFrom(body);
                // the head and its outer layer are the sheet's top sixteen rows
                for(int y=0;y<16;y++)for(int x=0;x<64;x++)image.setPixelRGBA(x,y,head.getPixelRGBA(x,y));
                var id=new ResourceLocation(ProjectSeele.MODID,"staff_dressed/"+name);
                Minecraft.getInstance().getTextureManager().register(id,new DynamicTexture(image));
                return Optional.of(new Skin(id,uniform.slim()));
            }
            catch(Exception e){ProjectSeele.LOGGER.error("Operator {} keeps the mod's own uniform",name,e);return Optional.<Skin>empty();}
        }).orElse(own);
    }
    private NervStaffSkins() {}
}
