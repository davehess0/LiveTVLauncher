package com.livetvhome.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The DVR's recordings, laid out like Settings: Recorded / Scheduled / Series on the left, the list
 * on the right. Recorded groups a series' episodes under one row; OK on anything opens what you can
 * do with it (play, mark watched, delete, cancel, keep newest N, stop a series). Only reachable with
 * a DVR linked.
 */
public final class RecordingsActivity extends Activity {
    private static final String RECORDED = "Recorded", SCHEDULED = "Scheduled", SERIES = "Series";
    private static final String[][] TABS = {{RECORDED, "▶"}, {SCHEDULED, "◷"}, {SERIES, "☰"}};
    private static final int[] KEEP = {0, 1, 3, 5, 10};

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private DvrClient dvr;
    private boolean h24;

    private String tab = RECORDED;
    /** A series opened in Recorded (its episodes are listed), or null for all shows. */
    private String openShow;
    private final Map<String, View> tabViews = new LinkedHashMap<>();
    private final Map<String, TextView> tabCounts = new LinkedHashMap<>();
    private ScrollView pane;
    private LinearLayout list;
    private TextView storage;
    private boolean rendering;

    private List<DvrClient.Recording> recs = Collections.emptyList();
    private List<DvrClient.Rule> rules = Collections.emptyList();
    private String loadError;
    private boolean loaded;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Usage.used("recordings_screen");
        Prefs prefs = new Prefs(this);
        dvr = new DvrClient(prefs.dvrUrl(), prefs.dvrKey());
        h24 = prefs.clock24h();
        getWindow().setBackgroundDrawable(Ui.pageBackground());

        LinearLayout root = new LinearLayout(this);
        root.setClipChildren(false);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClipChildren(false);
        left.setClipToPadding(false);
        left.setBackgroundColor(0x14FFFFFF);
        left.setPadding(dp(36), dp(36), dp(24), dp(28));
        TextView title = Ui.text(this, 28, Ui.TEXT, true);
        title.setText("Recordings");
        title.setPadding(dp(14), 0, 0, dp(20));
        left.addView(title);
        for (String[] t : TABS) left.addView(tabRow(t[0], t[1]), Ui.margins(Ui.lp(-1, dp(56)), 0, 0, 0, dp(6)));
        left.addView(new View(this), Ui.lpWeight(-1, 0, 1));
        storage = Ui.text(this, 13, Ui.SUB, false);
        storage.setSingleLine(false);
        storage.setMaxLines(3);
        storage.setPadding(dp(14), 0, 0, 0);
        storage.setText("Live TV Home DVR · " + dvr.base());
        left.addView(storage);
        root.addView(left, Ui.lp(dp(340), -1));

        pane = Ui.pageScroller(this);
        pane.setClipChildren(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(dp(48), dp(36), dp(56), dp(Ui.SCROLL_CLEAR_DP + 8));
        pane.addView(list);
        root.addView(pane, Ui.lpWeight(0, -1, 1));

        setContentView(root);
        render();
        View first = tabViews.get(tab);
        if (first != null) first.post(first::requestFocus);
    }

    @Override protected void onResume() {
        super.onResume();
        load(); // back from the player: where you stopped, and watched, have changed
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void load() {
        io.execute(() -> {
            List<DvrClient.Recording> r = null;
            List<DvrClient.Rule> s = null;
            long[] disk = null;
            String err = null;
            try {
                r = dvr.recordings();
                s = dvr.rules();
                try { disk = dvr.disk(); } catch (Exception ignored) { }
            } catch (Exception e) {
                err = e.getMessage();
                AppLog.w("DVR", "Recordings screen: couldn't read the DVR (" + err + ")");
            }
            final List<DvrClient.Recording> fr = r;
            final List<DvrClient.Rule> fs = s;
            final long[] fd = disk;
            final String fe = err;
            ui.post(() -> {
                if (isDestroyed()) return;
                loaded = true;
                loadError = fe;
                if (fr != null) recs = fr;
                if (fs != null) rules = fs;
                if (fd != null && fd[0] >= 0 && fd[1] > 0)
                    storage.setText(size(fd[0]) + " free of " + size(fd[1]) + "\nLive TV Home DVR · " + dvr.base());
                render();
            });
        });
    }

    // ---- Left: the tabs ----

    private View tabRow(String name, String glyph) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), 0, dp(14), 0);
        float rad = dp(14);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, Ui.focusedGlass(this, rad));
        bg.addState(new int[]{android.R.attr.state_selected}, Ui.glass(this, Ui.CARD, rad, false));
        bg.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        r.setBackground(bg);
        r.setFocusable(true);
        r.setClickable(true);
        TextView g = Ui.text(this, 18, Ui.SUB, true);
        g.setText(glyph);
        g.setGravity(Gravity.CENTER);
        r.addView(g, Ui.lp(dp(30), -2));
        TextView l = Ui.text(this, 18, Ui.TEXT, true);
        l.setText(name);
        l.setPadding(dp(12), 0, 0, 0);
        r.addView(l, Ui.lpWeight(0, -2, 1));
        TextView n = Ui.text(this, 15, Ui.SUB, false);
        r.addView(n);
        tabCounts.put(name, n);
        r.setOnFocusChangeListener((v, has) -> {
            Ui.lift(v, has, 1.0f);
            if (has && !rendering && !name.equals(tab)) {
                tab = name;
                openShow = null;
                pane.scrollTo(0, 0);
                render();
            }
        });
        r.setOnClickListener(v -> focusPane());
        r.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) focusPane();
                return true;
            }
            return code == KeyEvent.KEYCODE_DPAD_LEFT;
        });
        tabViews.put(name, r);
        return r;
    }

    private void focusPane() {
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (c.isFocusable()) { c.requestFocus(); return; }
        }
    }

    private void focusTab() {
        View c = tabViews.get(tab);
        if (c != null) c.requestFocus();
    }

    @Override public void onBackPressed() {
        View f = getCurrentFocus();
        boolean inPane = f != null && f.getParent() == list;
        if (inPane && openShow != null) { closeShow(); return; }
        if (inPane) { focusTab(); return; }
        super.onBackPressed();
    }

    // ---- Right: the list ----

    private void render() {
        View f = getCurrentFocus();
        Object keep = f != null && f.getParent() == list ? f.getTag() : null;
        rendering = true;
        list.removeAllViews();
        for (Map.Entry<String, View> e : tabViews.entrySet()) e.getValue().setSelected(e.getKey().equals(tab));
        updateCounts();
        if (!loaded) {
            note("Loading…");
        } else if (loadError != null && recs.isEmpty() && rules.isEmpty()) {
            note("The DVR didn't answer (" + loadError + "). Check it's running, or its address in Settings › Sources › DVR server.");
        } else if (RECORDED.equals(tab)) {
            if (openShow != null) renderShow(); else renderRecorded();
        } else if (SCHEDULED.equals(tab)) {
            renderScheduled();
        } else {
            renderSeries();
        }
        rendering = false;
        if (keep != null) {
            for (int i = 0; i < list.getChildCount(); i++) {
                View c = list.getChildAt(i);
                if (keep.equals(c.getTag())) { c.requestFocus(); return; }
            }
            focusPane(); // what was focused is gone (deleted): the first row instead
        }
    }

    private void updateCounts() {
        int recorded = 0, scheduled = 0;
        for (DvrClient.Recording r : recs) {
            if (isRecorded(r)) recorded++;
            else if ("scheduled".equals(r.status)) scheduled++;
        }
        set(tabCounts.get(RECORDED), recorded);
        set(tabCounts.get(SCHEDULED), scheduled);
        set(tabCounts.get(SERIES), rules.size());
    }

    private static void set(TextView t, int n) {
        if (t != null) t.setText(n > 0 ? String.valueOf(n) : "");
    }

    private static boolean isRecorded(DvrClient.Recording r) {
        return "done".equals(r.status) || "recording".equals(r.status);
    }

    private void renderRecorded() {
        heading(RECORDED, "Your recordings");
        // Recording now, then each show (a series is one row), newest first.
        List<DvrClient.Recording> now = new ArrayList<>();
        Map<String, List<DvrClient.Recording>> shows = new LinkedHashMap<>();
        List<DvrClient.Recording> failed = new ArrayList<>();
        List<DvrClient.Recording> newest = new ArrayList<>(recs);
        Collections.sort(newest, (a, b) -> Long.compare(b.start, a.start));
        for (DvrClient.Recording r : newest) {
            if ("recording".equals(r.status)) now.add(r);
            else if ("done".equals(r.status)) {
                List<DvrClient.Recording> l = shows.get(r.title);
                if (l == null) shows.put(r.title, l = new ArrayList<>());
                l.add(r);
            } else if ("failed".equals(r.status)) failed.add(r);
        }
        if (now.isEmpty() && shows.isEmpty() && failed.isEmpty()) {
            note("Nothing recorded yet. In the Full Guide, hold OK on a show to record it, or a whole series.");
            return;
        }
        for (DvrClient.Recording r : now) recordingRow(r, true);
        for (Map.Entry<String, List<DvrClient.Recording>> e : shows.entrySet()) {
            List<DvrClient.Recording> eps = e.getValue();
            if (eps.size() == 1) { recordingRow(eps.get(0), true); continue; }
            int unwatched = 0;
            long bytes = 0;
            for (DvrClient.Recording r : eps) {
                if (!r.watched) unwatched++;
                bytes += r.bytes;
            }
            String title = e.getKey();
            row("show:" + title, title, eps.size() + " episodes" + (unwatched > 0 ? " · " + unwatched + " not watched" : " · all watched"),
                    size(bytes) + "  ›", v -> openShow(title));
        }
        if (!failed.isEmpty()) {
            subheading("Didn't record");
            for (DvrClient.Recording r : failed) {
                row("rec:" + r.id, r.title, when(r) + (r.error == null || r.error.isEmpty() ? "" : " · " + r.error), "",
                        v -> menu(v, new String[]{"Remove from the list"}, new Runnable[]{
                                () -> act("Removed", d -> d.cancel(r.id))}));
            }
        }
    }

    private void openShow(String title) {
        openShow = title;
        pane.scrollTo(0, 0);
        render();
        focusPane();
    }

    private void closeShow() {
        String was = openShow;
        openShow = null;
        render();
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (("show:" + was).equals(c.getTag())) { c.requestFocus(); return; }
        }
        focusPane();
    }

    private void renderShow() {
        List<DvrClient.Recording> eps = new ArrayList<>();
        for (DvrClient.Recording r : recs) if (isRecorded(r) && openShow.equals(r.title)) eps.add(r);
        if (eps.isEmpty()) { openShow = null; renderRecorded(); return; }
        Collections.sort(eps, (a, b) -> Long.compare(b.start, a.start));
        row("back", "‹  All recordings", "", "", v -> closeShow());
        heading(RECORDED, openShow);
        List<DvrClient.Recording> watched = new ArrayList<>();
        for (DvrClient.Recording r : eps) if (r.watched && "done".equals(r.status)) watched.add(r);
        for (DvrClient.Recording r : eps) recordingRow(r, false);
        if (!watched.isEmpty()) {
            row("delwatched", "Delete the watched episodes", watched.size() + (watched.size() == 1 ? " episode" : " episodes"), "",
                    v -> confirm("Delete " + watched.size() + " watched " + (watched.size() == 1 ? "episode" : "episodes") + " of " + openShow + "?",
                            "Their files are removed from the DVR.", "Delete", () -> act("Deleted", d -> {
                                for (DvrClient.Recording r : watched) d.delete(r.id);
                            })));
        }
    }

    /** A recording: OK opens Play / Resume / Mark watched / Delete (or Stop while it records). */
    private void recordingRow(DvrClient.Recording r, boolean showTitle) {
        boolean live = "recording".equals(r.status);
        String ep = episodeLine(r);
        String main = showTitle ? r.title : (ep.isEmpty() ? when(r) : ep);
        List<String> sub = new ArrayList<>();
        if (live) sub.add("● Recording now");
        if (showTitle && !ep.isEmpty()) sub.add(ep);
        if (showTitle || !ep.isEmpty()) sub.add(when(r));
        sub.add(r.channelNumber + " " + r.channelName);
        String state = live ? size(r.bytes)
                : r.watched ? "Watched"
                : r.position > 30 ? Math.min(99, Math.round(100f * r.position / Math.max(1, r.lengthSec()))) + "% watched"
                : "New";
        row("rec:" + r.id, (live ? "● " : "") + main, join(sub), state, v -> recordingMenu(v, r));
        if (live) {
            TextView t = (TextView) ((LinearLayout) ((LinearLayout) list.getChildAt(list.getChildCount() - 1)).getChildAt(0)).getChildAt(0);
            t.setTextColor(Ui.LIVE_RED);
        }
    }

    private void recordingMenu(View anchor, DvrClient.Recording r) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        boolean canPlay = r.bytes > 0;
        if (canPlay && r.position > 30 && !r.watched) {
            labels.add("▶  Resume from " + clock(r.position));
            acts.add(() -> play(r, false));
            labels.add("Play from the beginning");
            acts.add(() -> play(r, true));
        } else if (canPlay) {
            labels.add("▶  Play");
            acts.add(() -> play(r, true));
        }
        if ("recording".equals(r.status)) {
            labels.add("■  Stop recording");
            acts.add(() -> act("Stopping the recording", d -> d.cancel(r.id)));
        } else {
            labels.add(r.watched ? "Mark as not watched" : "Mark as watched");
            acts.add(() -> act(r.watched ? "Marked as not watched" : "Marked as watched", d -> d.setWatched(r.id, !r.watched)));
            labels.add("Delete recording…");
            acts.add(() -> confirm("Delete " + r.title + (episodeLine(r).isEmpty() ? "" : " · " + episodeLine(r)) + "?",
                    "The file is removed from the DVR.", "Delete", () -> act("Deleted", d -> d.delete(r.id))));
        }
        menu(anchor, labels.toArray(new String[0]), acts.toArray(new Runnable[0]));
    }

    private void play(DvrClient.Recording r, boolean fromStart) {
        DvrStore.open(this, DvrStore.item(dvr, r), fromStart);
    }

    private void renderScheduled() {
        heading(SCHEDULED, "Coming up");
        List<DvrClient.Recording> up = new ArrayList<>();
        for (DvrClient.Recording r : recs) if ("scheduled".equals(r.status)) up.add(r);
        if (up.isEmpty()) {
            note("Nothing scheduled. In the Full Guide, hold OK on a show to record it.");
            return;
        }
        Collections.sort(up, (a, b) -> Long.compare(a.start, b.start));
        for (DvrClient.Recording r : up) {
            List<String> sub = new ArrayList<>();
            String ep = episodeLine(r);
            if (!ep.isEmpty()) sub.add(ep);
            sub.add(r.channelNumber + " " + r.channelName);
            if (!r.ruleId.isEmpty()) sub.add("series");
            boolean conflict = !r.conflictWith.isEmpty();
            String later = r.altStart > 0 ? new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(r.altStart * 1000L))
                    + " " + Ui.time(r.altStart, h24) + " on " + r.altChannelNumber : "";
            List<String> labels = new ArrayList<>();
            List<Runnable> acts = new ArrayList<>();
            if (!later.isEmpty()) {
                labels.add("Record " + later + " instead");
                acts.add(() -> act(r.title + ": recording " + later + " instead", d -> d.recordAlternative(r.id)));
            }
            labels.add("Cancel this recording");
            acts.add(() -> act("Recording cancelled", d -> d.cancel(r.id)));
            row("rec:" + r.id, (conflict ? "⚠  " : "") + r.title, join(sub), when(r),
                    v -> menu(v, labels.toArray(new String[0]), acts.toArray(new Runnable[0])));
            if (conflict) {
                // Under the details, in red: why it won't record, and what to do about it.
                TextView w = Ui.text(this, 14, Ui.LIVE_RED, true);
                w.setSingleLine(false);
                w.setText("Won't record: " + (r.conflictTuners == 1 ? "the tuner is" : r.conflictTuners == 2 ? "both tuners are"
                        : "all " + r.conflictTuners + " tuners are") + " busy with " + r.conflictWith
                        + (r.alsoStart > 0 ? ". It's already set to record " + new SimpleDateFormat("EEE", Locale.getDefault())
                                .format(new Date(r.alsoStart * 1000L)) + " " + Ui.time(r.alsoStart, h24) + " on "
                                + r.alsoChannelNumber + ", so this one can be cancelled."
                        : later.isEmpty() ? ". No later airing found." : ". OK to record " + later + " instead."));
                w.setPadding(0, dp(4), 0, 0);
                ((LinearLayout) ((LinearLayout) list.getChildAt(list.getChildCount() - 1)).getChildAt(0)).addView(w);
            }
        }
    }

    private void renderSeries() {
        heading(SERIES, "Series you're recording");
        if (rules.isEmpty()) {
            note("No series yet. In the Full Guide, hold OK on a show and choose Record new episodes, or Record every episode I don't have.");
            return;
        }
        List<DvrClient.Rule> sorted = new ArrayList<>(rules);
        Collections.sort(sorted, (a, b) -> a.title.compareToIgnoreCase(b.title));
        for (DvrClient.Rule s : sorted) {
            int scheduled = 0, recorded = 0;
            for (DvrClient.Recording r : recs) {
                if (!s.id.equals(r.ruleId)) continue;
                if ("scheduled".equals(r.status)) scheduled++;
                else if (isRecorded(r)) recorded++;
            }
            List<String> sub = new ArrayList<>();
            sub.add("new".equals(s.mode) ? "New episodes" : "Every episode you don't have");
            sub.add(s.channelId.isEmpty() ? "any channel" : s.channelNumber + " " + s.channelName);
            sub.add(recorded + " recorded · " + scheduled + " scheduled");
            row("rule:" + s.id, s.title, join(sub), s.keepLast > 0 ? "Keep newest " + s.keepLast : "Keep all", v -> seriesMenu(v, s));
        }
    }

    private void seriesMenu(View anchor, DvrClient.Rule s) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (int n : KEEP) {
            labels.add((s.keepLast == n ? "✓  " : "     ") + (n == 0 ? "Keep all episodes" : "Keep the newest " + n));
            acts.add(() -> act(n == 0 ? "Keeping every episode" : "Keeping the newest " + n + " (older ones you've watched are deleted)",
                    d -> d.setKeepLast(s.id, n)));
        }
        labels.add("Stop recording this series…");
        acts.add(() -> confirm("Stop recording " + s.title + "?",
                "Nothing new is scheduled for it. Episodes already recorded stay.", "Stop recording", () -> act("Stopped recording " + s.title, d -> d.removeRule(s.id))));
        menu(anchor, labels.toArray(new String[0]), acts.toArray(new Runnable[0]));
    }

    // ---- Building blocks ----

    private void heading(String section, String title) {
        TextView s = Ui.text(this, 13, Ui.SUB, true);
        s.setText(section.toUpperCase(Locale.US));
        s.setLetterSpacing(0.08f);
        list.addView(s);
        TextView t = Ui.text(this, 24, Ui.TEXT, true);
        t.setText(title);
        t.setPadding(0, dp(4), 0, dp(18));
        list.addView(t);
    }

    private void subheading(String s) {
        TextView t = Ui.text(this, 17, Ui.SUB, true);
        t.setText(s);
        t.setPadding(dp(2), dp(18), 0, dp(10));
        list.addView(t);
    }

    private void note(String s) {
        TextView t = Ui.text(this, 16, Ui.SUB, false);
        t.setSingleLine(false);
        t.setText(s);
        list.addView(t);
    }

    /** A two-line row: title and details on the left, a short state on the right. */
    private void row(String tag, String title, String sub, String value, View.OnClickListener click) {
        LinearLayout r = Ui.card(this, LinearLayout.HORIZONTAL, Ui.ACCENT);
        r.setTag(tag);
        Ui.styleFocusable(r, 1.0f);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(18);
        r.setPadding(p, dp(14), p, dp(14));
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, 18, Ui.TEXT, true);
        t.setText(title);
        text.addView(t);
        if (!sub.isEmpty()) {
            TextView s = Ui.text(this, 14, Ui.SUB, false);
            s.setText(sub);
            s.setPadding(0, dp(3), 0, 0);
            text.addView(s);
        }
        r.addView(text, Ui.lpWeight(0, -2, 1));
        if (!value.isEmpty()) {
            TextView v = Ui.text(this, 15, Ui.ACCENT, false);
            v.setText(value);
            v.setGravity(Gravity.END);
            v.setPadding(dp(16), 0, 0, 0);
            r.addView(v);
        }
        r.setOnClickListener(click);
        r.setOnKeyListener((view, code, e) -> {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    if (openShow != null) closeShow(); else focusTab();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
                int dir = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
                for (int j = list.indexOfChild(view) + dir; j >= 0 && j < list.getChildCount(); j += dir) {
                    View n = list.getChildAt(j);
                    if (n.isFocusable()) { n.requestFocus(); return true; }
                }
                if (dir < 0) pane.smoothScrollTo(0, 0);
                return true;
            }
            return code == KeyEvent.KEYCODE_DPAD_RIGHT;
        });
        list.addView(r, Ui.margins(Ui.lp(-1, -2), 0, 0, 0, dp(10)));
    }

    private void menu(View anchor, String[] labels, Runnable[] acts) {
        AppMenu.show(this, anchor, labels, acts);
    }

    private void confirm(String title, String message, String yesLabel, Runnable yes) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(yesLabel, (d, w) -> yes.run())
                .setNegativeButton("Cancel", null)
                .show()
                .getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus(); // the safe choice is selected
    }

    private interface Call { void run(DvrClient d) throws Exception; }

    /** Does something on the DVR, says how it went, and reloads. */
    private void act(String done, Call call) {
        io.execute(() -> {
            String msg = done;
            try {
                call.run(dvr);
                AppLog.i("DVR", done);
            } catch (Exception e) {
                msg = "The DVR couldn't do that: " + e.getMessage();
                AppLog.w("DVR", msg);
            }
            final String m = msg;
            ui.post(() -> {
                if (isDestroyed()) return;
                Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
                DvrStore.get().refresh(this); // the home screen's Recordings row and the guide's dots
                load();
            });
        });
    }

    private String when(DvrClient.Recording r) {
        return new SimpleDateFormat("EEE MMM d", Locale.getDefault()).format(new Date(r.start * 1000L))
                + " · " + Ui.time(r.start, h24) + "–" + Ui.time(r.end, h24);
    }

    private static String episodeLine(DvrClient.Recording r) {
        if (!r.episode.isEmpty() && !r.episodeTitle.isEmpty()) return r.episode + " · " + r.episodeTitle;
        return !r.episode.isEmpty() ? r.episode : r.episodeTitle;
    }

    private static String join(List<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) {
            if (s == null || s.trim().isEmpty()) continue;
            if (b.length() > 0) b.append("  ·  ");
            b.append(s);
        }
        return b.toString();
    }

    private static String clock(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    static String size(long bytes) {
        if (bytes >= 1L << 40) return String.format(Locale.US, "%.1f TB", bytes / (double) (1L << 40));
        if (bytes >= 1L << 30) return String.format(Locale.US, "%.1f GB", bytes / (double) (1L << 30));
        return Math.max(0, bytes >> 20) + " MB";
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
