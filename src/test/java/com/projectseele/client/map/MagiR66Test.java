package com.projectseele.client.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.network.ClientboundMagiR66;
import com.projectseele.world.MagiR66;
import com.projectseele.world.MagiR66.Exit;
import com.projectseele.world.MagiR66.Motion;
import com.projectseele.world.MagiR66.Result;
import com.projectseele.world.MagiR66.State;
import com.projectseele.world.MagiR66.Vote;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** Run with AllChecks: the MAGI screen (R66): every motion's votes and result, how they come in, its packet and its letters. */
public final class MagiR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static MagiR66.Launch launch(float power, boolean external, boolean pilot, boolean occupied, Exit exit, float place, double angel)
    {
        return new MagiR66.Launch(1, power, external, pilot, occupied, exit, place, 41.3F, "TOKYO-3 B2", angel, 1);
    }

    private static MagiR66.Yashima gun(boolean cooled, boolean loaded, int service, float charge, boolean exposed, int opens)
    {
        return new MagiR66.Yashima(3, 3, true, true, cooled, loaded, service, charge, Math.round(60 * (1 - charge)), exposed, opens, 100, 2210);
    }

    private static void votes(State s, Result result, int votes, String... values)
    {
        check(s.result() == result && s.votes() == votes, s.title() + ": " + s.result() + " " + s.votes() + "/3, not " + result + " " + votes + "/3");
        for (int i = 0; i < values.length; i++)
            check((s.computers().get(i).reads() + " " + s.computers().get(i).value()).equals(values[i]), values[i] + ", not " + s.computers().get(i));
    }

    public static void main(String[] args) throws Exception
    {
        List<State> all = new ArrayList<>();
        State calm = MagiR66.selfCheck(0, 3, false), alarm = MagiR66.selfCheck(.4F, 1, true);
        votes(calm, Result.NORMAL, 3, "CITY UP", "CAGE 3 UNITS", "SKY CLEAR");
        votes(alarm, Result.ALERT, 2, "CITY 40%", "CAGE 1 UNIT", "SKY ALERT");
        State angel = MagiR66.angel(false, 240.2, 130);
        votes(angel, Result.ANGEL, 3, "FIELD ACTIVE", "SIZE 240 M", "RANGE 0.1 KM");
        State opening = MagiR66.launch(launch(1, true, true, true, Exit.OPENING, 2, Double.NaN)), go = MagiR66.launch(launch(1, true, true, true, Exit.CLEAR, 2, 2400));
        votes(opening, Result.WAIT, 2, "POWER 100%", "PILOT ABOARD", "EXIT OPENING");
        votes(go, Result.GO, 3, "POWER 100%", "PILOT ABOARD", "EXIT CLEAR");
        check(go.title().equals("EVA-01 LAUNCH") && go.headline().equals("初号機 発進") && go.done() == MagiR66.TICKS && opening.done() < MagiR66.TICKS, "a launch's title and its scale");
        check(go.rows().size() == 5 && opening.rows().stream().noneMatch(r -> r.name().equals("ANGEL RANGE")), "no Angel, no line for its range");
        check(MagiR66.launch(new MagiR66.Launch(0, .5F, false, true, true, Exit.CLOSED, 1, -1, "", Double.NaN, -1)).rows().size() == 1, "a line with no reading is left out");
        votes(MagiR66.launch(launch(0, false, true, true, Exit.CLEAR, 2, Double.NaN)), Result.REFUSED, 2);
        votes(MagiR66.launch(launch(0, false, false, true, Exit.CLOSED, .4F, Double.NaN)), Result.WAIT, 0, "POWER 0%", "PILOT ENTRY", "EXIT CLOSED");
        votes(MagiR66.launch(launch(0, true, false, true, Exit.CLOSED, .4F, Double.NaN)), Result.WAIT, 1, "POWER 0%", "PILOT ENTRY", "EXIT CLOSED");
        votes(MagiR66.launch(launch(1, true, false, false, Exit.CLEAR, 2, Double.NaN)), Result.GO, 3, "POWER 100%", "PILOT REMOTE");
        State cooling = MagiR66.yashima(gun(false, false, 10, 0, true, 0)), ready = MagiR66.yashima(gun(true, true, 120, .3F, true, 0));
        votes(cooling, Result.REFUSED, 2, "GRID 3/3", "GUN COOLING", "CORE EXPOSED");
        check(cooling.rows().get(1).value().equals("COOLING 6 S") && cooling.rows().get(2).value().equals("LOADING 5 S")
                && cooling.rows().get(3).value().equals("2.2 KM"), "the gun's service in seconds: " + cooling.rows());
        votes(ready, Result.GO, 3, "GRID 3/3", "GUN CHARGE 30%", "CORE EXPOSED");
        votes(MagiR66.yashima(gun(true, true, 120, 0, false, 0)), Result.WAIT, 2, "GRID 3/3", "GUN READY", "CORE CLOSED");
        votes(MagiR66.yashima(gun(true, true, 120, .5F, false, 25)), Result.GO, 3, "GRID 3/3", "GUN CHARGE 50%", "CORE OPENS 2 S");
        votes(MagiR66.yashima(gun(true, true, 120, .5F, false, 45)), Result.WAIT, 2, "GRID 3/3", "GUN CHARGE 50%", "CORE OPENS 3 S");
        State down = MagiR66.city(true, .64F, "RIGID_MOVE"), up = MagiR66.city(false, .64F, "RIGID_OCCUPIED");
        votes(down, Result.GO, 3, "BLOCKS 64%", "LIFTS RUNNING", "STREETS CLEAR");
        votes(up, Result.WAIT, 1, "BLOCKS 36%", "LIFTS HELD", "STREETS OCCUPIED");
        votes(MagiR66.city(true, .1F, "FAULT"), Result.REFUSED, 2);
        all.addAll(List.of(calm, alarm, angel, opening, go, cooling, ready, down, up));
        for (int unit = 0; unit < 3; unit++) all.add(MagiR66.launch(new MagiR66.Launch(unit, 1, true, true, true, Exit.CLEAR, 2, 99.9F, "GEOFRONT B1", 0, .5F)));

        // The packet.
        for (State s : all)
        {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            new ClientboundMagiR66(s, true).encode(buffer);
            check(buffer.readableBytes() < 400 && new ClientboundMagiR66(buffer).equals(new ClientboundMagiR66(s, true)) && buffer.readableBytes() == 0, "the packet carries " + s.title());
        }

        // Its letters are all in the picture.
        JsonObject glyphs = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/projectseele/magi_r66/glyphs.json"))).getAsJsonObject().getAsJsonObject("glyphs");
        StringBuilder said = new StringBuilder("ＭＡＧＩ·MAGIVOTES3/3");
        for (String name : MagiR66.COMPUTERS) said.append(name);
        for (Vote vote : Vote.values()) said.append(MagiStageR66.word(vote));
        for (Result result : Result.values()) said.append(MagiStageR66.word(result)).append(MagiStageR66.english(result));
        for (State s : all)
        {
            said.append(s.title()).append(s.headline());
            s.computers().forEach(c -> said.append(c.reads()).append(c.value()));
            s.rows().forEach(r -> said.append(r.name()).append(r.value()));
        }
        said.append("EMPTY ON LINE MOVING NORMAL FORM STANDBY CHARGED FAULT DOWN");
        for (char c : said.toString().toCharArray()) check(c == ' ' || glyphs.has(String.valueOf(c)), "the picture has the letter " + c);

        // Walking in: it stands as it is.
        MagiStageR66 stage = new MagiStageR66();
        stage.receive(calm, 1000);
        check(!stage.moving(1000) && stage.picture(1000).votes() == 3 && stage.picture(1000).result().equals("正常") && stage.picture(1000).lit() == 0, "the first word is shown settled");
        // A new motion: an empty ring, three votes one after another, then all light up.
        stage.receive(go, 2000);
        check(stage.picture(2000).votes() == 0 && stage.picture(2000).sectors().get(0).word().isEmpty() && stage.picture(2000).result().equals("審議中"), "a new motion empties the ring");
        int last = 0;
        for (long t = 2000; t < 4000; t += 10)
        {
            int votes = stage.picture(t).votes();
            check(votes == last || votes == last + 1, "the count follows vote by vote");
            last = votes;
        }
        long decided = 2000 + MagiStageR66.FIRST + 2 * MagiStageR66.GAP + MagiStageR66.DECIDE;
        check(last == 3 && stage.picture(decided - 1).lit() == 0 && stage.picture(decided).lit() == 1 && stage.picture(decided).result().equals("可決")
                && !stage.moving(decided + 2000), "with the last vote in, the ring lights up together");
        // A refusal: three red flashes, never more than three in a second, done within the main screen's three seconds.
        stage.play(cooling, 10000);
        int flashes = 0;
        boolean red = false;
        List<Long> starts = new ArrayList<>();
        for (long t = 10000; t < 13000; t += 5)
        {
            boolean now = stage.picture(t).alarm();
            if (now && !red) starts.add(t);
            red = now;
        }
        check(starts.size() == 3 && starts.get(2) - starts.get(0) >= 2 * 334 && starts.get(2) < 12600 && !red, "three slow red flashes: " + starts);
        check(stage.picture(12900).result().equals("否決") && stage.picture(12900).votes() == 2, "and the refusal stands");
        // One vote changes: it alone is stamped again, and what it is replaced by waits its turn.
        stage.receive(ready, 20000);
        check(stage.picture(20000).sectors().get(1).word().equals("否定") && stage.picture(20000).result().equals("否決")
                && stage.picture(20000 + MagiStageR66.FIRST).sectors().get(1).word().equals("承認")
                && stage.picture(20000 + MagiStageR66.FIRST).sectors().get(0).flash() == 0, "a changed vote is stamped alone");
        // A state that keeps changing its mind never stamps faster than one every GAP.
        long lastStamp = Long.MIN_VALUE / 2;
        for (long t = 30000; t < 36000; t += 10)
        {
            if (t % 250 == 0) stage.receive(t % 500 == 0 ? cooling : t % 750 == 0 ? go : ready, t);
            for (var sector : stage.picture(t).sectors())
            {
                if (sector.flash() < 1) continue;
                check(t - lastStamp >= MagiStageR66.GAP - 10 || t == lastStamp, "stamps stand apart: " + (t - lastStamp));
                lastStamp = t;
            }
        }
        // The server can replace a motion before its first stamp. The abandoned sequence
        // must not consume the three seconds granted to the actual main-screen motion.
        stage.play(go, 40000);
        stage.play(cooling, 40025);
        stage.play(go, 40050);
        stage.play(cooling, 40075);
        check(stage.picture(40075 + MagiStageR66.FIRST).sectors().get(0).word().equals("承認"),
                "the replacement motion starts its own sequence");
        check(stage.picture(42950).result().equals("否決") && !stage.moving(42950),
                "the new result settles while it still owns the main screen");
        System.out.println("MagiR66Test: " + checks + " checks passed");
    }
}
