package com.projectseele.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.projectseele.world.BattleBroadcastR66;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * The battle as the command room sees it (R66): every Angel and Unit with its name and state for the wireframe
 * map, and the broadcast camera's shot. Sent to the operators in the command room and to the one client asked to
 * draw the broadcast ({@link #RENDER}).
 */
public final class ClientboundBattleMapR66
{
    public static final int BATTLE_SCREENS = 1, RENDER = 2, LIVE = 4, SHOT = 8;
    public static final int MAX_CONTACTS = 16;

    public final int flags;
    public final BattleBroadcastR66.Shot shot;
    public final double lookX, lookY, lookZ;
    public final List<BattleBroadcastR66.Contact> contacts;

    public ClientboundBattleMapR66(int flags, BattleBroadcastR66.Shot shot, double[] look,
                                   List<BattleBroadcastR66.Contact> contacts)
    {
        this.flags = shot == null ? flags & ~SHOT : flags | SHOT;
        this.shot = shot;
        this.lookX = look == null ? 0 : look[0];
        this.lookY = look == null ? 0 : look[1];
        this.lookZ = look == null ? 0 : look[2];
        this.contacts = contacts.size() > MAX_CONTACTS ? contacts.subList(0, MAX_CONTACTS) : contacts;
    }

    public ClientboundBattleMapR66(FriendlyByteBuf buffer)
    {
        this.flags = buffer.readUnsignedByte();
        if ((this.flags & SHOT) != 0)
        {
            this.shot = new BattleBroadcastR66.Shot(buffer.readVarInt(), buffer.readUnsignedByte(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readLong());
            this.lookX = buffer.readDouble();
            this.lookY = buffer.readDouble();
            this.lookZ = buffer.readDouble();
        }
        else
        {
            this.shot = null;
            this.lookX = this.lookY = this.lookZ = 0;
        }
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_CONTACTS) throw new IllegalArgumentException("battle map contacts " + count);
        List<BattleBroadcastR66.Contact> read = new ArrayList<>(count);
        for (int i = 0; i < count; i++)
        {
            int kind = buffer.readUnsignedByte(), index = buffer.readUnsignedByte();
            double x = buffer.readFloat(), y = buffer.readFloat(), z = buffer.readFloat();
            float height = buffer.readFloat();
            int health = buffer.readUnsignedByte();
            int contactFlags = buffer.readUnsignedByte();
            read.add(new BattleBroadcastR66.Contact(kind, index, x, y, z, height,
                    health == 255 ? Float.NaN : health / 254.0F, contactFlags, buffer.readUtf(24), buffer.readUtf(40)));
        }
        this.contacts = List.copyOf(read);
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeByte(this.flags);
        if (this.shot != null)
        {
            buffer.writeVarInt(this.shot.number());
            buffer.writeByte(this.shot.kind());
            buffer.writeFloat((float) this.shot.distance());
            buffer.writeFloat((float) this.shot.elevation());
            buffer.writeFloat((float) this.shot.azimuth());
            buffer.writeFloat((float) this.shot.drift());
            buffer.writeFloat((float) this.shot.fov());
            buffer.writeLong(this.shot.start());
            buffer.writeDouble(this.lookX);
            buffer.writeDouble(this.lookY);
            buffer.writeDouble(this.lookZ);
        }
        buffer.writeVarInt(this.contacts.size());
        for (BattleBroadcastR66.Contact c : this.contacts)
        {
            buffer.writeByte(c.kind());
            buffer.writeByte(c.index());
            buffer.writeFloat((float) c.x());
            buffer.writeFloat((float) c.y());
            buffer.writeFloat((float) c.z());
            buffer.writeFloat(c.height());
            buffer.writeByte(Float.isFinite(c.health()) ? Math.round(Math.max(0, Math.min(1, c.health())) * 254) : 255);
            buffer.writeByte(c.flags());
            buffer.writeUtf(clip(c.name(), 24), 24);
            buffer.writeUtf(clip(c.status(), 40), 40);
        }
    }

    private static String clip(String text, int length)
    {
        return text == null ? "" : text.length() <= length ? text : text.substring(0, length);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier)
    {
        NetworkEvent.Context context = contextSupplier.get();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.projectseele.client.BattleMapClientR66.accept(this));
        context.setPacketHandled(true);
    }
}
