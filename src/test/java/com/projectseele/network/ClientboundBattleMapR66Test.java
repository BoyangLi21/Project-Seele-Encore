package com.projectseele.network;

import java.util.ArrayList;
import java.util.List;

import com.projectseele.world.BattleBroadcastR66;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

/** Run with AllChecks: the battle map packet round-trips and stays bounded (R66). */
public final class ClientboundBattleMapR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        List<BattleBroadcastR66.Contact> contacts = new ArrayList<>();
        contacts.add(new BattleBroadcastR66.Contact(BattleBroadcastR66.KIND_ANGEL, 0, -1268.5, 175, -1435.25, 24F, 0.5F,
                BattleBroadcastR66.PRIMARY | BattleBroadcastR66.FIELD_DOWN, "RAMIEL", "HP 50%  CORE EXPOSED"));
        contacts.add(new BattleBroadcastR66.Contact(BattleBroadcastR66.KIND_UNIT, 1, -1200, 172, -1300, 48F, Float.NaN, 0,
                "EVA-01", "DEPLOYED  HP 100%  INT 4:59"));
        BattleBroadcastR66.Shot shot = new BattleBroadcastR66.Shot(3, 3, 260, 15, 211.5, 0.02, 33, 123456789L);
        var packet = new ClientboundBattleMapR66(ClientboundBattleMapR66.BATTLE_SCREENS | ClientboundBattleMapR66.RENDER
                | ClientboundBattleMapR66.LIVE, shot, new double[] {-1250, 200, -1400}, contacts);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buffer);
        int size = buffer.writerIndex();
        var decoded = new ClientboundBattleMapR66(buffer);
        check(buffer.readableBytes() == 0, "Nothing left over");
        check(decoded.flags == (packet.flags), "Flags survive, with the shot bit set");
        check((decoded.flags & ClientboundBattleMapR66.SHOT) != 0, "A packet with a shot says so");
        check(decoded.shot.number() == 3 && decoded.shot.kind() == 3 && decoded.shot.start() == 123456789L
                && Math.abs(decoded.shot.azimuth() - 211.5) < 1e-4 && Math.abs(decoded.shot.drift() - 0.02) < 1e-6,
                "The shot survives");
        check(decoded.lookX == -1250 && decoded.lookY == 200 && decoded.lookZ == -1400, "The look point survives");
        check(decoded.contacts.size() == 2, "Both contacts survive");
        var ramiel = decoded.contacts.get(0);
        check(ramiel.name().equals("RAMIEL") && ramiel.status().equals("HP 50%  CORE EXPOSED")
                && Math.abs(ramiel.health() - 0.5F) < 0.01F && ramiel.flags() == contacts.get(0).flags()
                && Math.abs(ramiel.x() + 1268.5) < 1e-3 && ramiel.height() == 24F, "The Angel survives");
        check(Float.isNaN(decoded.contacts.get(1).health()), "Unknown health stays unknown");
        check(size < 300, "A two-contact update is small: " + size + " bytes");
        buffer.release();

        // Without a shot (no Angel, or the broadcast off) only the contacts travel.
        var idle = new ClientboundBattleMapR66(ClientboundBattleMapR66.BATTLE_SCREENS | ClientboundBattleMapR66.SHOT,
                null, null, List.of());
        FriendlyByteBuf idleBuffer = new FriendlyByteBuf(Unpooled.buffer());
        idle.encode(idleBuffer);
        var idleDecoded = new ClientboundBattleMapR66(idleBuffer);
        check(idleDecoded.shot == null && (idleDecoded.flags & ClientboundBattleMapR66.SHOT) == 0
                && idleDecoded.contacts.isEmpty() && idleBuffer.readableBytes() == 0, "An idle update carries no shot");
        idleBuffer.release();

        // A forged contact count is refused before anything is allocated.
        FriendlyByteBuf forged = new FriendlyByteBuf(Unpooled.buffer());
        forged.writeByte(0);
        forged.writeVarInt(ClientboundBattleMapR66.MAX_CONTACTS + 1);
        boolean refused = false;
        try
        {
            new ClientboundBattleMapR66(forged);
        }
        catch (IllegalArgumentException expected)
        {
            refused = true;
        }
        finally
        {
            forged.release();
        }
        check(refused, "More than sixteen contacts is refused");
        List<BattleBroadcastR66.Contact> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) many.add(contacts.get(1));
        check(new ClientboundBattleMapR66(0, null, null, many).contacts.size() == ClientboundBattleMapR66.MAX_CONTACTS,
                "The sender trims to sixteen");
        System.out.println("ClientboundBattleMapR66Test: " + checks + " checks passed.");
    }
}
