package com.projectseele.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Native MTR gives each announcement clause to mergeStations before it flattens the languages. */
public final class RailAnnouncementSpeechR65
{
    /** Clips in playing order (Japanese, Chinese, English); text in a language no clips could cover is narrated. */
    public record Speech(List<String> clips, String chinese, String english) {}

    /**
     * One language's clip table. R66: an optional third column names the public line a route, transfer or
     * through clip speaks, so a line met by several of its segments is named once.
     */
    private record Voice(Map<String, String> clips, Map<String, String> families, Set<String> bare, List<String> tokens,
                         String skip, List<String> skipWords)
    {
        List<String> cut(String sentence)
        {
            var result = new ArrayList<String>();
            int at = 0;
            String lastFamily = null;
            scan:
            while (at < sentence.length())
            {
                if (skip.indexOf(sentence.charAt(at)) >= 0) { at++; continue; }
                for (String word : skipWords)
                    if (sentence.startsWith(word, at)) { at += word.length(); continue scan; }
                String token = null;
                for (String key : tokens)
                    if (sentence.startsWith(key, at)) { token = key; break; }
                if (token == null) return null;
                String family = families.get(token);
                // Keep the clip that says more: a transfer or through clip over a bare repeat of the same line.
                if (family != null && family.equals(lastFamily)) { if (!bare.contains(token)) result.set(result.size() - 1, clips.get(token)); }
                else result.add(clips.get(token));
                lastFamily = family;
                at += token.length();
            }
            return result;
        }
    }

    private static final Map<String, String> STATIONS = table("stations", true);
    private static final Voice JA = voice(phrases(), "、 ", List.of());
    private static final Voice ZH = voice(table("phrases_zh", false), "、，。 ", List.of());
    private static final Voice EN = voice(table("phrases_en", false), " ,.", List.of("and "));

    private static Map<String, String> table(String name, boolean required)
    {
        Map<String, String> result = new HashMap<>();
        var in = RailAnnouncementSpeechR65.class.getResourceAsStream("/assets/projectseele_rail/" + name + ".tsv");
        if (in == null)
        {
            if (required) throw new IllegalStateException("Rail voice table " + name + " missing");
            return Map.of();
        }
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
        {
            reader.lines().forEach(line -> {
                String[] row = line.split("\t", 2);
                result.put(row[0], row[1]);
            });
        }
        catch (IOException ex) { throw new IllegalStateException("Rail voice table " + name, ex); }
        return Map.copyOf(result);
    }

    private static Map<String, String> phrases()
    {
        var result = new HashMap<>(table("phrases", true));
        STATIONS.forEach((name, clip) -> result.put("次は、" + name + "です。", clip));
        return result;
    }

    private static Voice voice(Map<String, String> table, String skip, List<String> skipWords)
    {
        var clips = new HashMap<String, String>();
        var families = new HashMap<String, String>();
        var bare = new java.util.HashSet<String>();
        table.forEach((text, value) -> {
            String[] columns = value.split("\t", 2);
            clips.put(text, columns[0]);
            if (columns.length > 1 && !columns[1].isEmpty()) families.put(text, columns[1]);
            if (columns[0].contains("/route_")) bare.add(text);
        });
        var tokens = clips.keySet().stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();
        return new Voice(Map.copyOf(clips), Map.copyOf(families), Set.copyOf(bare), tokens, skip, skipWords);
    }

    static String[] languages(String name)
    {
        String[] parts = name.split("\\|\\|", 2)[0].split("\\|", -1);
        if (parts.length != 3) return null;
        parts[0] = parts[0].replace("NERV", "ネルフ");
        return parts;
    }

    public static String interchangeNames(List<?> routes)
    {
        List<String> jp = new ArrayList<>(), zh = new ArrayList<>(), en = new ArrayList<>();
        for (Object route : routes)
        {
            String[] parts = languages((String)route);
            if (parts == null || !JA.clips().containsKey(parts[0])) return null;
            jp.add(parts[0]); zh.add(parts[1]); en.add(parts[2]);
        }
        return jp.isEmpty() ? null : String.join("、", jp) + "|" + String.join("、", zh) + "|" + String.join(" and ", en);
    }

    static String translated(String label, String[] args, boolean terminal)
    {
        if (args.length == 0) return null;
        String[] a = languages(args[0]);
        if (a == null) return null;
        String[] b = args.length > 1 ? languages(args[1]) : null;
        return switch (label)
        {
            case "gui.mtr.next_station_announcement_cjk" -> !STATIONS.containsKey(a[0]) ? null : terminal
                    ? "次は、終点、"+a[0]+"です。|下一站是终点站"+a[1]+"。|Next and final station: "+a[2]+"."
                    : "次は、"+a[0]+"です。|下一站是"+a[1]+"。|Next station: "+a[2]+".";
            case "gui.mtr.next_station_light_rail_announcement_cjk" -> !STATIONS.containsKey(a[0]) ? null
                    : "次は、"+a[0]+"です。|下一站是"+a[1]+"。|Next station: "+a[2]+".";
            // R66: aircraft, boats, cable cars and light rail no longer fall back to MTR's Cantonese-style sentences.
            case "gui.mtr.next_route_airplane_announcement_cjk" -> b == null ? null :
                    "この便は"+a[0]+"に直通し、"+b[0]+"行きです。|本航班直通"+a[1]+"，开往"+b[1]+"。|This flight continues on "+a[2]+" to "+b[2]+".";
            case "gui.mtr.next_route_boat_announcement_cjk" -> b == null ? null :
                    "この船は"+a[0]+"に直通し、"+b[0]+"行きです。|本船直通"+a[1]+"，开往"+b[1]+"。|This vessel continues on "+a[2]+" to "+b[2]+".";
            case "gui.mtr.next_route_boat_light_rail_announcement_cjk" -> b == null ? null :
                    "この船は"+a[0]+"に直通し、"+b[0]+"行きです。|本船直通"+a[1]+"，开往"+b[1]+"，沿途各站停靠。|This vessel continues on "+a[2]+" to "+b[2]+", calling at all stops.";
            case "gui.mtr.next_route_cable_car_announcement_cjk" -> b == null ? null :
                    "このケーブルカーは"+a[0]+"に直通し、"+b[0]+"行きです。|本缆车直通"+a[1]+"，开往"+b[1]+"。|This cable car continues on "+a[2]+" to "+b[2]+".";
            case "gui.mtr.next_route_train_light_rail_announcement_cjk" -> b == null ? null :
                    "この電車は"+a[0]+"に直通し、"+b[0]+"行きです。|本次列车直通"+a[1]+"，开往"+b[1]+"，沿途各站停靠。|This train continues on "+a[2]+" to "+b[2]+", calling at all stops.";
            case "gui.mtr.light_rail_route_announcement_cjk" -> b == null ? null :
                    "この電車は"+a[0]+"、"+b[0]+"行きです。|本次列车为"+a[1]+"，开往"+b[1]+"。|This is the "+a[2]+" to "+b[2]+".";
            case "gui.mtr.last_airplane_station_cjk" -> "この便は"+a[0]+"行きです。|本航班开往"+a[1]+"。|This flight is bound for "+a[2]+".";
            case "gui.mtr.last_boat_station_cjk" -> "この船は"+a[0]+"行きです。|本船开往"+a[1]+"。|This vessel is bound for "+a[2]+".";
            case "gui.mtr.last_cable_car_station_cjk" -> "このケーブルカーは"+a[0]+"行きです。|本缆车开往"+a[1]+"。|This cable car is bound for "+a[2]+".";
            case "gui.mtr.interchange_announcement_cjk" ->
                    a[0]+"にお乗り換えいただけます。|可换乘"+a[1]+"。|Interchange for "+a[2]+".";
            case "gui.mtr.connecting_station_announcement_cjk" ->
                    a[0]+"でお乗り換えです。|可在"+a[1]+"换乘。|Change at "+a[2]+".";
            case "gui.mtr.connecting_station_interchange_announcement_part_cjk" -> b == null ? null :
                    b[0]+"では、"+a[0]+"にお乗り換えいただけます。|在"+b[1]+"可换乘"+a[1]+"。|Change at "+b[2]+" for "+a[2]+".";
            case "gui.mtr.connecting_station_part_cjk" -> String.join("|", a);
            case "gui.mtr.next_route_train_announcement_cjk" -> b == null ? null :
                    "この列車は"+a[0]+"に直通し、"+b[0]+"行きです。|本次列车直通"+a[1]+"，开往"+b[1]+"。|This train continues on "+a[2]+" to "+b[2]+".";
            case "gui.mtr.next_station_cjk" -> "次は"+a[0]+"です。|下一站："+a[1]+"。|Next: "+a[2]+".";
            case "gui.mtr.this_station_cjk" -> "ただいま、"+a[0]+"です。|本站："+a[1]+"。|This station: "+a[2]+".";
            case "gui.mtr.last_train_station_cjk" -> "この列車は"+a[0]+"行きです。|本次列车开往"+a[1]+"。|This train is bound for "+a[2]+".";
            default -> null;
        };
    }

    public static Speech plan(List<String> clauses)
    {
        var clips = new ArrayList<String>();
        var spokenChinese = new ArrayList<String>();
        var spokenEnglish = new ArrayList<String>();
        var chinese = new LinkedHashSet<String>();
        var english = new LinkedHashSet<String>();
        for (String clause : new LinkedHashSet<>(clauses))
        {
            String[] row = languages(clause);
            if (row == null) return null;
            var japanese = JA.cut(row[0]);
            if (japanese == null) return null;
            clips.addAll(japanese);
            // R66: Chinese and English have their own recorded clips; only an uncovered clause falls to the narrator.
            var zh = ZH.cut(row[1]);
            if (zh != null) spokenChinese.addAll(zh); else chinese.add(row[1]);
            var en = EN.cut(row[2]);
            if (en != null) spokenEnglish.addAll(en); else english.add(row[2]);
        }
        if (clips.isEmpty()) return null;
        clips.addAll(spokenChinese);
        clips.addAll(spokenEnglish);
        return new Speech(List.copyOf(clips), String.join(" ", chinese), String.join(" ", english));
    }

    private RailAnnouncementSpeechR65() {}
}
