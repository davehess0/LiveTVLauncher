package com.livetvhome.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract.WatchNextPrograms;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Continue Watching from Prime Video, Disney+, Netflix and Hulu. The services have no API for it, but
 * their apps can publish what you're in the middle of to Android TV's own "Watch Next" list, and an
 * app you've given READ_TV_LISTINGS may read the entries they mark searchable. What an app doesn't
 * publish there can't be shown. Nothing leaves the device.
 */
public final class WatchNextStore {
    /** Made on first use, so the plain rules below can be tested without Android. */
    private static final class Holder { static final WatchNextStore INSTANCE = new WatchNextStore(); }
    public static WatchNextStore get() { return Holder.INSTANCE; }

    /** PlexClient.Item.source of these titles. */
    public static final String SOURCE = "watchnext";
    public static final String PERMISSION = "android.permission.READ_TV_LISTINGS";

    /** The services, by name, with the start of their apps' package names (some boxes have variants). */
    static final String[][] SERVICES = {
            {"Prime Video", "com.amazon.amazonvideo.livingroom"},
            {"Disney+", "com.disney.disneyplus"},
            {"Netflix", "com.netflix."},
            {"Hulu", "com.hulu."},
    };

    /** Apps leave old entries behind for months: anything not watched for this long is left out. */
    private static final long MAX_AGE_MS = 90L * 24 * 3600_000L;

    // Named columns: with none given, some TVs' own list of them has one their table lacks, and the query fails.
    private static final String[] COLUMNS = {
            WatchNextPrograms.COLUMN_PACKAGE_NAME,
            WatchNextPrograms.COLUMN_TITLE,
            WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            WatchNextPrograms.COLUMN_POSTER_ART_URI,
            WatchNextPrograms.COLUMN_INTENT_URI,
            WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
            WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            WatchNextPrograms.COLUMN_DURATION_MILLIS,
    };

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<ChannelStore.Listener> listeners = new ArrayList<>();
    private volatile List<PlexClient.Item> items = Collections.emptyList();
    private volatile Map<String, Integer> counts = Collections.emptyMap();
    private String shownKey = ""; // io thread only

    public void addListener(ChannelStore.Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(ChannelStore.Listener l) { listeners.remove(l); }

    /** What's in progress in the streaming apps, most recently watched first. */
    public List<PlexClient.Item> items() { return items; }
    /** How many titles a service (by name) has in the row. */
    public int count(String service) { Integer n = counts.get(service); return n == null ? 0 : n; }

    public static boolean allowed(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Reads the list again. It's on this device, so this is quick; listeners hear only about changes. */
    public void refresh(Context ctx) {
        Context app = ctx.getApplicationContext();
        io.execute(() -> {
            List<PlexClient.Item> now = new ArrayList<>();
            if (new Prefs(app).streamingContinue() && allowed(app)) {
                try {
                    now = read(app);
                } catch (Exception e) { // no TV listings on this device (a phone), or its provider failed
                    AppLog.w("Streaming", "Couldn't read Watch Next (" + e.getClass().getSimpleName() + ")");
                }
            }
            StringBuilder key = new StringBuilder();
            Map<String, Integer> n = new HashMap<>();
            for (PlexClient.Item it : now) {
                key.append(it.appPackage).append('|').append(it.title).append('|').append(it.subtitle).append('|')
                        .append(it.viewOffsetMs).append('|').append(it.posterUrl).append('|').append(it.intentUri).append('\n');
                String s = serviceName(it.appPackage);
                n.put(s, (n.containsKey(s) ? n.get(s) : 0) + 1);
            }
            if (key.toString().equals(shownKey)) return;
            shownKey = key.toString();
            items = now;
            counts = n;
            AppLog.i("Streaming", "Continue Watching from streaming apps: " + (n.isEmpty() ? "none" : n));
            main.post(() -> { for (ChannelStore.Listener l : new ArrayList<>(listeners)) l.onChannelsChanged(); });
        });
    }

    private static List<PlexClient.Item> read(Context app) {
        List<PlexClient.Item> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        // No selection: Android refuses one from an ordinary app, so the filtering is done here.
        try (Cursor c = app.getContentResolver().query(WatchNextPrograms.CONTENT_URI, COLUMNS, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String pkg = c.getString(0), title = c.getString(1);
                String service = serviceName(pkg);
                if (service == null || title == null || title.trim().isEmpty()) continue;
                int type = c.isNull(6) ? -1 : c.getInt(6);
                long engaged = c.getLong(7), position = Math.max(0, c.getLong(8)), duration = Math.max(0, c.getLong(9));
                if (!inProgress(type, position, duration, engaged, now)) continue;
                if (!Apps.installed(app, pkg)) continue; // not allowed in this profile
                PlexClient.Item it = new PlexClient.Item();
                it.source = SOURCE;
                it.appPackage = pkg;
                it.intentUri = c.getString(5);
                it.title = title.trim();
                it.subtitle = subtitle(service, c.getString(2), c.getString(3));
                String art = c.getString(4);
                it.posterUrl = art != null && art.startsWith("http") ? art : null;
                it.viewOffsetMs = position;
                it.durationMs = duration;
                it.lastViewedAt = engaged / 1000;
                out.add(it);
            }
        }
        out.sort((a, b) -> Long.compare(b.lastViewedAt, a.lastViewedAt));
        return out;
    }

    /** "Netflix" for its app's package name; null for an app that isn't one of the services. */
    static String serviceName(String pkg) {
        if (pkg != null) for (String[] s : SERVICES) if (pkg.startsWith(s[1])) return s[0];
        return null;
    }

    /** Something you're partway through, or its next episode: not a promotion, finished or long abandoned. */
    static boolean inProgress(int type, long positionMs, long durationMs, long engagedMs, long now) {
        if (type != WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE && type != WatchNextPrograms.WATCH_NEXT_TYPE_NEXT) return false;
        if (engagedMs > 0 && now - engagedMs > MAX_AGE_MS) return false;
        return durationMs <= 0 || positionMs < durationMs * 0.95;
    }

    /** "Hulu · S2 E5", or just the service for a movie. */
    static String subtitle(String service, String season, String episode) {
        StringBuilder b = new StringBuilder();
        if (season != null && !season.trim().isEmpty()) b.append('S').append(season.trim());
        if (episode != null && !episode.trim().isEmpty()) b.append(b.length() > 0 ? " E" : "E").append(episode.trim());
        return b.length() == 0 ? service : service + " · " + b;
    }

    /**
     * Puts the streaming titles among the others by when they were watched. The others keep their own
     * order, and ones with no time (Jellyfin, Emby) are passed over.
     */
    static List<PlexClient.Item> merge(List<PlexClient.Item> others, List<PlexClient.Item> streaming) {
        List<PlexClient.Item> out = new ArrayList<>(others.size() + streaming.size());
        int s = 0;
        for (PlexClient.Item o : others) {
            while (o.lastViewedAt > 0 && s < streaming.size() && streaming.get(s).lastViewedAt > o.lastViewedAt) out.add(streaming.get(s++));
            out.add(o);
        }
        while (s < streaming.size()) out.add(streaming.get(s++));
        return out;
    }

    /** Opens the title in its own app; if its link doesn't work, just opens the app. */
    public static void open(Activity a, PlexClient.Item it) {
        AppLog.i("Streaming", "Open in " + serviceName(it.appPackage));
        if (it.intentUri != null && !it.intentUri.isEmpty()) {
            try {
                // The link is whatever the other app wrote, so it may only open that same app.
                Intent i = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME);
                i.setSelector(null);
                i.setPackage(it.appPackage);
                if (i.getComponent() != null && !it.appPackage.equals(i.getComponent().getPackageName())) i.setComponent(null);
                i.setFlags(i.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(i);
                Usage.used("app_opened"); // which app isn't recorded
                return;
            } catch (java.net.URISyntaxException | RuntimeException e) {
                AppLog.w("Streaming", serviceName(it.appPackage) + "'s link didn't open (" + e.getClass().getSimpleName() + "); opening the app");
            }
        }
        Apps.launch(a, it.appPackage);
    }
}
