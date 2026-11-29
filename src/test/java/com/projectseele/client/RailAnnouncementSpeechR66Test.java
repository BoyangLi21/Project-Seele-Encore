package com.projectseele.client;

import java.util.List;

public final class RailAnnouncementSpeechR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static long japanese(RailAnnouncementSpeechR65.Speech speech)
    {
        return speech.clips().stream().filter(clip -> !clip.startsWith("zh/") && !clip.startsWith("en/")).count();
    }

    public static void main(String[] args)
    {
        // Two segments of the Tokaido line at one station: the voice names the line once.
        var both = RailAnnouncementSpeechR65.plan(List.of(
                "東海道線 早川—小田原 西線、東海道線 小田原—鴨宮 西線にお乗り換えいただけます。|可换乘两段东海道线。|Two Tokaido segments."));
        check(both != null && both.clips().size() == 1, "Repeated line name was not merged: " + both);
        var alone = RailAnnouncementSpeechR65.plan(List.of(
                "東海道線 小田原—鴨宮 西線にお乗り換えいただけます。|可换乘东海道线。|Tokaido."));
        check(alone != null && alone.clips().equals(both.clips()), "The merged clip must be the fuller transfer clip");
        // Different lines are still all named.
        var two = RailAnnouncementSpeechR65.plan(List.of(
                "箱根登山線 小田原—強羅、大雄山線 小田原—和田河原にお乗り換えいただけます。|两条线。|Two lines."));
        check(two != null && two.clips().size() == 2, "Different lines must both be spoken: " + two);
        var through = RailAnnouncementSpeechR65.plan(List.of(
                "この列車は箱根登山線 小田原—強羅に直通し、強羅行きです。|直通。|Through."));
        check(through != null && through.clips().size() == 3, "Through-service sentence lost a clip: " + through);

        // Aircraft, boats, cable cars and light rail get their own sentences and a complete voice.
        String flight = "箱根湾—新箱根 航空便|箱根湾—新箱根 航班|Hakone Bay–New Hakone Flight";
        String boat = "芦ノ湖遊覧船 桃源台—箱根町—元箱根|芦之湖游览船|Lake Ashi Cruise";
        String cable = "箱根登山ケーブルカー 早雲山—強羅|箱根登山缆车|Hakone Tozan Cable Car";
        String tozan = "箱根登山線 小田原—強羅|箱根登山线|Hakone Tozan Line";
        String[][] cases = {
                {"gui.mtr.next_route_airplane_announcement_cjk", flight, "新箱根空港|新箱根机场|New Hakone Airport", "3"},
                {"gui.mtr.next_route_boat_announcement_cjk", boat, "元箱根港|元箱根港|Moto-Hakone Port", "3"},
                {"gui.mtr.next_route_boat_light_rail_announcement_cjk", boat, "桃源台港|桃源台港|Togendai Port", "3"},
                {"gui.mtr.next_route_cable_car_announcement_cjk", cable, "早雲山|早云山|Sounzan", "3"},
                {"gui.mtr.next_route_train_light_rail_announcement_cjk", tozan, "強羅|强罗|Gora", "3"},
                {"gui.mtr.light_rail_route_announcement_cjk", tozan, "強羅|强罗|Gora", "3"},
                {"gui.mtr.last_airplane_station_cjk", "新箱根空港|新箱根机场|New Hakone Airport", null, "2"},
                {"gui.mtr.last_boat_station_cjk", "元箱根港|元箱根港|Moto-Hakone Port", null, "2"},
                {"gui.mtr.last_cable_car_station_cjk", "早雲山|早云山|Sounzan", null, "2"},
                {"gui.mtr.next_station_light_rail_announcement_cjk", "強羅|强罗|Gora", null, "1"},
        };
        for (String[] c : cases)
        {
            String[] names = c[2] == null ? new String[]{c[1]} : new String[]{c[1], c[2]};
            String sentence = RailAnnouncementSpeechR65.translated(c[0], names, false);
            check(sentence != null && sentence.split("\\|", -1).length == 3, c[0] + " fell back to MTR's text: " + sentence);
            var voice = RailAnnouncementSpeechR65.plan(List.of(sentence));
            check(voice != null && japanese(voice) == Integer.parseInt(c[3]), c[0] + " has no complete voice: " + sentence + " -> " + voice);
        }

        // Real MTR names: Chinese and English play recorded clips too, and nothing is left for the narrator.
        String tozanReal = "箱根登山線 小田原—強羅|箱根登山线 小田原—强罗|Hakone Tozan Line Odawara–Gōra";
        String gora = "強羅|强罗|Gōra";
        var next = RailAnnouncementSpeechR65.plan(List.of(RailAnnouncementSpeechR65.translated(
                "gui.mtr.next_station_announcement_cjk", new String[]{gora}, false)));
        check(next != null && next.clips().size() == 3 && next.chinese().isEmpty() && next.english().isEmpty(),
                "Next station in three recorded languages: " + next);
        var throughAll = RailAnnouncementSpeechR65.plan(List.of(RailAnnouncementSpeechR65.translated(
                "gui.mtr.next_route_train_announcement_cjk", new String[]{tozanReal, gora}, false)));
        check(throughAll != null && throughAll.clips().size() == 9 && throughAll.chinese().isEmpty() && throughAll.english().isEmpty(),
                "Through service in three recorded languages: " + throughAll);
        check(throughAll.clips().get(3).startsWith("zh/") && throughAll.clips().get(6).startsWith("en/"), "Japanese, then Chinese, then English");
        String west = "東海道線 早川—小田原 西線|东海道线 早川—小田原 西线|Tōkaidō Line Hayakawa–Odawara West";
        String east = "東海道線 小田原—鴨宮 西線|东海道线 小田原—鸭宫 西线|Tōkaidō Line Odawara–Kamonomiya West";
        String daiyuzan = "大雄山線 小田原—和田河原|大雄山线 小田原—和田河原|Daiyūzan Line Odawara–Wadagahara";
        var tokaido = RailAnnouncementSpeechR65.plan(List.of(RailAnnouncementSpeechR65.translated("gui.mtr.interchange_announcement_cjk",
                new String[]{RailAnnouncementSpeechR65.interchangeNames(List.of(west, east))}, false)));
        check(tokaido != null && tokaido.clips().size() == 3 && tokaido.chinese().isEmpty() && tokaido.english().isEmpty(),
                "Two Tokaido segments are one line in every language: " + tokaido);
        var mixed = RailAnnouncementSpeechR65.plan(List.of(RailAnnouncementSpeechR65.translated("gui.mtr.interchange_announcement_cjk",
                new String[]{RailAnnouncementSpeechR65.interchangeNames(List.of(west, east, daiyuzan))}, false)));
        check(mixed != null && mixed.clips().size() == 6, "Tokaido once and Daiyuzan once in every language: " + mixed);
        check(mixed.clips().get(2).startsWith("zh/transfer_") && mixed.clips().get(4).startsWith("en/transfer_"),
                "A line list keeps its spoken opening in Chinese and English: " + mixed);
        System.out.println("Rail announcement line names merge, remain complete, cover every vehicle and speak three languages");
    }
}
