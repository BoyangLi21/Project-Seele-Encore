package com.projectseele.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Run with AllChecks: the umbilical's saved state, read from older saves and written for both jars (R66). */
public final class UmbilicalNbtMigrationR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static CompoundTag old(boolean severed, BlockPos anchor)
    {
        var tag = new CompoundTag();
        tag.putBoolean(UmbilicalRulesR66.OLD_SEVERED, severed);
        if (anchor != null) tag.putLong(UmbilicalRulesR66.OLD_ANCHOR, anchor.asLong());
        return tag;
    }

    public static void main(String[] args)
    {
        var socket = new BlockPos(-1305, 187, -1374);

        // The four combinations an older save can hold.
        var none = UmbilicalRulesR66.read(old(false, null));
        check(none.state() == UmbilicalRulesR66.NONE && !none.hasSocket(), "Neither key: no cable");
        var connected = UmbilicalRulesR66.read(old(false, socket));
        check(connected.state() == UmbilicalRulesR66.CONNECTED && connected.hasSocket() && connected.socket() == socket.asLong(),
                "An anchor alone: still plugged into the same socket");
        check(connected.migrated(), "A restored older link gets the silent first check");
        var cut = UmbilicalRulesR66.read(old(true, null));
        check(cut.state() == UmbilicalRulesR66.CUT && !cut.hasSocket(), "Severed: cut, and now a cut the pilot can plug in after");
        var both = UmbilicalRulesR66.read(old(true, socket));
        check(both.state() == UmbilicalRulesR66.CUT && !both.hasSocket(), "Severed wins over a stale anchor, as before R66");
        check(UmbilicalRulesR66.read(new CompoundTag()).state() == UmbilicalRulesR66.NONE, "A Unit saved before cables existed has none");

        // Round trip, and the old keys written alongside for an R66 jar.
        var trail = new UmbilicalTrailR66();
        trail.reset(socket.getX() + .5, socket.getY(), socket.getZ() + .5);
        trail.offer(socket.getX() + 20.5, socket.getY(), socket.getZ() + .5);
        trail.offer(socket.getX() + 20.5, socket.getY() + 1, socket.getZ() + 30.5);
        var saved = new UmbilicalRulesR66.Saved(UmbilicalRulesR66.CONNECTED, true, socket.asLong(), UmbilicalRulesR66.KIND_STATION,
                "minecraft:overworld", trail.pack(), false);
        var tag = new CompoundTag();
        UmbilicalRulesR66.write(tag, saved);
        var back = UmbilicalRulesR66.read(tag);
        check(back.state() == saved.state() && back.socket() == saved.socket() && back.kind() == saved.kind()
                && back.dimension().equals(saved.dimension()) && java.util.Arrays.equals(back.trail(), saved.trail()) && !back.migrated(),
                "The R66 compound reads back as written");
        check(tag.getCompound(UmbilicalRulesR66.TAG).getInt("V") == 66, "The compound carries its version");
        check(!tag.getBoolean(UmbilicalRulesR66.OLD_SEVERED) && tag.getLong(UmbilicalRulesR66.OLD_ANCHOR) == socket.asLong(),
                "A connected Unit still writes the old anchor for an R66 jar");
        var cutTag = new CompoundTag();
        cutTag.putLong(UmbilicalRulesR66.OLD_ANCHOR, socket.asLong());
        UmbilicalRulesR66.write(cutTag, new UmbilicalRulesR66.Saved(UmbilicalRulesR66.CUT, false, 0, UmbilicalRulesR66.KIND_SOCKET, "", new int[0], false));
        check(cutTag.getBoolean(UmbilicalRulesR66.OLD_SEVERED) && !cutTag.contains(UmbilicalRulesR66.OLD_ANCHOR),
                "A cut Unit writes severed and drops the stale anchor");
        check(UmbilicalRulesR66.read(cutTag).state() == UmbilicalRulesR66.CUT, "The compound wins over the old keys");
        var purged = new CompoundTag();
        UmbilicalRulesR66.write(purged, new UmbilicalRulesR66.Saved(UmbilicalRulesR66.PURGED, false, 0, UmbilicalRulesR66.KIND_SOCKET, "", new int[0], false));
        check(UmbilicalRulesR66.read(purged).state() == UmbilicalRulesR66.PURGED && !purged.getBoolean(UmbilicalRulesR66.OLD_SEVERED),
                "A jettisoned cable is not a cut for an R66 jar");

        // A damaged compound falls back to no cable rather than a half link.
        var damaged = new CompoundTag();
        var link = new CompoundTag();
        link.putByte("State", UmbilicalRulesR66.CONNECTED);
        damaged.put(UmbilicalRulesR66.TAG, link);
        check(UmbilicalRulesR66.read(damaged).state() == UmbilicalRulesR66.NONE, "Connected without a socket reads as none");
        link.putByte("State", (byte) 9);
        check(UmbilicalRulesR66.read(damaged).state() == UmbilicalRulesR66.NONE, "An unknown state reads as none");

        // An older link 768 blocks long: restored as socket to Unit, it is past the cable and is purged silently.
        var restored = new UmbilicalTrailR66();
        restored.unpack(socket.getX() + .5, socket.getY(), socket.getZ() + .5, connected.trail());
        restored.offer(socket.getX() + 700, socket.getY(), socket.getZ() + 300);
        double length = restored.length(socket.getX() + 700, socket.getY(), socket.getZ() + 300);
        check(UmbilicalRulesR66.lengthState(length, UmbilicalRulesR66.CABLE_LENGTH) == 2, "An over-length restored link is purged");
        var close = new UmbilicalTrailR66();
        close.unpack(socket.getX() + .5, socket.getY(), socket.getZ() + .5, connected.trail());
        close.offer(socket.getX() + 40, socket.getY(), socket.getZ());
        check(UmbilicalRulesR66.lengthState(close.length(socket.getX() + 40, socket.getY(), socket.getZ()), UmbilicalRulesR66.CABLE_LENGTH) == 0,
                "A short restored link stays plugged");
        System.out.println("UmbilicalNbtMigrationR66Test: " + checks + " checks passed.");
    }
}
