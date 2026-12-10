package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.projectseele.ProjectSeele;
import com.projectseele.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * R66: Ritsuko reads the MAGI's decision out (owner, 2026-12-07) to the command rooms and to the pilots in their plugs:
 * a line of their radio (PlugCommsR66 keeps its order and its quiet) with a Japanese clip. MagiServerR66 says when.
 * <p>
 * She does not talk over the facility PA: a report waits for it, and one that cannot wait any longer is text only.
 */
final class MagiReportR66
{
    /** {@code patience}: ticks it waits for the PA. {@code again}: ticks until the same report may be made again. */
    enum Line
    {
        ANGEL(400, 1200), LAUNCH_0(20, 200), LAUNCH_1(20, 200), LAUNCH_2(20, 200), LAUNCH_NO(20, 400),
        SHOT(5, 100), SHOT_WAIT(5, 300), SHOT_NO(5, 300), CITY_DOWN(200, 1200), CITY_UP(200, 1200);

        final int patience, again;
        final String id = name().toLowerCase(java.util.Locale.ROOT);

        Line(int patience, int again)
        {
            this.patience = patience;
            this.again = again;
        }
    }

    /** Ticks it may wait on the radio behind other lines. */
    private static final int LIFE = 140, SHOT_LIFE = 40;

    private record Pending(Line line, long until, Set<UUID> told) {}

    private static final List<Pending> PENDING = new ArrayList<>();
    private static final Map<Line, Long> MADE = new HashMap<>();

    private MagiReportR66() {}

    static void clear()
    {
        PENDING.clear();
        MADE.clear();
    }

    static void make(Line line, long now)
    {
        Long before = MADE.get(line);
        if (before != null && now - before < line.again) return;
        MADE.put(line, now);
        PENDING.add(new Pending(line, now + line.patience, new HashSet<>()));
        ProjectSeele.LOGGER.info("R66 MAGI report: {}", line.id);
    }

    static void tick(ServerLevel level, Iterable<ServerPlayer> listeners, long now)
    {
        if (PENDING.isEmpty()) return;
        for (Pending report : PENDING)
            for (ServerPlayer player : listeners)
            {
                if (report.told.contains(player.getUUID())) continue;
                boolean busy = FacilityPaR31.busy(level, player.position());
                if (busy && now < report.until) continue;
                report.told.add(player.getUUID());
                boolean shot = report.line.name().startsWith("SHOT");
                PlugCommsR66.magi(player, "radio.projectseele.magi." + report.line.id,
                        busy ? null : ModSounds.MAGI_REPORTS.get(report.line.id).get(), shot, shot ? SHOT_LIFE : LIFE);
            }
        PENDING.removeIf(report -> now >= report.until);
    }
}
