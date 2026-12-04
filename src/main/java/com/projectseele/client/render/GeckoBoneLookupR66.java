package com.projectseele.client.render;

import com.google.common.collect.MapMaker;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * R66: a baked model's bones by name. GeckoLib finds a bone by walking the whole tree and comparing names, and the
 * pose graph asks for bones by name some hundreds of times a frame for each Unit: 4.0% of the render thread on the
 * combat tour was in that walk. A baked model's tree is made once and never changed (nothing here adds or removes a
 * bone), so each name is looked up once per model; a model baked again on a resource reload is a new object.
 * -Dprojectseele.boneLookupR66=false: the walk, as before.
 */
public final class GeckoBoneLookupR66
{
    private static final boolean ON=!"false".equals(System.getProperty("projectseele.boneLookupR66"));
    /** By the model object itself (a record compares its whole bone list). */
    private static final ConcurrentMap<Object,ConcurrentHashMap<String,Optional<GeoBone>>> BY_MODEL=new MapMaker().weakKeys().makeMap();

    public static boolean on(){return ON;}

    /** What an earlier lookup of this name in this model gave, or null when there was none. */
    public static Optional<GeoBone> known(Object model,String name)
    {
        var names=BY_MODEL.get(model);
        return names==null?null:names.get(name);
    }

    public static void remember(Object model,String name,Optional<GeoBone> found)
    {
        if(found!=null)BY_MODEL.computeIfAbsent(model,made->new ConcurrentHashMap<>()).put(name,found);
    }

    private GeckoBoneLookupR66(){}
}
