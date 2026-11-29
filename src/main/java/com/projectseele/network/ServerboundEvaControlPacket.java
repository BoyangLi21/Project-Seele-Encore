package com.projectseele.network;

import com.projectseele.world.OperationText;
import java.util.function.Supplier;

import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.NervArmamentStationEntity;
import com.projectseele.world.EvaPilotResolver;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * Pilot input from the entry plug. The server validates that the sender is
 * actually riding a Unit before dispatching — clients are never trusted.
 */
public class ServerboundEvaControlPacket
{
    public static final int ACTION_CYCLE_WEAPON = 0;
    public static final int ACTION_TOGGLE_AT_FIELD = 1;
    public static final int ACTION_MELEE = 2;
    public static final int ACTION_CHARGE_START = 3;
    public static final int ACTION_CHARGE_STOP = 4;
    public static final int ACTION_SMASH = 5;
    public static final int ACTION_CROUCH_START = 6;
    public static final int ACTION_CROUCH_STOP = 7;
    public static final int ACTION_SPRINT_START = 8;
    public static final int ACTION_SPRINT_STOP = 9;
    public static final int ACTION_JUMP = 10;
    public static final int ACTION_EXIT = 11;
    public static final int ACTION_STOMP = 12;
    public static final int ACTION_TOGGLE_PRONE = 13;
    public static final int ACTION_RIFLE_FIRE = 14;
    public static final int ACTION_CANCEL_LAUNCH = 15;
    public static final int ACTION_SELF_LAUNCH = 16;
    public static final int ACTION_TAKE_ARMAMENT = 17;
    public static final int ACTION_SKIP_FIRST_BATTLE = 18;
    public static final int ACTION_UN_EYE_LASER=19;
    public static final int ACTION_UN_FLIGHT=20;
    public static final int ACTION_UN_FLIGHT_INPUT=21;
    public static final int ACTION_RIFLE_SIGHT_START_R45=23;
    public static final int ACTION_RIFLE_SIGHT_STOP_R45=24;
    public static final int ACTION_DASH_START_R50=25;
    public static final int ACTION_DASH_STOP_R50=26;
    public static final int ACTION_FIXED_CANNON_R52=27;
    public static final int ACTION_DOGMA_CLIMB_INPUT=28;
    /** R66 umbilical: request 0 plugs into the nearest free socket in reach, 1 jettisons the cable. */
    public static final int ACTION_UMBILICAL_R66=29;

    public final int action;
    public final int requestId;

    public ServerboundEvaControlPacket(int action)
    {
        this(action, -1);
    }

    public ServerboundEvaControlPacket(int action, int requestId)
    {
        this.action = action;
        this.requestId = requestId;
    }

    public ServerboundEvaControlPacket(FriendlyByteBuf buf)
    {
        this(buf.readVarInt(), buf.readVarInt());
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeVarInt(this.action);
        buf.writeVarInt(this.requestId);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer sender = context.getSender();
        // Entity data, animation triggers and movement all belong to the
        // authoritative server thread. Running this switch directly on
        // Netty made rapid weapon/attack/jump input race the entity tick:
        // effects could appear while the corresponding animation or impulse
        // was lost. Queue the complete validation + dispatch atomically.
        context.enqueueWork(() ->
        {
            EvaUnit01Entity eva = sender == null
                    ? null : EvaPilotResolver.controlTarget(sender);
            if (sender != null && eva != null
                    && EvaPilotResolver.pilot(eva) == sender)
            {
                switch (this.action)
                {
                    case ACTION_DOGMA_CLIMB_INPUT -> eva.setDogmaClimbInput(sender,this.requestId);
                    case ACTION_UMBILICAL_R66 -> {if(this.requestId==0||this.requestId==1)eva.umbilicalR66().request(sender,this.requestId);}
                    case ACTION_CYCLE_WEAPON -> eva.cycleWeapon(sender);
                    case ACTION_TOGGLE_AT_FIELD -> eva.toggleAtField(sender);
                    case ACTION_MELEE -> eva.meleeAttack(sender);
                    case ACTION_SMASH -> eva.smashAttack(sender);
                    case ACTION_FIXED_CANNON_R52 ->
                    {var gun=eva.fixedCannonBodyR52();if(gun!=null&&gun.getId()==this.requestId)sender.sendSystemMessage(OperationText.read(com.projectseele.world.TvYashimaStationR52.interact(sender,gun)));}
                    case ACTION_CHARGE_START -> eva.setChargingHeld(true);
                    case ACTION_CHARGE_STOP -> eva.releaseCannon(sender);
                    case ACTION_CROUCH_START -> eva.setPilotCrouching(sender, true);
                    case ACTION_CROUCH_STOP -> eva.setPilotCrouching(sender, false);
                    case ACTION_SPRINT_START -> eva.setPilotSprinting(sender, true);
                    case ACTION_SPRINT_STOP -> eva.setPilotSprinting(sender, false);
                    case ACTION_DASH_START_R50 -> com.projectseele.entity.EvaSprintR50.request(eva,sender,true);
                    case ACTION_DASH_STOP_R50 -> com.projectseele.entity.EvaSprintR50.request(eva,sender,false);
                    case ACTION_JUMP -> {
                        if (this.requestId >= 0)
                        {
                            eva.pilotJump(sender, this.requestId);
                        }
                        else
                        {
                            eva.pilotJump(sender);
                        }
                    }
                    case ACTION_EXIT -> eva.exitEva(sender);
                    case ACTION_STOMP -> eva.stompAttack(sender);
                    case ACTION_TOGGLE_PRONE -> eva.toggleProne(sender);
                    case ACTION_RIFLE_FIRE -> eva.fireRifle(sender);
                    case ACTION_RIFLE_SIGHT_START_R45 -> eva.setRifleSightHeldR45(sender,true);
                    case ACTION_RIFLE_SIGHT_STOP_R45 -> eva.setRifleSightHeldR45(sender,false);
                    case ACTION_CANCEL_LAUNCH -> eva.contextualPilotCR45(sender,this.requestId);
                    case ACTION_SELF_LAUNCH -> eva.releaseLaunchFromPilot(sender);
                    case ACTION_SKIP_FIRST_BATTLE -> com.projectseele.event.FirstBattleDirector.skip(sender);
                    case ACTION_UN_EYE_LASER -> {if(eva instanceof com.projectseele.entity.EvaPrototypeEntity un)un.requestEyeLaser(sender);}
                    case ACTION_UN_FLIGHT -> {if(eva instanceof com.projectseele.entity.EvaPrototypeEntity un)un.toggleUNFlight(sender);}
                    case ACTION_UN_FLIGHT_INPUT -> {if(eva instanceof com.projectseele.entity.EvaPrototypeEntity un&&un.isUNFlying()&&requestId>=0&&requestId<=3)un.setFlightInput(requestId);}
                    case ACTION_TAKE_ARMAMENT ->
                    {
                        if (eva.level() instanceof net.minecraft.server.level.ServerLevel level
                                && !com.projectseele.entity.LilithEntity.drawSpearWithEva(sender, eva))
                        {
                            NervArmamentStationEntity.acquireNearest(
                                    level, sender, eva);
                        }
                    }
                    default -> { }
                }
            }
            else if (sender != null && this.action == ACTION_CANCEL_LAUNCH
                    && sender.getVehicle() instanceof com.projectseele.entity.EntryPlugCarrierEntity plug
                    && plug.getAssignedVariant() >= 0
                    && com.projectseele.world.NervRouteRuntimeR52.claimed(sender.serverLevel()))
            {
                // Before the plug locks, the seated pilot has no EVA to steer
                // but may still abort the dock preparation.
                var result = com.projectseele.world.NervRouteRuntimeR52.pilotAbortR55(
                        sender.serverLevel(), plug.getAssignedVariant(), sender.getUUID());
                sender.displayClientMessage(com.projectseele.world.OperationText.read(result.message()).copy()
                        .withStyle(result.accepted() ? net.minecraft.ChatFormatting.GREEN
                                : net.minecraft.ChatFormatting.RED), true);
            }
        });
        context.setPacketHandled(true);
    }
}
