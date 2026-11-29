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
        System.out.println("Rail announcement line names merge and remain complete");
    }
}
