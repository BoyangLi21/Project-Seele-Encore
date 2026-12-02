package com.projectseele.cinema;

import com.projectseele.ProjectSeele;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPingPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The integrated server's half of the lockstep capture (CinemaClock).
 *
 * After every tick the server publishes the tick's number with the time its next tick is due, and sends the player a
 * vanilla ping whose id carries that number. The ping travels behind every packet the tick sent, so the client knows
 * a tick's packets are all handled once it has handled that tick's ping. Work for the server (teleports, set-up
 * commands, a shot's timed events) runs at the head of the first tick due at or after its time.
 */
public final class CinemaServerSync
{
    /** The ping ids of the fence: the tag in the high half, the tick's low 16 bits below it. */
    public static final int FENCE_TAG = 0x5EE10000;
    public static final long ASAP = Long.MIN_VALUE;

    public record Mark(long tick, long nextTickMillis) {}

    private record Work(long dueMillis, Consumer<MinecraftServer> task, CompletableFuture<Void> done) {}

    /**
     * The Unit a shot's pilot rides (null when none). A packet from its pilot that puts it further than a Unit can go
     * between two packets is set back without the move: the move's collision sweep over 58 blocks held the server
     * tick for 8-15 s, and the pilot's client sends one each tick, so one stale position wedged a capture for good.
     */
    public static volatile java.util.UUID pilotVehicle;

    private static volatile Mark published = new Mark(-1, Long.MIN_VALUE);
    private static volatile MinecraftServer running;
    private static long ticks;
    private static final List<Work> WORK = new ArrayList<>();

    private CinemaServerSync() {}

    public static Mark published()
    {
        return published;
    }

    public static MinecraftServer server()
    {
        return running;
    }

    public static int fenceId(long tick)
    {
        return FENCE_TAG | (int) (tick & 0xFFFFL);
    }

    public static boolean isFence(int id)
    {
        return (id & 0xFFFF0000) == FENCE_TAG;
    }

    /** Runs the task on the server thread at the head of the first tick due at or after dueMillis (ASAP: the next). */
    public static CompletableFuture<Void> submit(long dueMillis, Consumer<MinecraftServer> task)
    {
        var done = new CompletableFuture<Void>();
        synchronized (WORK)
        {
            WORK.add(new Work(dueMillis, task, done));
        }
        return done;
    }

    public static CompletableFuture<Void> command(long dueMillis, String command)
    {
        return submit(dueMillis, server -> run(server, command));
    }

    public static void clearPending()
    {
        synchronized (WORK)
        {
            for (Work work : WORK) work.done().cancel(false);
            WORK.clear();
        }
    }

    /** Server thread, head of an unpaused tick; scheduledMillis is the time the tick was due. */
    public static void beforeTick(MinecraftServer server, long scheduledMillis)
    {
        running = server;
        List<Work> due = new ArrayList<>();
        synchronized (WORK)
        {
            for (var it = WORK.iterator(); it.hasNext(); )
            {
                Work work = it.next();
                if (work.dueMillis() == ASAP || work.dueMillis() <= scheduledMillis)
                {
                    due.add(work);
                    it.remove();
                }
            }
        }
        for (Work work : due)
        {
            try
            {
                work.task().accept(server);
                work.done().complete(null);
            }
            catch (RuntimeException failure)
            {
                ProjectSeele.LOGGER.error("CINEMA server task failed", failure);
                work.done().completeExceptionally(failure);
            }
        }
    }

    /** Server thread, after every tick (paused ones too), before it waits for the next; nextTickMillis is when that is due. */
    public static void afterTick(MinecraftServer server, long nextTickMillis)
    {
        running = server;
        long tick = ++ticks;
        published = new Mark(tick, nextTickMillis);
        var fence = new ClientboundPingPacket(fenceId(tick));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) player.connection.send(fence);
    }

    /** A command as the (only) player, with operator rights, its feedback in the log. */
    public static void run(MinecraftServer server, String command)
    {
        String line = command.startsWith("/") ? command.substring(1) : command;
        CommandSourceStack source = source(server);
        ProjectSeele.LOGGER.info("CINEMA command: /{}", line);
        server.getCommands().performPrefixedCommand(source, line);
    }

    public static CommandSourceStack source(MinecraftServer server)
    {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        CommandSourceStack base = players.isEmpty() ? server.createCommandSourceStack() : players.get(0).createCommandSourceStack();
        return base.withSource(LOG).withPermission(4);
    }

    private static final CommandSource LOG = new CommandSource()
    {
        @Override public void sendSystemMessage(Component message) { ProjectSeele.LOGGER.info("CINEMA command says: {}", message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    };
}
