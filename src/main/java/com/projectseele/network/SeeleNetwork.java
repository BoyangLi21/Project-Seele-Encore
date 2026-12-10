package com.projectseele.network;

import com.projectseele.ProjectSeele;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * The mod's single wire protocol. All cross-side interaction goes through
 * here — clients never guess server state.
 */
public final class SeeleNetwork
{
    // R52 includes the independent original carrier, cannon cradle and armor-beam
    // state. Older clients must reject the changed synchronized accessor layout.
    // 78 is the R63r release (R63 plus the R64 audio); main adds synchronized entity
    // data beyond it (planted model, gait keys), so it must not accept an R63r peer.
    // 81 adds the Yashima gunnery told to the shooter's sight (ClientboundCannonServiceR64).
    // 82 adds the street-pass list (ClientboundStreetPassR64): an older client would collide where the server does not.
    // 84 removes the grab's synchronized data from the Unit (its approach points and facing).
    // 85: the shaft climb's grip flag joined the Unit's own synchronized data (R66), and every helper's data after
    // it moved up by one id. A peer still on 84 without it would read each of those as its neighbour.
    // 86 adds the extended right-click on Lilith's spear (ServerboundLilithSpearR66).
    // 87: two fields of the Unit's synchronized data for the lance being drawn out of Lilith (when it began, and
    // which Lilith); as with 85, every helper's data after them moved up.
    // 88 adds the car train route (ClientboundCarTrainRouteR66), which an 87 peer has no packet for.
    // 89: the umbilical's five synchronized fields became a state, two sockets, the cable gauge and the drain (R66),
    // and the plug key's control action (29). A peer on 88 would read the new fields as the old ones.
    // 90: no packet changes, but Lilith's spear is 68 blocks (LilithSpearR66) and the draw stands down the ramp: a
    // peer on 89 would click, stand and draw the lance where the 100-block spear was.
    // 91 adds the Sachiel UN prologue (ClientboundSachielPrologueR66, ServerboundSachielPrologueSkipR66).
    // 92 adds the command room's battle map and broadcast camera (ClientboundBattleMapR66), and a fourth video
    // channel (the broadcast) on the frame packets, which a 91 peer drops.
    // 93 adds the umbilical cable's path (ClientboundUmbilicalTrailR66), which a 92 peer has no packet for.
    // 94 adds when a launch will stop at a street exit (ClientboundLaunchSurfacingR66), which a 93 peer has no
    // packet for.
    // 95: the Sachiel prologue's start packet carries the route's two legs (the Odawara valley rebuild), which a 94
    // peer would read as the old straight approach.
    // 96: no packet changes, but the prologue's timeline moved (a longer blast, leg B on the east boulevard) and the
    // client now walks the actor: a 95 peer would draw the blast, the cut and the walk at the wrong ticks and places.
    // 97 adds a synchronized flag on Sachiel: its arms drawn in for the street march (SachielSqueezeR66).
    // 98: no packet changes, but that flag now means arms let down for a face-first walk where it meant a sideways
    // edge: a 97 peer would draw the arms turned about their length while the Angel walks forward.
    // 99 adds the prologue viewer's "first shot whole" (ServerboundSachielPrologueReadyR66), and the start packet's
    // elapsed may be -1: the show waits on its first frame while the stage's chunks reach the viewers. A 98 peer has
    // no packet for the one and would run the clock from -1 on the other.
    // 100 adds the cockpit's launch board (ClientboundLaunchBoardR66), which a 99 peer has no packet for.
    // 101 adds the airliners held during a mission (ClientboundFlightHoldR66), which a 100 peer has no packet for.
    // 102 removes the Ultraman transform's two packets, so every later packet id moves down by two.
    // 103 adds the command room's launch-track screen (ClientboundLaunchTrackR66: the board, each Unit's route, the
    // routes), which a 102 peer has no packet for.
    // 107 adds a synchronized door side on an equipment well's station (NervArmamentStationEntity), which a 106 peer
    // has no entity data slot for.
    // 108 adds the Comfort 17 / ward furnishing blocks and fixture kinds (residential_fixture, steel_cot, lab_cot, ...):
    // a 107 peer computes different block state ids, so every later block would show up as something else.
    private static final String PROTOCOL_VERSION = "110";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ProjectSeele.MODID, "main"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private SeeleNetwork() {}

    public static void register()
    {
        int id = 0;
        CHANNEL.messageBuilder(ClientboundCombatImpactR36.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCombatImpactR36::encode).decoder(ClientboundCombatImpactR36::new).consumerMainThread(ClientboundCombatImpactR36::handle).add();
        CHANNEL.messageBuilder(ClientboundCombatBodyPose.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCombatBodyPose::encode).decoder(ClientboundCombatBodyPose::new).consumerMainThread(ClientboundCombatBodyPose::handle).add();
        CHANNEL.messageBuilder(ClientboundCombatFeelR31.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCombatFeelR31::encode).decoder(ClientboundCombatFeelR31::new).consumerMainThread(ClientboundCombatFeelR31::handle).add();
        CHANNEL.messageBuilder(ServerboundEntryPlugScrapR31.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEntryPlugScrapR31::encode).decoder(ServerboundEntryPlugScrapR31::new).consumerMainThread(ServerboundEntryPlugScrapR31::handle).add();
        CHANNEL.messageBuilder(ServerboundUNCommandPacket.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundUNCommandPacket::encode).decoder(ServerboundUNCommandPacket::new).consumerMainThread(ServerboundUNCommandPacket::handle).add();
        CHANNEL.messageBuilder(ClientboundUNStatusPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundUNStatusPacket::encode).decoder(ClientboundUNStatusPacket::new).consumerMainThread(ClientboundUNStatusPacket::handle).add();
        CHANNEL.messageBuilder(ClientboundBattleFinalePacket.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundBattleFinalePacket::encode).decoder(ClientboundBattleFinalePacket::new)
                .consumerMainThread(ClientboundBattleFinalePacket::handle).add();
        CHANNEL.messageBuilder(ClientboundImpactResponsePacket.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundImpactResponsePacket::encode).decoder(ClientboundImpactResponsePacket::new)
                .consumerMainThread(ClientboundImpactResponsePacket::handle).add();
        CHANNEL.messageBuilder(ClientboundCrossExplosionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCrossExplosionPacket::encode)
                .decoder(ClientboundCrossExplosionPacket::new)
                .consumerMainThread(ClientboundCrossExplosionPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundAlarmPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundAlarmPacket::encode)
                .decoder(ClientboundAlarmPacket::new)
                .consumerMainThread(ClientboundAlarmPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundHeadsetSoundPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundHeadsetSoundPacket::encode)
                .decoder(ClientboundHeadsetSoundPacket::new)
                .consumerMainThread(ClientboundHeadsetSoundPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundAtFieldRipplePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundAtFieldRipplePacket::encode)
                .decoder(ClientboundAtFieldRipplePacket::new)
                .consumerMainThread(ClientboundAtFieldRipplePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundCannonBeamPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCannonBeamPacket::encode)
                .decoder(ClientboundCannonBeamPacket::new)
                .consumerMainThread(ClientboundCannonBeamPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundRifleTracerPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundRifleTracerPacket::encode)
                .decoder(ClientboundRifleTracerPacket::new)
                .consumerMainThread(ClientboundRifleTracerPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundNukeFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundNukeFxPacket::encode)
                .decoder(ClientboundNukeFxPacket::new)
                .consumerMainThread(ClientboundNukeFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundThirdImpactPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundThirdImpactPacket::encode)
                .decoder(ClientboundThirdImpactPacket::new)
                .consumerMainThread(ClientboundThirdImpactPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundEvaArrivalSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundEvaArrivalSyncPacket::encode)
                .decoder(ClientboundEvaArrivalSyncPacket::new)
                .consumerMainThread(ClientboundEvaArrivalSyncPacket::handle)
                .add();
        CHANNEL.messageBuilder(ServerboundEvaControlPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEvaControlPacket::encode)
                .decoder(ServerboundEvaControlPacket::new)
                .consumerMainThread(ServerboundEvaControlPacket::handle)
                .add();
        CHANNEL.messageBuilder(ServerboundEntryPlugPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEntryPlugPacket::encode)
                .decoder(ServerboundEntryPlugPacket::new)
                .consumerMainThread(ServerboundEntryPlugPacket::handle)
                .add();
        CHANNEL.messageBuilder(ServerboundEvaVideoFramePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEvaVideoFramePacket::encode)
                .decoder(ServerboundEvaVideoFramePacket::new)
                .consumerMainThread(ServerboundEvaVideoFramePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundEvaVideoFramePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundEvaVideoFramePacket::encode)
                .decoder(ClientboundEvaVideoFramePacket::new)
                .consumerMainThread(ClientboundEvaVideoFramePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundEvaVideoDemandPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundEvaVideoDemandPacket::encode)
                .decoder(ClientboundEvaVideoDemandPacket::new)
                .consumerMainThread(ClientboundEvaVideoDemandPacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundCommandScreenStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCommandScreenStatePacket::encode)
                .decoder(ClientboundCommandScreenStatePacket::new)
                .consumerMainThread(ClientboundCommandScreenStatePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundPilotStatusPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundPilotStatusPacket::encode)
                .decoder(ClientboundPilotStatusPacket::new)
                .consumerMainThread(ClientboundPilotStatusPacket::handle)
                .add();
        CHANNEL.messageBuilder(ServerboundCommandSeatPosePacket.class, id++,
                        NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundCommandSeatPosePacket::encode)
                .decoder(ServerboundCommandSeatPosePacket::new)
                .consumerMainThread(ServerboundCommandSeatPosePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundCommandSeatPosePacket.class, id++,
                        NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCommandSeatPosePacket::encode)
                .decoder(ClientboundCommandSeatPosePacket::new)
                .consumerMainThread(ClientboundCommandSeatPosePacket::handle)
                .add();
        CHANNEL.messageBuilder(ClientboundStaffConversationPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundStaffConversationPacket::encode).decoder(ClientboundStaffConversationPacket::new)
                .consumerMainThread(ClientboundStaffConversationPacket::handle).add();
        CHANNEL.messageBuilder(ServerboundStaffConversationPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundStaffConversationPacket::encode).decoder(ServerboundStaffConversationPacket::new)
                .consumerMainThread(ServerboundStaffConversationPacket::handle).add();
        CHANNEL.messageBuilder(ServerboundEvaFrozenPoseR30.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEvaFrozenPoseR30::encode).decoder(ServerboundEvaFrozenPoseR30::new)
                .consumerMainThread(ServerboundEvaFrozenPoseR30::handle).add();
        CHANNEL.messageBuilder(ServerboundLiftArrivalR44.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundLiftArrivalR44::encode).decoder(ServerboundLiftArrivalR44::new)
                .consumerMainThread(ServerboundLiftArrivalR44::handle).add();
        CHANNEL.messageBuilder(ClientboundDeadSeaReadChallengeR45.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundDeadSeaReadChallengeR45::encode).decoder(ClientboundDeadSeaReadChallengeR45::new)
                .consumerMainThread(ClientboundDeadSeaReadChallengeR45::handle).add();
        CHANNEL.messageBuilder(ServerboundDeadSeaReadPageR45.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundDeadSeaReadPageR45::encode).decoder(ServerboundDeadSeaReadPageR45::new)
                .consumerMainThread(ServerboundDeadSeaReadPageR45::handle).add();
        CHANNEL.messageBuilder(ClientboundEncounterObserverPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundEncounterObserverPacket::encode).decoder(ClientboundEncounterObserverPacket::new)
                .consumerMainThread(ClientboundEncounterObserverPacket::handle).add();
        CHANNEL.messageBuilder(ServerboundEncounterObserverReadyPacket.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundEncounterObserverReadyPacket::encode).decoder(ServerboundEncounterObserverReadyPacket::new)
                .consumerMainThread(ServerboundEncounterObserverReadyPacket::handle).add();
        CHANNEL.messageBuilder(ServerboundSynchLabExitR47.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundSynchLabExitR47::encode).decoder(ServerboundSynchLabExitR47::new)
                .consumerMainThread(ServerboundSynchLabExitR47::handle).add();
        CHANNEL.messageBuilder(ClientboundFacilityFrameR52.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundFacilityFrameR52::encode).decoder(ClientboundFacilityFrameR52::new)
                .consumerMainThread(ClientboundFacilityFrameR52::handle).add();
        CHANNEL.messageBuilder(ClientboundLaunchFeedbackR54.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundLaunchFeedbackR54::encode).decoder(ClientboundLaunchFeedbackR54::new)
                .consumerMainThread(ClientboundLaunchFeedbackR54::handle).add();
        CHANNEL.messageBuilder(ClientboundCannonServiceR64.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCannonServiceR64::encode).decoder(ClientboundCannonServiceR64::new)
                .consumerMainThread(ClientboundCannonServiceR64::handle).add();
        CHANNEL.messageBuilder(ClientboundStreetPassR64.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundStreetPassR64::encode).decoder(ClientboundStreetPassR64::new)
                .consumerMainThread(ClientboundStreetPassR64::handle).add();
        CHANNEL.messageBuilder(ClientboundLaunchRideR65.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundLaunchRideR65::encode).decoder(ClientboundLaunchRideR65::new)
                .consumerMainThread(ClientboundLaunchRideR65::handle).add();
        CHANNEL.messageBuilder(ClientboundCityLightsR65.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCityLightsR65::encode).decoder(ClientboundCityLightsR65::new)
                .consumerMainThread(ClientboundCityLightsR65::handle).add();
        CHANNEL.messageBuilder(ServerboundLilithSpearR66.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundLilithSpearR66::encode).decoder(ServerboundLilithSpearR66::new)
                .consumerMainThread(ServerboundLilithSpearR66::handle).add();
        CHANNEL.messageBuilder(ClientboundCarTrainRouteR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundCarTrainRouteR66::encode).decoder(ClientboundCarTrainRouteR66::new)
                .consumerMainThread(ClientboundCarTrainRouteR66::handle).add();
        CHANNEL.messageBuilder(ClientboundSachielPrologueR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundSachielPrologueR66::encode).decoder(ClientboundSachielPrologueR66::new)
                .consumerMainThread(ClientboundSachielPrologueR66::handle).add();
        CHANNEL.messageBuilder(ServerboundSachielPrologueSkipR66.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundSachielPrologueSkipR66::encode).decoder(ServerboundSachielPrologueSkipR66::new)
                .consumerMainThread(ServerboundSachielPrologueSkipR66::handle).add();
        CHANNEL.messageBuilder(ClientboundBattleMapR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundBattleMapR66::encode).decoder(ClientboundBattleMapR66::new)
                .consumerMainThread(ClientboundBattleMapR66::handle).add();
        CHANNEL.messageBuilder(ClientboundUmbilicalTrailR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundUmbilicalTrailR66::encode).decoder(ClientboundUmbilicalTrailR66::new)
                .consumerMainThread(ClientboundUmbilicalTrailR66::handle).add();
        CHANNEL.messageBuilder(ClientboundLaunchSurfacingR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundLaunchSurfacingR66::encode).decoder(ClientboundLaunchSurfacingR66::new)
                .consumerMainThread(ClientboundLaunchSurfacingR66::handle).add();
        CHANNEL.messageBuilder(ServerboundSachielPrologueReadyR66.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundSachielPrologueReadyR66::encode).decoder(ServerboundSachielPrologueReadyR66::new)
                .consumerMainThread(ServerboundSachielPrologueReadyR66::handle).add();
        CHANNEL.messageBuilder(ClientboundLaunchBoardR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundLaunchBoardR66::encode).decoder(ClientboundLaunchBoardR66::new)
                .consumerMainThread(ClientboundLaunchBoardR66::handle).add();
        CHANNEL.messageBuilder(ClientboundFlightHoldR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundFlightHoldR66::encode).decoder(ClientboundFlightHoldR66::new)
                .consumerMainThread(ClientboundFlightHoldR66::handle).add();
        CHANNEL.messageBuilder(ClientboundLaunchTrackR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundLaunchTrackR66::encode).decoder(ClientboundLaunchTrackR66::new)
                .consumerMainThread(ClientboundLaunchTrackR66::handle).add();
        CHANNEL.messageBuilder(ClientboundMagiR66.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ClientboundMagiR66::encode).decoder(ClientboundMagiR66::new)
                .consumerMainThread(ClientboundMagiR66::handle).add();
        CHANNEL.messageBuilder(ServerboundLiftFloorSelectR66.class,id++,NetworkDirection.PLAY_TO_SERVER)
                .encoder(ServerboundLiftFloorSelectR66::encode).decoder(ServerboundLiftFloorSelectR66::new)
                .consumerMainThread(ServerboundLiftFloorSelectR66::handle).add();
        com.projectseele.world.DeadSeaReadingR45.installBridge((player,challenge)->CHANNEL.send(
                net.minecraftforge.network.PacketDistributor.PLAYER.with(()->player),new ClientboundDeadSeaReadChallengeR45(
                        challenge.nonce(),challenge.revision(),challenge.pages())));
    }
}
