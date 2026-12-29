package com.livetvhome.launcher;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Which streaming app entries join Continue Watching, and where in the row they go. */
public class WatchNextTest {
    private static final long NOW = 1_800_000_000_000L, DAY = 24 * 3600_000L, MIN = 60_000L;

    @Test public void onlyTheFourServices() {
        assertEquals("Prime Video", WatchNextStore.serviceName("com.amazon.amazonvideo.livingroom"));
        assertEquals("Prime Video", WatchNextStore.serviceName("com.amazon.amazonvideo.livingroom.nvidia"));
        assertEquals("Disney+", WatchNextStore.serviceName("com.disney.disneyplus"));
        assertEquals("Netflix", WatchNextStore.serviceName("com.netflix.ninja"));
        assertEquals("Hulu", WatchNextStore.serviceName("com.hulu.livingroomplus"));
        assertNull(WatchNextStore.serviceName("com.plexapp.android")); // has its own rows already
        assertNull(WatchNextStore.serviceName(null));
    }

    @Test public void leavesOutPromotionsFinishedAndOld() {
        assertTrue(WatchNextStore.inProgress(0, 20 * MIN, 60 * MIN, NOW - DAY, NOW));
        assertTrue(WatchNextStore.inProgress(1, 0, 0, NOW - DAY, NOW));       // next episode, no position
        assertTrue(WatchNextStore.inProgress(0, 20 * MIN, 60 * MIN, 0, NOW)); // no time given
        assertFalse(WatchNextStore.inProgress(2, 0, 60 * MIN, NOW, NOW));     // "new": a promotion
        assertFalse(WatchNextStore.inProgress(3, 0, 60 * MIN, NOW, NOW));     // watchlist
        assertFalse(WatchNextStore.inProgress(0, 59 * MIN, 60 * MIN, NOW, NOW));
        assertFalse(WatchNextStore.inProgress(0, 20 * MIN, 60 * MIN, NOW - 91 * DAY, NOW));
    }

    @Test public void subtitles() {
        assertEquals("Hulu · S2 E5", WatchNextStore.subtitle("Hulu", "2", "5"));
        assertEquals("Hulu · E5", WatchNextStore.subtitle("Hulu", null, "5"));
        assertEquals("Netflix", WatchNextStore.subtitle("Netflix", null, ""));
    }

    @Test public void mergesByTimeKeepingTheOthersInOrder() {
        List<PlexClient.Item> plex = Arrays.asList(item("p9", 9), item("p5", 5), item("jelly", 0));
        List<PlexClient.Item> tv = Arrays.asList(item("s10", 10), item("s7", 7), item("s1", 1));
        assertEquals("[s10, p9, s7, p5, jelly, s1]", titles(WatchNextStore.merge(plex, tv)));
        assertEquals("[s10, s7, s1]", titles(WatchNextStore.merge(Collections.emptyList(), tv)));
        assertEquals("[p9, p5, jelly]", titles(WatchNextStore.merge(plex, Collections.emptyList())));
    }

    private static PlexClient.Item item(String title, long at) {
        PlexClient.Item it = new PlexClient.Item();
        it.title = title;
        it.lastViewedAt = at;
        return it;
    }

    private static String titles(List<PlexClient.Item> l) {
        List<String> t = new ArrayList<>();
        for (PlexClient.Item it : l) t.add(it.title);
        return t.toString();
    }
}
