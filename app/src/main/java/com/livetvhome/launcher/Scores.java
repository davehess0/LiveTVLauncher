package com.livetvhome.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Scores of games on now (and just finished), from the linked DVR, which looks them up. Asked for
 * at most once a minute, and only while a guide is on screen; with no DVR linked it holds nothing.
 */
public final class Scores {
    private static final Scores INSTANCE = new Scores();
    public static Scores get() { return INSTANCE; }

    private static final long EVERY_MS = 60_000L;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Map<String, String> lines = Collections.emptyMap();
    private volatile long askedAt;
    private volatile boolean asking;

    public void refreshIfStale(Context ctx) { refreshIfStale(ctx, null); }

    /** As above; then, if the scores changed, runs changed on the main thread. */
    public void refreshIfStale(Context ctx, Runnable changed) {
        long now = System.currentTimeMillis();
        if (asking || now - askedAt < EVERY_MS) return;
        Prefs prefs = new Prefs(ctx);
        final String url = prefs.dvrUrl(), key = prefs.dvrKey();
        if (url.isEmpty()) { lines = Collections.emptyMap(); return; }
        asking = true;
        askedAt = now;
        io.execute(() -> {
            Map<String, String> before = lines;
            try {
                lines = new DvrClient(url, key).scores();
            } catch (Exception e) {
                // An older DVR has no scores (HTTP 404), and a DVR that's down is reported elsewhere.
                lines = Collections.emptyMap();
            } finally {
                asking = false;
            }
            if (changed != null && !lines.equals(before)) main.post(changed);
        });
    }

    /** "DAL 17  ·  SEA 21  ·  4:12 - 3rd" for a game on a DVR channel, or null. */
    public String line(Channel ch, Channel.Airing a) {
        if (ch == null || a == null || !ch.dvr) return null;
        return lines.get(ch.dvrId + "@" + a.start);
    }
}
