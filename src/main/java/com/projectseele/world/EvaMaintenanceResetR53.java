package com.projectseele.world;

import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator reset waits for the installed world instead of dropping the command. */
@Mod.EventBusSubscriber(modid="projectseele")
public final class EvaMaintenanceResetR53
{
    private static final Map<ServerLevel,Map<Integer,CommandSourceStack>> PENDING=new WeakHashMap<>();
    /** R66: resets waiting for an unloaded Unit, plug, pilot or transport to load where it was last saved away. */
    private static final Map<ServerLevel,Map<Integer,Loading>> LOADING=new WeakHashMap<>();
    private record Loading(CommandSourceStack source,long deadline){}
    static final int LOAD_WAIT_TICKS=600;
    private EvaMaintenanceResetR53() {}

    public static int request(CommandSourceStack source,ServerLevel level,int requested)
    {
        int accepted=0;
        for(int variant=0;variant<3;variant++)
        {
            if(requested>=0&&requested!=variant)continue;
            if(NervRouteRuntimeR52.controllerLoadedR52(level)&&NervRouteRuntimeR52.ready(level))
            {
                try { reset(source,level,variant);accepted++;continue; }
                catch(IllegalStateException held)
                {
                    if(awaitLoad(source,level,variant,held.getMessage()))accepted++;
                    else source.sendFailure(Component.literal(held.getMessage()));
                    continue;
                }
            }
            PENDING.computeIfAbsent(level,l->new LinkedHashMap<>()).put(variant,source);accepted++;
        }
        if(PENDING.containsKey(level))source.sendSuccess(()->Component.translatable("message.projectseele.maintenance.queued"),false);
        return accepted;
    }
    private static void reset(CommandSourceStack source,ServerLevel level,int variant)
    {
        EvaLogisticsDirector.forceReset(level,variant);
        source.sendSuccess(()->Component.literal(String.format(Locale.ROOT,"EVA-%02d 已复位：插入栓、驾驶员、登机桥和运输任务同步恢复。",variant)),false);
    }
    /**
     * An original actor is not loaded (the owner's Yashima Units stayed on the summit after he left): load the places
     * where the Units and their kit were last saved away and try again each second for half a minute.
     */
    private static boolean awaitLoad(CommandSourceStack source,ServerLevel level,int variant,String refusal)
    {
        if(!UnitWhereaboutsR66.notLoaded(refusal))return false;
        var asked=UnitWhereaboutsR66.loadMissing(level);
        // R66: a destroyed original being rebuilt has already asked for its bay, standby and carrier frame.
        boolean rebuilding=DestroyedOriginalsR66.loading(refusal);
        if(asked.isEmpty()&&!rebuilding)return false;
        LOADING.computeIfAbsent(level,l->new LinkedHashMap<>()).put(variant,new Loading(source,level.getGameTime()+LOAD_WAIT_TICKS));
        if(asked.isEmpty())
        {
            source.sendSuccess(()->Component.literal(String.format(Locale.ROOT,"EVA-%02d：%s。",variant,refusal)),false);
            return true;
        }
        var first=asked.get(0);
        source.sendSuccess(()->Component.literal(String.format(Locale.ROOT,"EVA-%02d：%s。正在载入机体和装备最后停放的 %d 处位置（如 %d, %d, %d），载入后自动复位。",
                variant,refusal,asked.size(),first.getX(),first.getY(),first.getZ())),false);
        return true;
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END||event.getServer().getTickCount()%20!=0)return;
        for(var level:event.getServer().getAllLevels())
        {
            var loading=LOADING.get(level);
            if(loading!=null)
            {
                for(var entry:new ArrayList<>(loading.entrySet()))
                {
                    UnitWhereaboutsR66.loadMissing(level);
                    try { reset(entry.getValue().source(),level,entry.getKey());loading.remove(entry.getKey()); }
                    catch(IllegalStateException held)
                    {
                        if(UnitWhereaboutsR66.notLoaded(held.getMessage())&&level.getGameTime()<entry.getValue().deadline())continue;
                        entry.getValue().source().sendFailure(Component.translatable("message.projectseele.eva_maintenance_reset_r53.reset_incomplete_s", com.projectseele.world.OperationText.read(held.getMessage())));
                        loading.remove(entry.getKey());
                    }
                }
                if(loading.isEmpty())LOADING.remove(level);
            }
            var pending=PENDING.get(level);
            if(pending==null||!NervRouteRuntimeR52.controllerLoadedR52(level)||!NervRouteRuntimeR52.ready(level))continue;
            for(var entry:new ArrayList<>(pending.entrySet()))
            {
                try { reset(entry.getValue(),level,entry.getKey()); }
                catch(IllegalStateException held) { entry.getValue().sendFailure(Component.translatable("message.projectseele.eva_maintenance_reset_r53.reset_incomplete_s", com.projectseele.world.OperationText.read(held.getMessage()))); }
                pending.remove(entry.getKey());
            }
            if(pending.isEmpty())PENDING.remove(level);
        }
    }
}
