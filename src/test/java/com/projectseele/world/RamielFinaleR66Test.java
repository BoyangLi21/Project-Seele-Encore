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
        double[] look = {30.5, 75 + cross * 0.5, 355.5};
        BattleBroadcastR66.CameraRange held = (x, z) -> Math.hypot(x - 30, z - 300) <= 240;
        BattleBroadcastR66.Shot shot = BattleBroadcastR66.finale(7, 1000, look, cross, (x, z) -> 80, held);
        BattleBroadcastR66.Pose pose = shot.pose(look[0], look[1], look[2], 1000);
        check(held.holds(pose.x(), pose.z()), "The camera stands where the drawing client has the world loaded");
        check(shot.number() == 7 && shot.drift() == 0 && shot.fov() <= BattleBroadcastR66.FINALE_FOV, "One still shot within the widest lens");
        double half = shot.distance() * Math.tan(Math.toRadians(shot.fov() / 2));
        check(half > cross * (CrossExplosionFX.CROSS_ARM_AT - 0.5) + 40, "The arms are inside the picture: " + half);
        // Someone standing far out lets the camera back off until the beam is nearly whole.
        BattleBroadcastR66.Shot far = BattleBroadcastR66.finale(8, 0, look, cross, (x, z) -> 80, BattleBroadcastR66.ANYWHERE);
        check(far.distance() > shot.distance() && far.fov() < shot.fov(), "With more world loaded the camera stands farther off");
        System.out.println("RamielFinaleR66Test: " + checks + " checks");
    }
}
