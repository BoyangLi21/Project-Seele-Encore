package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;

public final class TvMissionAlertR30Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception
    {
        // Owner, 2026-12-05: the three R30 lines open every full alert, in order.
        check("pa_signal_r30".equals(TvMissionAlertR30.reportPa(0, true)), "First report: abnormal signal");
        check("pa_blue_r30".equals(TvMissionAlertR30.reportPa(1, true)), "Second report: pattern blue");
        check("pa_alert_r30".equals(TvMissionAlertR30.reportPa(2, true)), "Third report after the first two: battle stations, no second 'Angel approaching'");
        // Resumed at the third report after the Sachiel prologue: the complete announcement, never two battle-stations lines.
        check("pa_combat_r31".equals(TvMissionAlertR30.reportPa(2, false)), "Resumed alert keeps pa_combat_r31");
        check(TvMissionAlertR30.reportPa(3, true) == null && TvMissionAlertR30.reportPa(4, false) == null, "The last two reports are chat only");
        // The first report lands on a siren burst (every 60 ticks), so that burst plays under it.
        check(TvMissionAlertR30.FIRST_REPORT > 20 && TvMissionAlertR30.FIRST_REPORT % 60 == 0, "First report after the alarm, on a burst");

        var sounds = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/projectseele/sounds.json"))).getAsJsonObject();
        var zh = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/projectseele/lang/zh_cn.json"))).getAsJsonObject();
        for (String clip : new String[]{"pa_signal_r30", "pa_blue_r30", "pa_alert_r30", "pa_combat_r31"})
        {
            JsonObject event = sounds.getAsJsonObject(clip);
            check(event != null && ("subtitles.projectseele." + clip).equals(event.get("subtitle").getAsString()), clip + " keeps its subtitle key");
            check(zh.has("subtitles.projectseele." + clip), clip + " has a Chinese subtitle");
            check(Files.isRegularFile(Path.of("src/main/resources/assets/projectseele/sounds/" + clip + ".ogg")), clip + ".ogg is installed");
        }
    }
}
