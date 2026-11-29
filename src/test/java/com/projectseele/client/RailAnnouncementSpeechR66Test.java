package com.projectseele.client;

import java.util.List;

public final class RailAnnouncementSpeechR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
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
            check(voice != null && voice.clips().size() == Integer.parseInt(c[3]), c[0] + " has no complete voice: " + sentence + " -> " + voice);
        }
        System.out.println("Rail announcement line names merge, remain complete, and cover every vehicle");
    }
}
