package com.livetvhome.launcher;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The linked DVR's recordings (for the Recordings row and the red dots in the guide) and the Record
 * actions. With no DVR linked in Settings it holds nothing and does nothing.
 */
public final class DvrStore {
    private static final DvrStore INSTANCE = new DvrStore();
    public static DvrStore get() { return INSTANCE; }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<ChannelStore.Listener> listeners = new ArrayList<>();
    private volatile List<DvrClient.Recording> recs = Collections.emptyList();
    /** channel id + "@" + start → recording, for shows scheduled or recording now. */
    private volatile Map<String, DvrClient.Recording> upcoming = Collections.emptyMap();
    /** The Recordings row, worked out when the list loads. */
    private volatile List<PlexClient.Item> rows = Collections.emptyList();
    private volatile long loadedAt;
    private volatile boolean loading;

    public static boolean linked(Context c) { return !new Prefs(c).dvrUrl().isEmpty(); }

    static DvrClient client(Context c) {
        Prefs p = new Prefs(c);
        return new DvrClient(p.dvrUrl(), p.dvrKey());
    }

    public void addListener(ChannelStore.Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(ChannelStore.Listener l) { listeners.remove(l); }

    public void refreshIfStale(Context ctx, long maxAgeMs) {
        if (System.currentTimeMillis() - loadedAt > maxAgeMs) refresh(ctx);
    }

    public void refresh(Context ctx) {
        if (!linked(ctx)) {
            boolean had = !recs.isEmpty();
            recs = Collections.emptyList();
            upcoming = Collections.emptyMap();
            rows = Collections.emptyList();
            if (had) notifyListeners();
            return;
        }
        if (loading) return;
        loading = true;
        final Context app = ctx.getApplicationContext();
        io.execute(() -> {
            try {
                DvrAddress.pick(app, false); // at home or away: which address answers
                final DvrClient dvr = client(app);
                List<DvrClient.Recording> list = dvr.recordings();
                Map<String, DvrClient.Recording> up = new HashMap<>();
                for (DvrClient.Recording r : list) {
                    if ("scheduled".equals(r.status) || "recording".equals(r.status)) up.put(r.channelId + "@" + r.start, r);
                }
                recs = list;
                upcoming = up;
                rows = build(app, list);
            } catch (Exception e) {
                AppLog.w("DVR", "Couldn't read recordings (" + e.getMessage() + ")");
            } finally {
                loadedAt = System.currentTimeMillis();
                loading = false;
                notifyListeners();
            }
        });
    }

    private void notifyListeners() {
        main.post(() -> { for (ChannelStore.Listener l : new ArrayList<>(listeners)) l.onChannelsChanged(); });
    }

    /** The recording of this airing, if one is scheduled or under way. */
    public DvrClient.Recording upcoming(Channel ch, long start) {
        return ch.dvr ? upcoming.get(ch.dvrId + "@" + start) : null;
    }

    /** Recorded shows for the home screen's Recordings row (see build). */
    public List<PlexClient.Item> rowItems() { return rows; }

    /** Tiles in the Recordings row at most (then All recordings, for everything). */
    static final int ROW_MAX = 12;

    /**
     * The home screen's Recordings row, kept short: what's recording now, then one tile per show with
     * something not watched yet, most recently recorded show first. A show's tile is its next episode
     * to watch (the oldest one not watched), and says how many more are waiting. Watched recordings
     * are left out; All recordings has everything.
     */
    private static List<PlexClient.Item> build(Context c, List<DvrClient.Recording> all) {
        DvrClient dvr = client(c);
        List<PlexClient.Item> out = new ArrayList<>();
        List<DvrClient.Recording> list = new ArrayList<>(all);
        Collections.reverse(list); // the server lists oldest first: newest first now
        // Shows in the order of their newest recording, each with its unwatched episodes (newest first).
        java.util.LinkedHashMap<String, List<DvrClient.Recording>> shows = new java.util.LinkedHashMap<>();
        for (DvrClient.Recording r : list) {
            if (r.bytes <= 0) continue;
            if ("recording".equals(r.status)) {
                if (out.size() < ROW_MAX) out.add(item(dvr, r));
                continue;
            }
            if (!"done".equals(r.status) || r.watched) continue;
            String key = r.title.trim().toLowerCase(java.util.Locale.ROOT);
            List<DvrClient.Recording> eps = shows.get(key);
            if (eps == null) shows.put(key, eps = new ArrayList<>());
            eps.add(r);
        }
        for (List<DvrClient.Recording> eps : shows.values()) {
            if (out.size() >= ROW_MAX) break;
            DvrClient.Recording next = eps.get(eps.size() - 1); // the oldest not watched
            PlexClient.Item it = item(dvr, next);
            if (eps.size() > 1) { // the tile's line is short: the episode and the count, not the date
                String ep = next.episode.isEmpty() ? new java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
                        .format(new java.util.Date(next.start * 1000L)) : next.episode;
                it.subtitle = ep + " · +" + (eps.size() - 1) + " more";
            }
            out.add(it);
        }
        return out;
    }

    /** A recording as a playable item (for the Recordings row, the Recordings screen and the player). */
    static PlexClient.Item item(DvrClient dvr, DvrClient.Recording r) {
        PlexClient.Item it = new PlexClient.Item();
        it.source = "dvr";
        it.ratingKey = r.id;
        it.title = r.title;
        String when = new java.text.SimpleDateFormat("EEE MMM d", java.util.Locale.getDefault()).format(new java.util.Date(r.start * 1000L));
        it.subtitle = ("recording".equals(r.status) ? "● Recording · " : "") + (r.episode.isEmpty() ? "" : r.episode + " · ") + when;
        it.summary = r.synopsis;
        it.posterUrl = r.image.isEmpty() ? null : r.image;
        it.artUrl = it.posterUrl;
        it.partKey = dvr.streamUrl(r.id);
        it.viewOffsetMs = r.position * 1000L;
        it.durationMs = r.lengthSec() * 1000L;
        it.commercials = r.commercials;
        it.frameRate = (float) r.frameRate;
        return it;
    }

    /** Play a recording in the built-in player (it reports where you stopped back to the DVR). */
    public static void open(Activity a, PlexClient.Item it, boolean fromStart) {
        Prefs p = new Prefs(a);
        AppLog.i("DVR", "Play recording: " + it.title + (fromStart ? " (from the beginning)" : ""));
        android.content.Intent i = PlayerActivity.mediaIntent(a, it, p.dvrUrl(), p.dvrKey(), "");
        if (fromStart) i.putExtra("startMs", 0L);
        a.startActivity(i);
    }

    // ---- Hold OK on a recording ----

    /**
     * The menu for a recording in the Recordings row: Resume / Play from the beginning, Mark as
     * watched, Delete (asks first), Stop recording while it records, and All recordings.
     */
    public void recordingMenu(Activity a, android.view.View anchor, PlexClient.Item it) {
        DvrClient.Recording r = null;
        for (DvrClient.Recording x : recs) if (x.id.equals(it.ratingKey)) { r = x; break; }
        if (r == null) { PlexStore.choose(a, anchor, it); return; }
        final DvrClient.Recording rec = r;
        String name = rec.title + (rec.episode.isEmpty() ? "" : " · " + rec.episode);
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (rec.bytes > 0 && rec.position > 30 && !rec.watched) {
            labels.add("▶  Resume from " + clock(rec.position));
            acts.add(() -> open(a, it, false));
            labels.add("Play from the beginning");
            acts.add(() -> open(a, it, true));
        } else if (rec.bytes > 0) {
            labels.add("▶  Play");
            acts.add(() -> open(a, it, true));
        }
        if ("recording".equals(rec.status)) {
            labels.add("■  Stop recording");
            acts.add(() -> act(a, null, "Stopping the recording", d -> d.cancel(rec.id)));
        } else {
            labels.add(rec.watched ? "Mark as not watched" : "Mark as watched");
            acts.add(() -> act(a, null, rec.watched ? "Marked as not watched" : "Marked as watched",
                    d -> d.setWatched(rec.id, !rec.watched)));
            labels.add("Delete recording…");
            acts.add(() -> {
                android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a)
                        .setTitle("Delete " + name + "?")
                        .setMessage("The file is removed from the DVR.")
                        .setPositiveButton("Delete", (x, w) -> act(a, null, "Deleted " + name, d -> d.delete(rec.id)))
                        .setNegativeButton("Cancel", null)
                        .show();
                dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).requestFocus(); // the safe choice is selected
            });
        }
        labels.add("All recordings…");
        acts.add(() -> a.startActivity(new android.content.Intent(a, RecordingsActivity.class)));
        AppMenu.show(a, anchor, labels.toArray(new String[0]), acts.toArray(new Runnable[0]));
    }

    private static String clock(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ---- Record ----

    /** Menu labels and actions for recording a show from the guide (for a DVR channel). */
    public void addRecordItems(Activity a, Channel ch, Channel.Airing ai, List<String> labels, List<Runnable> acts, Runnable after) {
        if (!ch.dvr || ai == null || ai.end <= System.currentTimeMillis() / 1000L) return;
        DvrClient.Recording r = upcoming(ch, ai.start);
        // A movie: "Record this movie", no series. An episode: "Record this episode". Anything else
        // (a game, the news, a special): "Record this", with series only if the guide links it to one.
        boolean episode = !ai.movie && (!ai.episodeNumber.isEmpty() || !ai.episodeTitle.isEmpty());
        boolean series = episode || (!ai.movie && !ai.seriesId.isEmpty());
        if (r == null) {
            labels.add(ai.movie ? "● Record this movie" : episode ? "● Record this episode" : "● Record this");
            acts.add(() -> act(a, after, "Recording " + ai.title, d -> { d.record(ch.dvrId, ai.start); Usage.used("recording_scheduled"); }));
        } else {
            labels.add("recording".equals(r.status) ? "■ Stop recording" : "Cancel this recording");
            acts.add(() -> act(a, after, "recording".equals(r.status) ? "Stopping the recording" : "Recording cancelled", d -> d.cancel(r.id)));
        }
        if (!series) return;
        labels.add("●● Record new episodes");
        acts.add(() -> act(a, after, ai.title + ": new episodes will be recorded", d -> { d.recordSeries(ch.dvrId, ai.start, "new", true); Usage.used("series_rule_set"); }));
        labels.add("●● Record every episode I don't have");
        acts.add(() -> act(a, after, ai.title + ": every episode you don't have will be recorded", d -> { d.recordSeries(ch.dvrId, ai.start, "all", true); Usage.used("series_rule_set"); }));
    }

    private interface Call { void run(DvrClient d) throws Exception; }

    private void act(Activity a, Runnable after, String done, Call call) {
        DvrClient d = client(a);
        Context app = a.getApplicationContext();
        io.execute(() -> {
            String msg = done;
            try {
                call.run(d);
                AppLog.i("DVR", done);
                List<DvrClient.Recording> list = d.recordings();
                Map<String, DvrClient.Recording> up = new HashMap<>();
                for (DvrClient.Recording r : list) {
                    if ("scheduled".equals(r.status) || "recording".equals(r.status)) up.put(r.channelId + "@" + r.start, r);
                }
                recs = list;
                upcoming = up;
                rows = build(app, list);
                loadedAt = System.currentTimeMillis();
            } catch (Exception e) {
                msg = "The DVR couldn't do that: " + e.getMessage();
                AppLog.w("DVR", msg);
            }
            final String m = msg;
            main.post(() -> {
                Toast.makeText(app, m, Toast.LENGTH_SHORT).show();
                if (after != null) after.run();
                for (ChannelStore.Listener l : new ArrayList<>(listeners)) l.onChannelsChanged();
            });
        });
    }
}
