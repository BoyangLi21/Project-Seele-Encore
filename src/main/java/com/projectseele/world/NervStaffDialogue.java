package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.*;
import com.projectseele.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.phys.*;
import java.util.*;

/** Deterministic dialogue and finite, server-authoritative console requests. */
public final class NervStaffDialogue
{
    public static void say(ServerPlayer player,String name,String line)
    {
        say(player, StaffDialogueCatalogR24.speaker(name), StaffDialogueCatalogR24.component(line));
    }

    public static void say(ServerPlayer player, Component name, Component line)
    {
        // Named characters use chat only. Facility PA is a separate sound circuit.
        player.sendSystemMessage(Component.literal("「").append(name).append("」 ").withStyle(ChatFormatting.AQUA)
                .append(line.copy().withStyle(ChatFormatting.WHITE)));
        PlugCommsR66.heard(player, line);
    }
    public static void reply(ServerPlayer player,NervStaffEntity npc,String line)
    {
        say(player,npc.getName().getString(),line);
        StaffConversationR24.note(player,npc,line);
    }
    public static void greet(ServerPlayer player,NervStaffEntity npc)
    {
        say(player,npc.getName().getString(),StaffDialogueCatalogR24.next(
                player,StaffDialogueCatalogR24.profile(npc),npc.staffRole(),"greeting"));
    }
    public static String commandRefusal(ServerPlayer player,NervStaffEntity npc,String operation)
    {
        if(!authorized(player))return "请先出示 NERV 通行证。";
        return StaffDialogueCatalogR24.next(player,StaffDialogueCatalogR24.profile(npc),npc.staffRole(),"command_denied");
    }
    public static String stage(String value)
    {
        if("SERVICE_HOLD".equals(value))return "机库现场整备待修复";
        EvaFleetSavedData.Phase phase;
        try{phase=EvaFleetSavedData.Phase.valueOf(value);}catch(RuntimeException exception){return "等待状态确认";}
        return switch(phase)
        {
            case PARKED->"机库待命";case BRIDGE_RETRACTING->"收回登机桥";case PLUG_INSERTING->"插入栓接入";
            case PLUG_ABORT_RETURNING,PLUG_ABORT_DOCKED->"中止接入并返回";case PLUG_FAULT->"插入栓故障，等待检修";
            case PLUG_LOCKING->"锁定插入栓";case DRAINING->"排出 LCL";case TO_SILO->"运往发射井";
            case SILO_READY->"发射待命";case DEPLOYED->"已出动";case DESCENDING->"回收下降";
            case TO_HANGAR->"返回机库";case FILLING->"恢复 LCL";case CANCELLED->"任务已取消，原位停止";
        };
    }
    public static Component phaseText(String phase)
    {
        if ("SERVICE_HOLD".equals(phase)) return Component.translatable("hud.projectseele.phase.service_hold");
        try
        {
            return Component.translatable("hud.projectseele.phase." +
                    EvaFleetSavedData.Phase.valueOf(phase).name().toLowerCase(java.util.Locale.ROOT));
        }
        catch (IllegalArgumentException invalid) { return Component.translatable("hud.projectseele.phase.unknown"); }
    }

    public static boolean authorized(ServerPlayer player)
    {
        if(!player.isSpectator()&&com.projectseele.config.SeeleConfig.ALL_PLAYERS_AUTHORIZED.get())return true;
        // R66: an operator still reaches NERV services (radio, recovery, sorties) without a card; only the gates ask everyone.
        return player.createCommandSourceStack().hasPermission(2)||carriesCard(player);
    }
    /**
     * The card lanes of nerv_staff_gate and the MTR barriers marked "pass": "nerv_card" check the card itself: a
     * NERV employee or Dogma card in the inventory or offhand. allPlayersAuthorized opens NERV's services
     * to every player but not these gates (R65 owner: only the gates and the lifts ask for a card; the HQ card lifts
     * already take the swiped Dogma card in hand). Everything else keeps authorized().
     */
    public static boolean carriesCard(ServerPlayer player)
    {
        return java.util.stream.Stream.concat(player.getInventory().items.stream(),player.getInventory().offhand.stream()).anyMatch(s->s.is(ModItems.NERV_EMPLOYEE_CARD.get())||s.is(ModItems.TERMINAL_DOGMA_ACCESS_CARD.get()));
    }
    public static int converse(ServerPlayer player,NervStaffEntity npc,String text)
    {
        if(text.equals("TOPIC:chat"))
        {
            var scene=DialogueContextR66.of(player.serverLevel());
            boolean busy=npc.busy()||scene.contains(DialogueContextR66.MISSION);
            reply(player,npc,StaffDialogueCatalogR24.next(player,StaffDialogueCatalogR24.profile(npc),npc.staffRole(),busy?"chat_busy":"chat_idle",scene));
            return 1;
        }
        if(text.startsWith("ROUTE:"))
        {reply(player,npc,NervWayfindingR24.start(player,text.substring(6)));return 1;}
        if(text.startsWith("CAMPAIGN:"))
        {
            if(!StaffAuthorityR25.allows(npc,"campaign") || !authorized(player))
            {reply(player,npc,"ops.projectseele.nerv.contact_major_katsuragi_or_deputy_commander_fuyutsuki_for");return 0;}
            if(text.startsWith("CAMPAIGN:select:"))
            {
                int result=com.projectseele.event.TvCampaignDirector.select(player,text.substring("CAMPAIGN:select:".length()));
                reply(player,npc,com.projectseele.event.TvCampaignDirector.briefing(player));return result;
            }
            if(text.startsWith("CAMPAIGN:formation:"))
            {
                try
                {
                    String[] fields=text.split(":");if(fields.length!=5||!Set.of("rifle","melee").contains(fields[4]))return 0;
                    var crew=new java.util.ArrayList<com.projectseele.event.TvCampaignDirector.CrewR54>();
                    for(String row:fields[3].split(";"))
                    {
                        String[] choice=row.split(",");if(choice.length!=2||crew.size()>=3)return 0;
                        boolean npcPilot=choice[1].equals("npc");
                        crew.add(new com.projectseele.event.TvCampaignDirector.CrewR54(Integer.parseInt(choice[0]),npcPilot?player.getUUID():java.util.UUID.fromString(choice[1]),npcPilot));
                    }
                    int result=com.projectseele.event.TvCampaignDirector.beginFormationR54(player,fields[2],crew,fields[4].equals("rifle"));
                    reply(player,npc,com.projectseele.event.TvCampaignDirector.briefing(player));return result;
                }
                catch(IllegalArgumentException invalid){reply(player,npc,"ops.projectseele.nerv.invalid_formation_or_pilot_selection_choose_again");return 0;}
            }
            if(text.startsWith("CAMPAIGN:sortie:"))
            {
                try
                {
                    String[] a=text.split(":");if(a.length!=6||!Set.of("human","npc").contains(a[4])||!Set.of("rifle","melee").contains(a[5]))return 0;
                    var missionLevel=com.projectseele.event.TvCampaignDirector.level(player);
                    var ongoing=missionLevel==null?null:TvCampaignSavedData.get(missionLevel);
                    if(ongoing==null||ongoing.active.isEmpty()){if(com.projectseele.event.TvCampaignDirector.select(player,a[2])==0)return 0;}
                    else if(!ongoing.active.equals(a[2])){reply(player,npc,"ops.projectseele.nerv.an_operation_is_already_underway_select_the_current");return 0;}
                    int result=com.projectseele.event.TvCampaignDirector.beginAssigned(player,Integer.parseInt(a[3]),a[4].equals("npc"),a[5].equals("rifle"));
                    reply(player,npc,com.projectseele.event.TvCampaignDirector.briefing(player));return result;
                }
                catch(NumberFormatException error){reply(player,npc,"ops.projectseele.nerv.invalid_unit_number");return 0;}
            }
            int result=switch(text)
            {
                case "CAMPAIGN:begin" -> com.projectseele.event.TvCampaignDirector.begin(player);
                case "CAMPAIGN:cancel" -> com.projectseele.event.TvCampaignDirector.cancel(player);
                default -> 0;
            };
            reply(player,npc,com.projectseele.event.TvCampaignDirector.briefing(player));return result;
        }
        var intent=StaffIntentR24.parse(text);
        switch(intent.kind())
        {
            case CANCEL ->
            {
                boolean recovery=StaffRecoveryR47.cancel(player,intent.unit());
                int result=StaffCommandBookR24.cancel(player,npc,intent.unit());
                if(recovery)reply(player,npc,"ops.projectseele.nerv.further_recovery_orders_are_canceled_machinery_already_moving");
                return recovery?1:result;
            }
            case ACTION ->
            {
                if (intent.subject().startsWith("dogma_"))
                {
                    if (!authorized(player) || !npc.skin().equals("fuyutsuki"))
                    { reply(player, npc, "ops.projectseele.dogma.deputy"); return 0; }
                    String outcome = DogmaInterlocks.order((ServerLevel)npc.level(), intent.subject().equals("dogma_open"));
                    reply(player, npc, outcome);
                    return outcome.equals("ops.projectseele.dogma.unavailable") ? 0 : 1;
                }
                if(intent.subject().startsWith("city_"))
                {
                    if(!authorized(player)||!StaffAuthorityR25.allows(npc,intent.subject()))
                    {reply(player,npc,"ops.projectseele.nerv.deputy_commander_fuyutsuki_controls_the_city_lift_contact");return 0;}
                    if(npc.busy()||StaffCommandBookR24.order(npc)!=null){reply(player,npc,"ops.projectseele.nerv.i_m_still_working_on_the_last_order");return 0;}
                    return beginNativeAction(player,npc,intent.subject(),-1);
                }
                if(intent.subject().equals("board"))
                {reply(player,npc,StaffPilotOrdersR25.request(player,npc,intent.unit()));return 1;}
                if(intent.subject().equals("standby"))
                {reply(player,npc,StaffPilotOrdersR25.returnToStandby(player,npc,intent.unit()));return 1;}
                if(intent.subject().equals("recover"))
                {reply(player,npc,StaffRecoveryR47.request(player,npc,intent.unit()));return StaffRecoveryR47.queuedBy(player,intent.unit())?1:0;}
                if(intent.subject().equals("support"))
                {
                    if(!authorized(player)||!StaffAuthorityR25.allows(npc,"campaign"))
                    {reply(player,npc,"ops.projectseele.nerv.contact_major_katsuragi_or_deputy_commander_fuyutsuki_to");return 0;}
                    if(TvCampaignSavedData.get(player.serverLevel()).active.isEmpty())
                    {reply(player,npc,"ops.projectseele.nerv.no_operation_has_been_accepted_select_a_target");return 0;}
                    return TvSortiesR32.reinforce(player,intent.unit(),true,false);
                }
                return StaffCommandBookR24.request(player,npc,intent.subject(),intent.unit());
            }
            case INVALID -> { reply(player,npc,intent.subject());return 0; }
            case QUERY ->
            {
                var report = Component.empty();
                for(int v=0;v<3;v++)if(intent.unit()<0||intent.unit()==v)
                    {
                        if (!report.getSiblings().isEmpty()) report.append("\n");
                        report.append(Component.translatable("ops.projectseele.un.unit_reply",
                                OperationText.unit(v), OperationText.read(readinessHint(player.serverLevel(), v, "query"))));
                    }
                reply(player,npc,OperationText.encode(report));return 1;
            }
            default ->
            {
                // R66 (owner 12-05): the talk topics (button or typed, "现在状态如何") answer from the live world in one
                // reply. The synch lab's researchers keep their own measuring report, the UN crew their own directions.
                if(intent.kind()==StaffIntentR24.Kind.TOPIC&&PhoneTopicsR66.TOPICS.contains(intent.subject())
                        &&!(intent.subject().equals("directions")&&npc.staffRole().startsWith("un_"))
                        &&!(intent.subject().equals("sync")&&Set.of("r47/experiment/researcher_0","r47/experiment/researcher_1").contains(npc.memberId())))
                {
                    var rows=PhoneTopicsR66.answer(intent.subject(),PhoneTopicsR66.observe(player,npc));
                    if(!rows.isEmpty()){reply(player,npc,OperationText.encode(PhoneTopicsR66.render(rows)));return 1;}
                }
                if(intent.subject().equals("status"))
                {
                    for(int v=0;v<3;v++)
                    {
                        var status=EvaLogisticsDirector.status(player.serverLevel(),v);
                        reply(player,npc,OperationText.format(status.loaded() ? "ops.projectseele.nerv.online" : "ops.projectseele.nerv.offline", OperationText.unit(v), phaseText(status.phase())));
                    }
                    var job=StaffCommandBookR24.order(npc);if(job!=null)reply(player,npc,OperationText.format("ops.projectseele.nerv.current_order", OperationText.unit(job.unit), OperationText.read(job.message)));
                }
                else if(intent.subject().equals("campaign"))
                    reply(player,npc,StaffAuthorityR25.allows(npc,"campaign")
                        ?com.projectseele.event.TvCampaignDirector.briefing(player)
                        :StaffDialogueCatalogR24.next(player,StaffDialogueCatalogR24.profile(npc),npc.staffRole(),"campaign"));
                else if(intent.subject().equals("city"))
                {
                    var origin=IntegratedNervMapBuilder.tokyo3Origin(player.serverLevel());
                    String motion=Tokyo3RetractionDirector.status(player.serverLevel(),origin).motionReport();
                    reply(player,npc,npc.skin().equals("fuyutsuki")
                            ? OperationText.format("ops.projectseele.motion.choice", OperationText.read(motion))
                            : OperationText.format("ops.projectseele.motion.contact", OperationText.read(motion)));
                    if(npc.skin().equals("fuyutsuki"))CityMotionReportsR49.watch(player,npc,origin);
                }
                else if(intent.subject().equals("directions"))
                    reply(player,npc,npc.staffRole().startsWith("un_")
                        ?"去车辆区、航空区或试验机库，请沿人员标线走。滑行道上不要停留。地下总部的路线，要到总部以后才能引导。"
                        :NervWayfindingR24.describe(player));
                else if(intent.subject().equals("sync")&&Set.of("r47/experiment/researcher_0","r47/experiment/researcher_1").contains(npc.memberId()))
                    reply(player,npc,SynchLabDirectorR47.staffReportR47(player,npc.memberId().endsWith("_0")?0:1));
                else reply(player,npc,StaffDialogueCatalogR24.next(player,StaffDialogueCatalogR24.profile(npc),npc.staffRole(),intent.subject()));
                return 1;
            }
        }
    }
    public static String unitName(int variant)
    {return switch(variant){case 0->"零号机";case 1->"初号机";default->"二号机";};}
    public static boolean boarded(ServerLevel level,int variant)
    {
        var unit=EvaLogisticsDirector.canonicalUnit(level,variant);if(unit==null)return false;
        if(unit.getPilotEntity()!=null)return true;
        var plug=EntryPlugDirector.canonical(level,variant);
        return plug!=null&&(plug.getFirstPassenger() instanceof ServerPlayer||plug.getFirstPassenger() instanceof TrainingPilotEntity);
    }
    public static String readinessHint(ServerLevel level,int variant,String operation)
    {
        var status=EvaLogisticsDirector.status(level,variant);
        if(!status.loaded())return "机库那边还没有回应。请稍候，司令。";
        return switch(status.phase())
        {
            case "SERVICE_HOLD" -> "回库记录与现场不一致。请留在插入栓内，下达回收指令以完成机库整备。";
            case "PARKED" -> boarded(level,variant)?"驾驶员已登机，可以开始整备。":"驾驶员还没登机。先进入机库里悬挂的插入栓，再开始整备。";
            case "SILO_READY" -> "机体已到发射台，等待发射命令。";
            case "DEPLOYED" -> "机体已经出动。回收时，请回到本机的地表平台停稳。";
            case "PLUG_FAULT" -> "插入栓接入出了故障。先中止接入，再到机库检查。";
            default -> OperationText.format("ops.projectseele.nerv.wait_phase", phaseText(status.phase()));
        };
    }
    public static int beginNativeAction(ServerPlayer player,NervStaffEntity npc,String op,int variant)
    {
        if(!StaffAuthorityR25.allows(npc,op)||!authorized(player)||npc.busy())return 0;
        BlockPos control=NervOperationsConsole.staffControl(player.serverLevel(),op,variant);
        var controlBlock=control==null?null:player.serverLevel().getBlockState(control).getBlock();boolean deck=controlBlock instanceof DeckConsoleBlockR66;
        if(!deck&&!(controlBlock instanceof ButtonBlock)){reply(player,npc,"ops.projectseele.nerv.the_console_buttons_are_unavailable");return 0;}
        BlockPos approach=deck?deckApproach(npc,control,op,variant):approach(npc,control,op.startsWith("city_"));
        if(approach==null){reply(player,npc,"ops.projectseele.nerv.something_is_blocking_the_console_i_can_t");return 0;}
        if(op.startsWith("city_"))
        {
            npc.begin(player.getUUID(),op,variant,control,approach);
            reply(player,npc,op.equals("city_rise") ? "ops.projectseele.motion.requested_rise" : "ops.projectseele.motion.requested_lower");return 1;
        }
        EvaLogisticsDirector.loadControlTarget(player.serverLevel(),variant);
        npc.begin(player.getUUID(),op,variant,control,approach);reply(player,npc,OperationText.format(op.equals("prepare") ? "ops.projectseele.nerv.prepare" : op.equals("launch") ? "ops.projectseele.nerv.launch" : "ops.projectseele.nerv.recover", OperationText.unit(variant)));return 1;
    }
    /**
     * R66: where to stand to press a key of the rebuilt bridge: on the operator's side of the desk, the key within
     * reach, and nothing but the bridge's own desks and seats between the eye and the key.
     */
    private static BlockPos deckApproach(NervStaffEntity npc,BlockPos console,String op,int variant)
    {
        var level=(ServerLevel)npc.level();var state=level.getBlockState(console);
        if(!(state.getBlock() instanceof DeckConsoleBlockR66 block)||block.part()==null)return null;
        var key=block.part().control(NervOperationsConsole.staffControlId(level,op,variant));if(key==null)return null;
        Vec3 contact=block.keyPoint(state,console,key);
        Vec3 inward=Vec3.atLowerCornerOf(state.getValue(DeckConsoleBlockR66.FACING).getOpposite().getNormal());
        List<BlockPos> options=new ArrayList<>();
        for(BlockPos p:BlockPos.betweenClosed(console.offset(-2,0,-2),console.offset(2,0,2)))
        {
            if(!level.hasChunkAt(p)||level.getBlockState(p.below()).getCollisionShape(level,p.below()).isEmpty())continue;
            if(!level.noCollision(npc,new AABB(p.getX()+.2,p.getY()+.01,p.getZ()+.2,p.getX()+.8,p.getY()+1.8,p.getZ()+.8)))continue;
            Vec3 eye=Vec3.atBottomCenterOf(p).add(0,1.5,0);
            if(eye.distanceToSqr(contact)>6.25||eye.subtract(contact).dot(inward)<.3)continue;
            var hit=level.clip(new net.minecraft.world.level.ClipContext(eye,contact,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,npc));
            if(hit.getType()!=HitResult.Type.MISS&&!(level.getBlockState(hit.getBlockPos()).getBlock() instanceof DeckPartBlockR66))continue;
            options.add(p.immutable());
        }
        options.sort(Comparator.<BlockPos>comparingDouble(p->Vec3.atBottomCenterOf(p).distanceToSqr(contact.x,p.getY(),contact.z)).thenComparingDouble(p->npc.distanceToSqr(Vec3.atBottomCenterOf(p))));
        for(var p:options){var path=npc.getNavigation().createPath(p,0);if(path!=null&&path.canReach())return p;}return null;
    }
    private static BlockPos approach(NervStaffEntity npc,BlockPos button,boolean city)
    {
        var level=(ServerLevel)npc.level();List<BlockPos> options=new ArrayList<>();var buttonState=level.getBlockState(button);
        var facing=buttonState.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
        var normal=switch(buttonState.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE))
        {case FLOOR->net.minecraft.core.Direction.UP;case CEILING->net.minecraft.core.Direction.DOWN;case WALL->facing;};
        Vec3 outward=Vec3.atLowerCornerOf(normal.getNormal());
        Vec3 contact=Vec3.atLowerCornerOf(button).add(buttonState.getShape(level,button).bounds().getCenter());
        for(BlockPos p:BlockPos.betweenClosed(button.offset(-3,-3,-3),button.offset(3,0,3)))
        {
            // City keys sit on a desk. Approach from the posted dais floor,
            // never select the desktop/button as a shorter standing position.
            if(city&&p.getY()!=npc.station().getY())continue;
            if(!level.hasChunkAt(p)||level.getBlockState(p.below()).getCollisionShape(level,p.below()).isEmpty())continue;
            if(!level.noCollision(npc,new AABB(p.getX()+.2,p.getY()+.01,p.getZ()+.2,p.getX()+.8,p.getY()+1.8,p.getZ()+.8)))continue;
            Vec3 eye=Vec3.atBottomCenterOf(p).add(0,1.5,0);
            if(eye.distanceToSqr(contact)>6.25||eye.subtract(contact).dot(outward)<.3)continue;
            var hit=level.clip(new net.minecraft.world.level.ClipContext(eye,contact,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,npc));
            if(hit.getType()!=HitResult.Type.MISS&&!hit.getBlockPos().equals(button))continue;options.add(p.immutable());
        }
        options.sort(Comparator.<BlockPos>comparingDouble(p->Vec3.atBottomCenterOf(p).distanceToSqr(Vec3.atCenterOf(button))).thenComparingDouble(p->npc.distanceToSqr(Vec3.atBottomCenterOf(p))));
        for(var p:options){var path=npc.getNavigation().createPath(p,0);if(path!=null&&path.canReach())return p;}return null;
    }
    public static void tickTask(NervStaffEntity npc,UUID owner,String operation,int variant,BlockPos control,BlockPos approach,int ticks)
    {
        if(operation.startsWith("coord_"))
        {CityCoordinationR44.operatorTick(npc,owner,operation,control,approach,ticks);return;}
        var level=(ServerLevel)npc.level();var player=level.getServer().getPlayerList().getPlayer(owner);
        boolean city=operation.equals("city_rise")||operation.equals("city_lower");
        if(player==null||player.level()!=level||(StaffCommandBookR24.order(npc)==null&&player.distanceToSqr(npc)>48*48&&!(city&&StaffConversationR24.radioAllowed(player)))||!authorized(player)||!StaffAuthorityR25.allows(npc,operation)||ticks>300)
        {
            String reason=player==null||player.level()!=level?"通信断了，操作已经停下。":!authorized(player)||!StaffAuthorityR25.allows(npc,operation)?"通行权限已变更，操作停止。":ticks>300?"没能及时到达控制台，这次操作已取消。":"通信距离太远，操作已取消。";
            if(city&&player!=null)reply(player,npc,reason);
            else StaffCommandBookR24.failed(npc,reason);
            npc.finishTask();return;
        }
        if(!city&&ticks%20==0&&!EvaLogisticsDirector.status(level,variant).loaded())EvaLogisticsDirector.loadControlTarget(level,variant);
        if(npc.distanceToSqr(Vec3.atBottomCenterOf(approach))>.16)
        {
            if(npc.getNavigation().isDone()&&npc.distanceToSqr(Vec3.atBottomCenterOf(approach))<1.2)
                npc.getMoveControl().setWantedPosition(approach.getX()+.5,approach.getY(),approach.getZ()+.5,.65);
            else if(ticks%20==0)npc.getNavigation().moveTo(approach.getX()+.5,approach.getY(),approach.getZ()+.5,.9);
            return;
        }
        npc.getNavigation().stop();npc.getLookControl().setLookAt(control.getX()+.5,control.getY()+.5,control.getZ()+.5,30,30);
        float facing=(float)Math.toDegrees(Math.atan2(-(control.getX()+.5-npc.getX()),control.getZ()+.5-npc.getZ()));
        npc.setYRot(net.minecraft.util.Mth.approachDegrees(npc.getYRot(),facing,18));npc.yBodyRot=npc.getYRot();
        if(Math.abs(net.minecraft.util.Mth.wrapDegrees(facing-npc.getYRot()))>12)return;
        if(!city&&!EvaLogisticsDirector.status(level,variant).loaded()&&ticks<240)return;
        if(!city&&!StaffCommandBookR24.validateAutomatic(npc))return;
        if(!npc.beginPressGesture(control))return;
        var state=level.getBlockState(control);
        // R66: on the rebuilt bridge the order's key is one of several on a console block.
        var deckKey=state.getBlock() instanceof DeckConsoleBlockR66 console&&console.part()!=null?console.part().control(NervOperationsConsole.staffControlId(level,operation,variant)):null;
        if(deckKey!=null?state.getValue(DeckConsoleBlockR66.PRESSED)!=0:!(state.getBlock() instanceof ButtonBlock)||state.getValue(ButtonBlock.POWERED))
        {StaffCommandBookR24.failed(npc,"按键状态已变化，操作未执行。");npc.finishTask();return;}
        npc.pressing();
        // Physical depression and the existing authoritative console dispatcher are
        // separate in the original player interaction hook. Invoke each exactly once.
        if(deckKey==null)state.use(level,player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(control),net.minecraft.core.Direction.UP,control,false));
        boolean handled=deckKey!=null?((DeckConsoleBlockR66)state.getBlock()).press(level,control,state,deckKey,player,true):NervOperationsConsole.handleStaffUse(player,control);
        if(city)
        {
            var result=handled?NervOperationsConsole.lastOutcome(level,player,control):null;
            reply(player,npc,result != null && result.accepted() ? (operation.equals("city_rise") ? "ops.projectseele.motion.accepted_rise" : "ops.projectseele.motion.accepted_lower") : OperationText.format("ops.projectseele.motion.declined", OperationText.read(result == null ? "控制台没有响应。" : result.message())));
            if(result!=null&&result.accepted())CityMotionReportsR49.watch(player,npc,IntegratedNervMapBuilder.tokyo3Origin(level));
            ProjectSeele.LOGGER.info("STAFF CITY actor={} operation={} button={} accepted={}",npc.memberId(),operation,control,result!=null&&result.accepted());
            npc.finishTask();return;
        }
        var status=EvaLogisticsDirector.status(level,variant);
        var outcome=handled?NervOperationsConsole.lastOutcome(level,player,control):null;
        boolean accepted=outcome!=null&&outcome.accepted();
        if(StaffCommandBookR24.order(npc)==null||accepted&&!operation.equals("launch"))
            reply(player,npc,accepted ? OperationText.format("ops.projectseele.un.unit_reply", OperationText.unit(variant), phaseText(status.phase())) : OperationText.format("ops.projectseele.nerv.unavailable", OperationText.read(readinessHint(level, variant, operation))));
        StaffCommandBookR24.pressed(npc,outcome);
        ProjectSeele.LOGGER.info("STAFF CONSOLE actor={} operation={} unit={} button={} requester={} phase={}",npc.memberId(),operation,variant,control,owner,status.phase());npc.finishTask();
    }
    public static void pilot(ServerPlayer player,TrainingPilotEntity pilot)
    {
        say(player,TrainingPilotEntity.pilotName(pilot.getAssignedVariant()),PilotRadioR28.chat(player,pilot));
    }
    private NervStaffDialogue() {}
}
