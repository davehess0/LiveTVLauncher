package com.livetvhome.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Cached Plex rows (Continue Watching, Recently Added Movies) + how to open an item. */
public final class PlexStore {
    private static final PlexStore INSTANCE = new PlexStore();
    public static PlexStore get() { return INSTANCE; }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<ChannelStore.Listener> listeners = new ArrayList<>();
    private volatile PlexClient.Library lib;
    private volatile String status = "";
    private volatile long loadedAt;
    private volatile boolean loading;
    private volatile long lastRediscover;
    /** Plex Discover rows, kept for a few hours (they change slowly), and when they were read. */
    private volatile List<PlexClient.Row> discover = java.util.Collections.emptyList();
    private volatile long discoverAt;
    private static final long DISCOVER_MAX_AGE_MS = 3 * 3600_000L;

    /** Read the Discover rows again on the next refresh (after a Watchlist change or switching them on). */
    public void forgetDiscover() { discoverAt = 0; }

    public PlexClient.Library library() { return lib; }
    public String status() { return status; }

    public void addListener(ChannelStore.Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(ChannelStore.Listener l) { listeners.remove(l); }

    public void refreshIfStale(Context ctx, long maxAgeMs) {
        if (System.currentTimeMillis() - loadedAt > maxAgeMs) refresh(ctx);
    }

    public void refresh(Context ctx) {
        Prefs p = new Prefs(ctx);
        if (p.plexUrl().isEmpty() || p.plexToken().isEmpty()) { lib = null; status = "Plex not connected"; return; }
        if (loading) return;
        loading = true;
        final String base = p.plexUrl(), token = p.plexToken(), cid = p.clientId(), user = p.plexUserToken();
        io.execute(() -> {
            try {
                PlexClient pc = new PlexClient(cid);
                try {
                    lib = pc.load(base, token);
                } catch (Exception first) {
                    // The server may have a new address (or need its secure one): look it up again, at most
                    // every 10 minutes, with the saved plex.tv sign-in.
                    long now = System.currentTimeMillis();
                    if (user.isEmpty() || now - lastRediscover < 10 * 60_000L) throw first;
                    lastRediscover = now;
                    AppLog.w("Plex", "Server at " + base + " didn't answer (" + first.getClass().getSimpleName() + "); looking it up again");
                    String[] s = pc.findServer(user);
                    p.setPlexUrl(s[0]);
                    p.setPlexToken(s[1]);
                    lib = pc.load(s[0], s[1]);
                }
                // The plex.tv sign-in, or (linked before that was saved) the server's own key, as the
                // Watchlist rows do: on your own server it's your account's key.
                addSharedContinueWatching(pc, user.isEmpty() ? token : user, lib);
                status = lib.serverName;
                loadedAt = System.currentTimeMillis();
                AppLog.i("Plex", "Loaded " + lib.serverName + ": " + lib.continueWatching.size() + " continue watching, "
                        + lib.recentMovies.size() + " recent movies");
            } catch (Exception e) {
                AppLog.problem("Plex", "Library refresh failed", e);
                status = "Can't reach Plex server";
                loadedAt = System.currentTimeMillis() - 4 * 60_000L;
            } finally {
                loading = false;
                notifyListeners();
            }
            loadDiscover(p);
        });
    }

    /** Other servers you can use: {base, token, name, machineId}, looked up again every few hours. */
    private volatile List<String[]> shared = java.util.Collections.emptyList();
    private volatile long sharedAt;

    /**
     * Continue Watching from every server you can use, not only the one linked in Settings: the
     * shared servers' On Deck too, newest first. Needs the plex.tv sign-in (Settings, Plex).
     */
    private void addSharedContinueWatching(PlexClient pc, String user, PlexClient.Library l) {
        if (user.isEmpty()) { AppLog.i("Plex", "Continue Watching: no plex.tv sign-in, so only " + l.serverName); return; }
        long now = System.currentTimeMillis();
        if (now - sharedAt > 6 * 3600_000L) {
            try {
                shared = pc.otherServers(user, l.machineId);
                StringBuilder names = new StringBuilder();
                for (String[] s : shared) names.append(names.length() > 0 ? ", " : "").append(s[2]);
                AppLog.i("Plex", "Continue Watching also from " + shared.size() + (shared.size() == 1 ? " other server" : " other servers")
                        + (names.length() > 0 ? ": " + names : ""));
            } catch (Exception e) {
                AppLog.w("Plex", "Couldn't list the other Plex servers (" + e.getMessage() + ")");
            }
            sharedAt = now;
        }
        if (shared.isEmpty()) return;
        List<PlexClient.Item> all = new ArrayList<>(l.continueWatching);
        boolean failed = false;
        for (String[] s : shared) {
            try {
                List<PlexClient.Item> deck = pc.onDeck(s[0], s[1], s[3], s[2]);
                AppLog.i("Plex", "Continue Watching: " + deck.size() + " from \"" + s[2] + "\"");
                all.addAll(deck);
            } catch (Exception e) {
                failed = true; // its address may have changed: look the servers up again next time
                AppLog.w("Plex", "Continue Watching: \"" + s[2] + "\" didn't answer (" + e.getClass().getSimpleName() + ")");
            }
        }
        if (failed) sharedAt = 0;
        all.sort((a, b) -> Long.compare(b.lastViewedAt, a.lastViewedAt));
        l.continueWatching.clear();
        l.continueWatching.addAll(all.subList(0, Math.min(30, all.size())));
    }

    private void notifyListeners() {
        main.post(() -> { for (ChannelStore.Listener l : new ArrayList<>(listeners)) l.onChannelsChanged(); });
    }

    /** Trending rows and the Watchlist (on the io thread, after the server's own rows are showing). */
    private void loadDiscover(Prefs p) {
        PlexClient.Library l = lib;
        if (l == null) return;
        if (!p.plexDiscoverRows()) {
            discover = java.util.Collections.emptyList();
            if (!l.discover.isEmpty()) { l.discover = discover; notifyListeners(); }
            return;
        }
        if (System.currentTimeMillis() - discoverAt > DISCOVER_MAX_AGE_MS) {
            // The plex.tv sign-in; links made before it was saved only have the server's token
            // (the same thing for the server's owner).
            String user = p.plexUserToken().isEmpty() ? p.plexToken() : p.plexUserToken();
            discover = new PlexClient(p.clientId()).discoverRows(user, p.plexUrl(), p.plexToken());
            discoverAt = System.currentTimeMillis();
        }
        l.discover = discover;
        if (!discover.isEmpty()) notifyListeners();
    }

    /** Open a movie/episode: in the Plex app (deep link), or in the built-in player. */
    public static void open(Activity a, PlexClient.Item it) { open(a, it, false); }

    /** fromStart: play from the beginning instead of resuming where it was left off. */
    public static void open(Activity a, PlexClient.Item it, boolean fromStart) {
        if ("dvr".equals(it.source)) { DvrStore.open(a, it, fromStart); return; }
        if (!"plex".equals(it.source)) { MediaStore.open(a, it, fromStart); return; } // Jellyfin / Emby
        Prefs p = new Prefs(a);
        if (Prefs.PLEX_BUILTIN.equals(p.plexPlayer()) && it.partKey != null) {
            AppLog.i("Plex", "Play in built-in player: " + it.title + (fromStart ? " (from the beginning)" : ""));
            Intent i = PlayerActivity.plexIntent(a, it, it.serverBase != null ? it.serverBase : p.plexUrl(),
                    it.serverToken != null ? it.serverToken : p.plexToken());
            if (it.machineId != null) i.putExtra("machineId", it.machineId);
            if (fromStart) i.putExtra("startMs", 0L);
            a.startActivity(i);
            return;
        }
        AppLog.i("Plex", "Open in Plex app: " + it.title + (fromStart ? " (from the beginning)" : ""));
        openInPlexApp(a, it.machineId, it.ratingKey, fromStart ? 0 : it.viewOffsetMs);
    }

    /**
     * OK on a poster: when it's partly watched, a menu with "Resume from 1:07:57" and "Start from the
     * beginning"; otherwise just play it.
     */
    public static void choose(Activity a, android.view.View anchor, PlexClient.Item it) {
        if ("discover".equals(it.source)) { details(a, it); return; }
        if (WatchNextStore.SOURCE.equals(it.source)) { WatchNextStore.open(a, it); return; } // resumes in its own app
        if (it.viewOffsetMs < 60_000L) { open(a, it, true); return; }
        AppMenu.show(a, anchor, new String[]{"Resume from " + clock(it.viewOffsetMs), "Start from the beginning"},
                new Runnable[]{() -> open(a, it, false), () -> open(a, it, true)});
    }

    /** A title from Plex Discover that isn't on the server: what it is, and a Watchlist button. */
    private static void details(Activity a, PlexClient.Item it) {
        StringBuilder msg = new StringBuilder(it.subtitle);
        if (!it.rating.isEmpty()) msg.append("  ·  ★ ").append(it.rating);
        if (!it.summary.isEmpty()) msg.append("\n\n").append(it.summary);
        msg.append("\n\nNot in your Plex library.");
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a)
                .setTitle(it.title)
                .setMessage(msg.toString())
                .setNegativeButton("Close", null);
        if (!it.discoverKey.isEmpty()) {
            b.setPositiveButton(it.onWatchlist ? "Remove from Watchlist" : "Add to Watchlist", (d, w) -> {
                Prefs p = new Prefs(a);
                String user = p.plexUserToken().isEmpty() ? p.plexToken() : p.plexUserToken();
                boolean on = !it.onWatchlist;
                Context app = a.getApplicationContext();
                INSTANCE.io.execute(() -> {
                    try {
                        new PlexClient(p.clientId()).setOnWatchlist(user, it.discoverKey, on);
                        AppLog.i("Plex", (on ? "Added to" : "Removed from") + " the Watchlist: " + it.title);
                        INSTANCE.main.post(() -> Toast.makeText(app, on ? "Added to your Plex Watchlist"
                                : "Removed from your Plex Watchlist", Toast.LENGTH_SHORT).show());
                        INSTANCE.forgetDiscover();
                        INSTANCE.main.post(() -> INSTANCE.refresh(app));
                    } catch (Exception e) {
                        AppLog.w("Plex", "Watchlist change failed for " + it.title + " (" + e.getMessage() + ")");
                        INSTANCE.main.post(() -> Toast.makeText(app, "Couldn't change the Plex Watchlist", Toast.LENGTH_SHORT).show());
                    }
                });
            });
        }
        try { b.show(); } catch (Exception ignored) { }
    }

    private static String clock(long ms) {
        long s = ms / 1000, h = s / 3600, m = s / 60 % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", m, s % 60);
    }

    /**
     * Open an item in the Plex app and get it playing.
     *
     * 1. Deep link with autoPlay (and the older START_PLAYBACK extra, for versions that still read it).
     *    Recent Plex releases (2026.18+) often open but ignore the "play" part.
     * 2. So a few seconds later, also ask the Plex app to play it through Plex's own remote-control
     *    ("Companion") API on this device, the way Plex remote apps do. That needs the Plex app's
     *    "Advertise as player" / remote control setting on; if it isn't, the app is simply left open.
     */
    public static void openInPlexApp(Activity a, String ratingKey, long viewOffsetMs) {
        openInPlexApp(a, null, ratingKey, viewOffsetMs);
    }

    /** machineId: the server it's on (null: the one linked in Settings). */
    public static void openInPlexApp(Activity a, String machineId, String ratingKey, long viewOffsetMs) {
        PlexClient.Library lib = INSTANCE.lib;
        String machine = machineId != null ? machineId : lib != null ? lib.machineId : "";
        if (!machine.isEmpty() && ratingKey != null) {
            String uri = "plex://server://" + machine + "/com.plexapp.plugins.library/library/metadata/"
                    + ratingKey + "?viewOffset=" + viewOffsetMs + "&autoPlay=1";
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(Apps.PLEX)
                    .putExtra("android.intent.extra.START_PLAYBACK", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                a.startActivity(i);
                companionPlay(a.getApplicationContext(), machine, ratingKey, viewOffsetMs);
                return;
            } catch (ActivityNotFoundException ignored) {
                // fall through
            }
        }
        Toast.makeText(a, "Opening Plex — this Plex version doesn't accept direct links. "
                + "Settings → Open Plex movies in → Built-in player avoids this.", Toast.LENGTH_LONG).show();
        Apps.launch(a, Apps.PLEX);
    }

    /**
     * Plex Companion: once the Plex app is up, send it "playMedia" on its local control port (32500).
     * Tries for about 12 seconds (the app needs a moment to start), then gives up quietly.
     */
    private static void companionPlay(Context ctx, String serverId, String ratingKey, long offsetMs) {
        Prefs p = new Prefs(ctx);
        String server = p.plexUrl(), token = p.plexToken();
        if (server.isEmpty() || token.isEmpty()) return;
        Uri su = Uri.parse(server);
        String clientId = p.clientId();
        new Thread(() -> {
            long until = System.currentTimeMillis() + 12_000;
            int cmd = 1;
            String lastProblem = "no answer";
            try { Thread.sleep(2500); } catch (InterruptedException e) { return; }
            while (System.currentTimeMillis() < until) {
                try {
                    // Who is the player? (its identifier is needed as the command's target)
                    String res = HdhrClient.get("http://127.0.0.1:32500/resources");
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("machineIdentifier=\"([^\"]+)\"").matcher(res);
                    String target = m.find() ? m.group(1) : "";
                    String url = "http://127.0.0.1:32500/player/playback/playMedia"
                            + "?key=" + Uri.encode("/library/metadata/" + ratingKey)
                            + "&offset=" + Math.max(0, offsetMs)
                            + "&machineIdentifier=" + Uri.encode(serverId)
                            + "&address=" + Uri.encode(su.getHost())
                            + "&port=" + (su.getPort() > 0 ? su.getPort() : 32400)
                            + "&protocol=" + (su.getScheme() != null ? su.getScheme() : "http")
                            + "&token=" + Uri.encode(token)
                            + "&commandID=" + (cmd++);
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setConnectTimeout(2000);
                    c.setReadTimeout(5000);
                    c.setRequestProperty("X-Plex-Client-Identifier", clientId);
                    if (!target.isEmpty()) c.setRequestProperty("X-Plex-Target-Client-Identifier", target);
                    c.setRequestProperty("X-Plex-Token", token);
                    int code = c.getResponseCode();
                    c.disconnect();
                    if (code == 200) {
                        AppLog.i("Plex", "Asked the Plex app to play item " + ratingKey + " (remote control)");
                        return;
                    }
                    lastProblem = "HTTP " + code;
                } catch (Exception e) {
                    lastProblem = e.getClass().getSimpleName();
                }
                try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
            }
            AppLog.w("Plex", "Plex app didn't accept a remote play request (" + lastProblem + "). "
                    + "Turn on remote control in the Plex app (Settings → Advanced → Advertise as player), "
                    + "or use the built-in player.");
        }, "plex-companion").start();
    }
}
