package com.projectseele.world;

import com.projectseele.fx.CrossExplosionFX;
import com.projectseele.network.ClientboundCrossExplosionPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

/** Run with AllChecks: Ramiel's blast and cross, its packet and the broadcast's one shot of it (R66). */
public final class RamielFinaleR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        // Operation Yashima: the core at y 342 over ground at about 75.
        float yashima = CrossExplosionFX.ramielScale(342 - 75);
        check(yashima > 2.3F && yashima < 2.6F, "Yashima's blast is about 2.4 times Sachiel's: " + yashima);
        double cross = CrossExplosionFX.CROSS_HEIGHT * yashima;
        check(75 + cross * CrossExplosionFX.CROSS_ARM_AT > 342 + 120, "The cross's arms stand over the 240-block body");
        check(CrossExplosionFX.ramielScale(5) == 1F, "One low over the ground gets Sachiel's size");
        check(CrossExplosionFX.ramielScale(5000) == 3F, "The size is capped");

        // On the wire Ramiel's is an ordinary cross packet with a negative scale, and no other cross is taken for it.
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        ClientboundCrossExplosionPacket.ramiel(30.5, 75, 355.5, 267F).encode(wire);
        int size = wire.readableBytes();
        ClientboundCrossExplosionPacket read = new ClientboundCrossExplosionPacket(wire);
        check(read.isRamiel() && read.coreHeight() == 267F && read.y == 75 && wire.readableBytes() == 0, "Ramiel's packet survives the wire");
        FriendlyByteBuf plain = new FriendlyByteBuf(Unpooled.buffer());
        new ClientboundCrossExplosionPacket(1, 2, 3, 2.8F).encode(plain);
        check(plain.readableBytes() == size, "The packet's layout is the same for both");
        check(!new ClientboundCrossExplosionPacket(plain).isRamiel(), "An ordinary cross stays one");

        // The broadcast: a watcher in the command room, almost under the Angel, with the world loaded 240 blocks round.
        BattleBroadcastR66.CameraRange held = (x, z) -> Math.hypot(x - 30, z - 300) <= 240;
        BroadcastGiantR66.View view = BroadcastGiantR66.finale(7, 1000, 30.5, 75, 355.5, cross, (x, z) -> 80, held);
        BattleBroadcastR66.Pose pose = view.shot().pose(view.x(), view.y(), view.z(), 1000);
        check(held.holds(pose.x(), pose.z()), "The camera stands where the drawing client has the world loaded");
        check(view.shot().number() == 7 && view.shot().drift() == 0 && view.shot().fov() <= BroadcastGiantR66.WIDEST, "One still shot within the widest lens");
        check(BroadcastGiantR66Test.shows(pose, 30.5, 75, 355.5), "The street under the blast is in the picture");
        check(BroadcastGiantR66Test.shows(pose, 30.5, 75 + cross * CrossExplosionFX.CROSS_ARM_AT, 355.5), "and the cross's arms");
        // Someone standing far out lets the camera back off until the whole cross is in.
        BroadcastGiantR66.View far = BroadcastGiantR66.finale(8, 0, 30.5, 75, 355.5, cross, (x, z) -> 80, BattleBroadcastR66.ANYWHERE);
        check(BroadcastGiantR66Test.shows(far.shot().pose(far.x(), far.y(), far.z(), 0), 30.5, 75 + cross, 355.5), "With more world loaded the whole cross is in the picture");
        System.out.println("RamielFinaleR66Test: " + checks + " checks");
    }
}
