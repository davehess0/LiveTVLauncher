package com.livetvhome.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Launcher settings, two panes (like Apple TV): categories on the left, the selected category's
 * settings on the right. Moving through the categories shows each one straight away; Right or OK
 * goes into it, Left or Back comes back out. Click a row to change it.
 */
public final class SettingsActivity extends Activity {
    private Prefs prefs;
    /** The right pane: the selected category's rows. */
    private LinearLayout list;
    private ScrollView pane;

    private static final String HOME = "Home screen", PLAYBACK = "Playback", SOURCES = "Sources",
            CAMERAS = "Cameras", WEATHER = "Weather", SYSTEM = "System";
    private static final String[][] CATEGORIES = {
            {HOME, "▦"}, {PLAYBACK, "▶"}, {SOURCES, "☰"}, {CAMERAS, "◉"}, {WEATHER, "◐"}, {SYSTEM, "⚙"}};
    private String category = HOME;
    private boolean narrow;
    private final java.util.Map<String, View> catViews = new java.util.LinkedHashMap<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Usage.used("settings");
        prefs = new Prefs(this);
        getWindow().setBackgroundDrawable(Ui.pageBackground());

        LinearLayout root = new LinearLayout(this);
        root.setClipChildren(false);
        // A narrow screen (a phone): the categories as icons only, so the settings themselves fit.
        narrow = getResources().getConfiguration().screenWidthDp < 700;

        // Left: the categories.
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClipChildren(false);
        left.setClipToPadding(false);
        left.setBackgroundColor(0x14FFFFFF);
        if (narrow) left.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16));
        else left.setPadding(Ui.dp(this, 36), Ui.dp(this, 36), Ui.dp(this, 24), Ui.dp(this, 28));
        TextView title = Ui.text(this, 28, Ui.TEXT, true);
        title.setText("Settings");
        title.setPadding(Ui.dp(this, 14), 0, 0, Ui.dp(this, 20));
        if (!narrow) left.addView(title);
        for (String[] c : CATEGORIES) left.addView(categoryRow(c[0], c[1]), Ui.margins(Ui.lp(-1, Ui.dp(this, 56)), 0, 0, 0, Ui.dp(this, 6)));
        left.addView(new View(this), Ui.lpWeight(-1, 0, 1));
        TextView about = Ui.text(this, 13, Ui.SUB, false);
        about.setSingleLine(false);
        about.setMaxLines(3);
        about.setText("Live TV Home " + Updater.currentVersion(this) + "\nNo ads, no accounts. Error reports go to Sentry, secrets masked.");
        about.setPadding(Ui.dp(this, 14), 0, 0, 0);
        if (!narrow) left.addView(about);
        // Scrolls when the screen is too short for every category (a phone on its side).
        android.widget.ScrollView leftScroll = new android.widget.ScrollView(this);
        leftScroll.setFillViewport(true); // the version text still sits at the bottom when it all fits
        leftScroll.setVerticalScrollBarEnabled(false);
        leftScroll.setClipChildren(false);
        leftScroll.setBackgroundColor(0x14FFFFFF);
        left.setBackgroundColor(0);
        leftScroll.addView(left);
        root.addView(leftScroll, Ui.lp(Ui.dp(this, narrow ? 64 : 340), -1));

        // Right: the selected category.
        pane = Ui.pageScroller(this);
        pane.setClipChildren(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        if (narrow) list.setPadding(Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, Ui.SCROLL_CLEAR_DP + 8));
        else list.setPadding(Ui.dp(this, 48), Ui.dp(this, 36), Ui.dp(this, 56), Ui.dp(this, Ui.SCROLL_CLEAR_DP + 8));
        pane.addView(list);
        root.addView(pane, Ui.lpWeight(0, -1, 1));

        setContentView(root);
        render();
        View first = catViews.get(category);
        if (first != null) first.post(first::requestFocus);
    }

    // ---- Left pane ----

    private View categoryRow(String name, String glyph) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        if (narrow) r.setGravity(Gravity.CENTER);
        r.setPadding(narrow ? 0 : Ui.dp(this, 14), 0, narrow ? 0 : Ui.dp(this, 14), 0);
        float rad = Ui.dp(this, 14);
        // At rest nothing; the open category keeps a soft fill; focused: the usual glow.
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
        r.addView(g, Ui.lp(Ui.dp(this, 30), -2));
        TextView l = Ui.text(this, 18, Ui.TEXT, true);
        l.setText(name);
        l.setPadding(Ui.dp(this, 12), 0, 0, 0);
        if (narrow) r.setContentDescription(name);
        else r.addView(l);
        r.setOnFocusChangeListener((v, has) -> {
            Ui.lift(v, has, 1.0f);
            // Moving through the categories shows each one straight away. (Not while the pane is
            // being rebuilt: removing the focused row briefly hands focus to a category.)
            if (has && !rendering) showCategory(name);
        });
        // A tap (touch screen) doesn't move focus, so it opens the category itself; OK on a remote
        // goes into its settings.
        r.setOnClickListener(v -> {
            if (v.isInTouchMode()) showCategory(name);
            else focusPane();
        });
        r.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) focusPane();
                return true;
            }
            return code == KeyEvent.KEYCODE_DPAD_LEFT; // nothing further left
        });
        catViews.put(name, r);
        return r;
    }

    private void showCategory(String name) {
        if (name.equals(category)) return;
        category = name;
        expanded.clear();
        pane.scrollTo(0, 0);
        render();
    }

    /** Into the right pane: its first row. */
    private void focusPane() {
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (c.isFocusable()) { c.requestFocus(); return; }
        }
    }

    private void focusCategory() {
        View c = catViews.get(category);
        if (c != null) c.requestFocus();
    }

    @Override public void onBackPressed() {
        View f = getCurrentFocus();
        if (f != null && f.getParent() == list) { focusCategory(); return; }
        super.onBackPressed();
    }

    // ---- Right pane ----

    /** Groups currently opened (Sources: one at a time, kept while this screen is open). */
    private final java.util.Set<String> expanded = new java.util.HashSet<>();
    private boolean inGroup;
    private boolean rendering;

    /** Rebuilds the right pane, keeping focus on the same row (rows are found by their label). */
    private void render() {
        View f = getCurrentFocus();
        Object keep = f != null && f.getParent() == list ? f.getTag() : null;
        rendering = true;
        list.removeAllViews();
        for (java.util.Map.Entry<String, View> e : catViews.entrySet()) e.getValue().setSelected(e.getKey().equals(category));

        switch (category) {
            case HOME: renderHome(); break;
            case PLAYBACK: renderPlayback(); break;
            case SOURCES: renderSources(); break;
            case CAMERAS: renderCameras(); break;
            case WEATHER: renderWeather(); break;
            default: renderSystem(); break;
        }

        if (keep != null) {
            View target = list.findViewWithTag(keep);
            if (target == null) target = firstRow();
            if (target != null) target.requestFocus();
        }
        rendering = false;
    }

    /** Channel counts on the Sources page follow along as playlists finish loading. */
    private final ChannelStore.Listener channelsLoaded = () -> { if (SOURCES.equals(category) && !isFinishing()) render(); };

    @Override protected void onResume() {
        super.onResume();
        ChannelStore.get().addListener(channelsLoaded);
        WatchNextStore.get().addListener(channelsLoaded);
        WatchNextStore.get().refresh(this); // the permission may just have been given in Android's settings
    }

    @Override protected void onPause() {
        ChannelStore.get().removeListener(channelsLoaded);
        WatchNextStore.get().removeListener(channelsLoaded);
        super.onPause();
    }

    private View firstRow() {
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).isFocusable()) return list.getChildAt(i);
        return null;
    }

    private void heading(String section, String title) {
        TextView s = Ui.text(this, 13, Ui.SUB, true);
        s.setText(section.toUpperCase(java.util.Locale.US));
        s.setLetterSpacing(0.08f);
        list.addView(s);
        TextView t = Ui.text(this, 24, Ui.TEXT, true);
        t.setText(title);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 18));
        list.addView(t);
    }

    private void renderHome() {
        heading(HOME, "How the home screen looks");
        row("Home screen layout", layoutName(prefs.layout()), v -> {
            String l = prefs.layout();
            prefs.setLayout(Prefs.LAYOUT_GUIDE.equals(l) ? Prefs.LAYOUT_WALL
                    : Prefs.LAYOUT_WALL.equals(l) ? Prefs.LAYOUT_SIMPLE : Prefs.LAYOUT_GUIDE);
            render();
        });
        row("Colors", Ui.themeName(prefs.theme()), v -> {
            String[] all = Ui.THEMES;
            int i = java.util.Arrays.asList(all).indexOf(prefs.theme());
            String next = all[(i + 1) % all.length];
            prefs.setTheme(next);
            Ui.applyTheme(next);
            getWindow().setBackgroundDrawable(Ui.pageBackground());
            render();
        });
        row("Apps row on Channel Wall", prefs.showAppRow() ? "Shown" : "Hidden", v -> {
            prefs.setShowAppRow(!prefs.showAppRow());
            render();
        });
        row("Clock", prefs.clock24h() ? "24-hour" : "12-hour", v -> {
            prefs.setClock24h(!prefs.clock24h());
            render();
        });
        row("Live preview in the guide", prefs.livePreview() ? "On" : "Off", v -> {
            prefs.setLivePreview(!prefs.livePreview());
            render();
        });
    }

    private void renderPlayback() {
        heading(PLAYBACK, "Watching TV");
        row("Play channels with", playerName(prefs.player()), v -> {
            String pl = prefs.player();
            prefs.setPlayer(Prefs.PLAYER_BUILTIN.equals(pl) ? Prefs.PLAYER_EXTERNAL
                    : Prefs.PLAYER_EXTERNAL.equals(pl) ? Prefs.PLAYER_HDHR_APP : Prefs.PLAYER_BUILTIN);
            render();
        });
        row("When the app opens", prefs.startOnLastChannel() ? "Play the last channel" : "Show the home screen", v -> {
            prefs.setStartOnLastChannel(!prefs.startOnLastChannel());
            render();
        });
        row("Subtitles / captions", prefs.subtitles() ? "On (hold OK while watching to change)" : "Off", v -> {
            prefs.setSubtitles(!prefs.subtitles());
            render();
        });
        row("Match movie frame rate", prefs.matchFrameRate() ? "On" : "Off", v -> {
            prefs.setMatchFrameRate(!prefs.matchFrameRate());
            render();
        });
        if ("NVIDIA".equalsIgnoreCase(android.os.Build.MANUFACTURER)) {
            // A system setting apps can't change: open the Shield's Display & Sound page where it lives.
            row("Shield AI upscaling", "Set in Display & Sound → AI-enhanced upscaling", v -> openDisplaySettings());
        }
        String dv7 = prefs.dvProfile7Mode();
        row("Dolby Vision profile 7", Prefs.DV7_DV.equals(dv7) ? "Always Dolby Vision"
                : Prefs.DV7_HDR10.equals(dv7) ? "Always HDR10" : "Automatic", v -> {
            String m = prefs.dvProfile7Mode();
            prefs.setDvProfile7Mode(Prefs.DV7_AUTO.equals(m) ? Prefs.DV7_DV : Prefs.DV7_DV.equals(m) ? Prefs.DV7_HDR10 : Prefs.DV7_AUTO);
            render();
        });
    }

    /** The Shield's Display & Sound page (AI-enhanced upscaling, frame-rate and HDR matching). */
    private void openDisplaySettings() {
        HomeButtonService.pause(8000);
        for (String action : new String[]{android.provider.Settings.ACTION_DISPLAY_SETTINGS, android.provider.Settings.ACTION_SETTINGS}) {
            try {
                startActivity(new android.content.Intent(action));
                return;
            } catch (Exception ignored) { }
        }
    }

    /** Status dots: working, set up but not loading, or off. */
    private static final int DOT_OK = 0xFF4CAF50, DOT_WARN = 0xFFF5A623, DOT_OFF = 0xFF8A9099;

    private void renderSources() {
        heading(SOURCES, "Live TV and media servers");
        row("Set up from your phone", "Scan a QR code to enter addresses on your phone", v -> showPhoneSetup());
        row("Phone remote", prefs.phoneRemote() ? "On · select for the QR code" : "Off · use your phone as the remote", v -> showPhoneRemote());

        int hdhrN = 0, tunarrN = 0, iptvCount = 0, dvrN = 0;
        for (Channel c : ChannelStore.get().all()) {
            if (c.dvr) dvrN++; // the DVR's own IPTV channels count as the DVR's
            else if (c.iptv) iptvCount++;
            else if (c.tunarr) tunarrN++;
            else hdhrN++;
        }
        final int dvrCount = dvrN;
        final int iptvN = iptvCount;

        group("HDHomeRun", (prefs.tunerIp().isEmpty() ? "Automatic" : prefs.tunerIp())
                + (prefs.favoritesOnly() ? " · Favorites only" : " · All channels"), hdhrN > 0 ? DOT_OK : DOT_WARN, () -> {
            row("Find HDHomeRun on the network", "Search and pick your tuner", v -> findTuners());
            row("HDHomeRun address", prefs.tunerIp().isEmpty() ? "Automatic" : prefs.tunerIp(), v -> askTunerIp());
            row("Channels shown", prefs.favoritesOnly() ? "Favorites only (set in the HDHomeRun app)" : "All channels", v -> {
                prefs.setFavoritesOnly(!prefs.favoritesOnly());
                render();
            });
        });
        String dvrWhere = prefs.dvrUrl() + (DvrAddress.away() ? " (away from home)" : "");
        group("DVR server", prefs.dvrHomeUrl().isEmpty() ? "Off" : dvrCount > 0 ? dvrCount + " channels · " + dvrWhere : "Not answering · " + dvrWhere,
                prefs.dvrHomeUrl().isEmpty() ? DOT_OFF : dvrCount > 0 ? DOT_OK : DOT_WARN, () -> {
            row("Find the DVR on the network", "Live TV Home DVR, the recording server for a NAS", v -> findDvr());
            row("DVR server address", prefs.dvrHomeUrl().isEmpty() ? "Off · click to add" : prefs.dvrHomeUrl(), v -> askDvrUrl());
            if (!prefs.dvrHomeUrl().isEmpty()) {
                row("Address away from home", prefs.dvrAwayUrl().isEmpty() ? "None · for watching outside the house" : prefs.dvrAwayUrl(),
                        v -> askDvrAwayUrl());
                row("Recordings", "Recorded, scheduled and series", v -> startActivity(new android.content.Intent(this, RecordingsActivity.class)));
                row("API key", prefs.dvrKey().isEmpty() ? "None (only needed if the server has DVR_API_KEY)" : "Set · click to change", v -> askDvrKey());
                row("Stop using the DVR", "Go back to reading the tuner directly", v -> {
                    prefs.setDvrUrl("");
                    prefs.setDvrAwayUrl("");
                    prefs.setDvrKey("");
                    AppLog.i("DVR", "DVR unlinked");
                    ChannelStore.get().refresh(this);
                    DvrStore.get().refresh(this);
                    render();
                });
            }
        });
        group("Tunarr", prefs.tunarrUrl().isEmpty() ? "Off" : tunarrN + " channels · " + prefs.tunarrUrl(),
                prefs.tunarrUrl().isEmpty() ? DOT_OFF : tunarrN > 0 ? DOT_OK : DOT_WARN, () -> {
            row("Find Tunarr on the network", "Search and pick your Tunarr server", v -> findTunarr());
            row("Tunarr server", prefs.tunarrUrl().isEmpty() ? "Off · click to add" : prefs.tunarrUrl(), v -> askTunarrUrl());
        });
        java.util.List<Prefs.IptvSource> iptvSources = prefs.iptvSources();
        group("IPTV", iptvSources.isEmpty() ? "Off"
                        : iptvN + " channels · " + iptvSources.size() + (iptvSources.size() == 1 ? " source" : " sources"),
                iptvSources.isEmpty() ? DOT_OFF : iptvN > 0 ? DOT_OK : DOT_WARN, () -> {
            for (Prefs.IptvSource src : iptvSources) {
                int n = ChannelStore.get().iptvCount(src.id);
                row(src.name, n + " channels · " + shortUrl(src.url), v -> iptvSourceMenu(src.id));
            }
            if (isRestrictedProfile()) row("Add IPTV source", "Not available in a restricted profile", v -> iptvLocked());
            else row("Add IPTV source", iptvSources.isEmpty() ? "An M3U playlist (and its guide)" : "Another playlist (and its guide)",
                    v -> addIptvSource());
        });
        group("Plex", prefs.plexToken().isEmpty() ? "Not connected" : "Connected",
                prefs.plexToken().isEmpty() ? DOT_OFF : DOT_OK, () -> {
            row("Plex account", prefs.plexToken().isEmpty() ? "Not connected · click to link"
                    : "Connected · click to re-link", v -> linkPlex());
            row("Open Plex movies in", Prefs.PLEX_BUILTIN.equals(prefs.plexPlayer())
                    ? "Built-in player (direct play, reports progress)" : "Plex app", v -> {
                prefs.setPlexPlayer(Prefs.PLEX_BUILTIN.equals(prefs.plexPlayer()) ? Prefs.PLEX_APP : Prefs.PLEX_BUILTIN);
                render();
            });
            row("Plex server address", prefs.plexUrl().isEmpty() ? "Automatic after linking" : prefs.plexUrl(),
                    v -> askPlexUrl());
            row("Trending and Watchlist rows", prefs.plexDiscoverRows()
                    ? "Shown · popular movies and shows, and your Plex Watchlist" : "Hidden", v -> {
                prefs.setPlexDiscoverRows(!prefs.plexDiscoverRows());
                PlexStore.get().forgetDiscover();
                PlexStore.get().refresh(this);
                render();
            });
        });
        for (String kind : MediaStore.KINDS) mediaGroup(kind); // Jellyfin, Emby
        streamingGroup();
        row("Refresh channels & guide", ChannelStore.get().status(), v -> {
            ChannelStore.get().refresh(this);
            Toast.makeText(this, "Refreshing…", Toast.LENGTH_SHORT).show();
        });
    }

    private void renderCameras() {
        heading(CAMERAS, "Security cameras");
        java.util.List<String[]> cams = prefs.cameras();
        for (int i = 0; i < cams.size(); i++) {
            final int idx = i;
            row(cams.get(i)[0], AppLog.mask(cams.get(i)[1]), v -> askCamera(idx));
        }
        row("Add camera", "RTSP address from the Eufy app (or a go2rtc relay)", v -> askCamera(-1));
    }

    private void renderWeather() {
        heading(WEATHER, "Forecast, radar and alerts");
        row("Weather location", prefs.weatherLat().isEmpty() ? "Off · click to set your ZIP code or city"
                : prefs.weatherPlace() + (prefs.weatherFahrenheit() ? " · °F" : " · °C"), v -> askWeather());
        row("Weather alerts", prefs.weatherAlerts() ? "Pop up (US · National Weather Service)" : "Off", v -> {
            prefs.setWeatherAlerts(!prefs.weatherAlerts());
            render();
        });
    }

    private void renderSystem() {
        heading(SYSTEM, "Updates, security and the device");
        row("Check for updates", Updater.currentVersion(this), v -> checkForUpdates());
        row("Settings PIN", prefs.pin().isEmpty() ? "Off" : "On", v -> askPin());
        row("Share usage statistics", prefs.shareUsage() ? "On · which features are used, never what you watch" : "Off", v -> {
            prefs.setShareUsage(!prefs.shareUsage());
            render();
        });
        row("Log", "Today's events and errors · kept " + AppLog.KEEP_DAYS + " days", v -> showLog());
        row("Android settings", "Wi-Fi, display, sound" + (isRestrictedProfile() ? ", restricted profile" : ""), v -> Apps.openSystemSettings(this));
        row("Home screen app", HomeApps.status(this) + " · switch launchers", v -> chooseHomeApp());
        // Only in a restricted profile: the way back out (Android asks for the profile PIN).
        if (isRestrictedProfile())
            row("Exit restricted profile", "Needs the profile PIN", v -> Apps.exitRestrictedProfile(this));
    }

    /** A heading row (with a status dot) that opens / closes the rows built by {@code body}. */
    private void group(String name, String summary, int dot, Runnable body) {
        boolean open = expanded.contains(name);
        row((open ? "▾  " : "▸  ") + name, open ? "" : summary, v -> {
            boolean wasOpen = expanded.contains(name);
            expanded.clear(); // one group open at a time keeps the list short
            if (!wasOpen) expanded.add(name);
            render();
        });
        LinearLayout r = (LinearLayout) list.getChildAt(list.getChildCount() - 1);
        // Tag by name only, so focus stays on the heading when its arrow flips.
        r.setTag("group:" + name);
        View d = new View(this);
        d.setBackground(Ui.rounded(dot, Ui.dp(this, 6), 0, 0));
        r.addView(d, 0, Ui.margins(Ui.lp(Ui.dp(this, 12), Ui.dp(this, 12)), 0, 0, Ui.dp(this, 14), 0));
        if (open) {
            inGroup = true;
            body.run();
            inGroup = false;
        }
    }

    private void row(String label, String value, View.OnClickListener click) {
        LinearLayout r = Ui.card(this, LinearLayout.HORIZONTAL, Ui.ACCENT);
        r.setTag(label);
        Ui.styleFocusable(r, 1.0f); // outline on focus, no zoom in a settings list
        r.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 18);
        r.setPadding(p, p, p, p);
        TextView l = Ui.text(this, 18, Ui.TEXT, true);
        l.setText(label);
        r.addView(l, Ui.lpWeight(0, -2, 1.35f)); // labels get a bit more room than values
        TextView v = Ui.text(this, 16, Ui.ACCENT, false);
        v.setText(value);
        v.setGravity(Gravity.END);
        r.addView(v, Ui.lpWeight(0, -2, 1));
        r.setOnClickListener(click);
        // Up / Down stay in this pane; Left goes back to the categories.
        r.setOnKeyListener((view, code, e) -> {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) focusCategory();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
                int dir = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
                for (int j = list.indexOfChild(view) + dir; j >= 0 && j < list.getChildCount(); j += dir) {
                    View n = list.getChildAt(j);
                    if (n.isFocusable()) { n.requestFocus(); return true; }
                }
                if (dir < 0) pane.smoothScrollTo(0, 0); // top: show the heading again
                return true;
            }
            return code == KeyEvent.KEYCODE_DPAD_RIGHT; // nothing further right
        });
        // Rows inside an open group are indented under their heading.
        list.addView(r, Ui.margins(Ui.lp(-1, -2), inGroup ? Ui.dp(this, 40) : 0, 0, 0, Ui.dp(this, 10)));
    }

    /** Search the network for HDHomeRun tuners and let the user pick one (or Automatic). */
    private void findTuners() {
        AlertDialog searching = new AlertDialog.Builder(this)
                .setTitle("Looking for HDHomeRun tuners…")
                .setMessage("Searching your home network. This takes a couple of seconds.")
                .setNegativeButton("Cancel", null)
                .show();
        net.execute(() -> {
            java.util.List<HdhrClient.Found> found = HdhrClient.findTuners(prefs.tunerIp());
            ui.post(() -> {
                if (!searching.isShowing()) return; // cancelled
                searching.dismiss();
                showTunerChoices(found);
            });
        });
    }

    private void showTunerChoices(java.util.List<HdhrClient.Found> found) {
        String current = prefs.tunerIp();
        java.util.List<CharSequence> items = new java.util.ArrayList<>();
        for (HdhrClient.Found f : found) {
            boolean selected = f.ip.equals(current);
            items.add((selected ? "✓  " : "") + f.label() + "\n" + f.detail());
        }
        items.add((current.isEmpty() ? "✓  " : "") + "Automatic\nFind the tuner by itself each time");
        items.add("Enter an address…");
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(found.isEmpty() ? "No HDHomeRun found" : found.size() == 1 ? "Found 1 HDHomeRun" : "Found " + found.size() + " HDHomeRun tuners")
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                    if (which < found.size()) {
                        HdhrClient.Found f = found.get(which);
                        prefs.setTunerIp(f.ip);
                        AppLog.i("Channels", "HDHomeRun chosen: " + f.label() + " at " + f.ip);
                        Toast.makeText(this, "Using " + f.label() + " at " + f.ip, Toast.LENGTH_SHORT).show();
                        ChannelStore.get().refresh(this);
                        render();
                    } else if (which == found.size()) {
                        prefs.setTunerIp("");
                        ChannelStore.get().refresh(this);
                        render();
                    } else {
                        askTunerIp();
                    }
                })
                .setNegativeButton("Cancel", null);
        if (found.isEmpty()) b.setMessage(null);
        b.show();
        if (found.isEmpty())
            Toast.makeText(this, "Check the tuner is powered on and on the same network, or enter its address.", Toast.LENGTH_LONG).show();
    }

    private void askTunerIp() {
        EditText in = new EditText(this);
        in.setHint("e.g. 192.168.1.50 (leave blank for automatic)");
        in.setText(prefs.tunerIp());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("HDHomeRun address")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setTunerIp(in.getText().toString());
                    ChannelStore.get().refresh(this);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private PhoneSetupServer phoneServer;

    /** QR code + address of a small settings web page; the page works only while this is showing. */
    private void showPhoneSetup() {
        phoneServer = new PhoneSetupServer(this, this::render);
        String url;
        try {
            url = phoneServer.start();
        } catch (java.io.IOException e) {
            url = null;
        }
        if (url == null) {
            Toast.makeText(this, "This device isn't on a home network (Wi-Fi or Ethernet) right now.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 24);
        box.setPadding(p, p, p, p);
        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(PhoneSetupServer.qr(url, Ui.dp(this, 260)));
        box.addView(qr, new LinearLayout.LayoutParams(Ui.dp(this, 260), Ui.dp(this, 260)));
        TextView t = Ui.text(this, 16, Ui.TEXT, false);
        t.setSingleLine(false);
        t.setPadding(Ui.dp(this, 28), 0, 0, 0);
        t.setText("Scan with your phone's camera to set the HDHomeRun, Tunarr and Plex addresses, IPTV playlists, cameras and weather, "
                + "or to send an app update (APK) to the TV.\n\n"
                + "Your phone must be on the same Wi-Fi.\n\nOr type this into its browser:\n" + url
                + "\n\nThe page stops working when you close this.");
        box.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Set up from your phone")
                .setView(Ui.dialogBody(box))
                .setPositiveButton("Done", null)
                .setOnDismissListener(x -> { if (phoneServer != null) { phoneServer.stop(); phoneServer = null; } })
                .show();
        if (d.getWindow() != null) d.getWindow().setLayout(Ui.dp(this, 900), -2);
        // Close by itself after 15 minutes so the page doesn't stay open forever.
        ui.postDelayed(() -> { if (d.isShowing()) d.dismiss(); }, 15 * 60_000L);
    }

    /** QR code + address of the phone remote. Opening this switches it on; it stays on after Done. */
    private void showPhoneRemote() {
        prefs.setPhoneRemote(true);
        RemoteServer.sync(this);
        render();
        String url = RemoteServer.url();
        if (url == null) {
            Toast.makeText(this, "This device isn't on a home network (Wi-Fi or Ethernet) right now.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 24);
        box.setPadding(p, p, p, p);
        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(PhoneSetupServer.qr(url, Ui.dp(this, 260)));
        box.addView(qr, new LinearLayout.LayoutParams(Ui.dp(this, 260), Ui.dp(this, 260)));
        TextView t = Ui.text(this, 16, Ui.TEXT, false);
        t.setSingleLine(false);
        t.setPadding(Ui.dp(this, 28), 0, 0, 0);
        t.setText("Scan with your phone's camera to use the phone as a remote. Add the page to your phone's home screen to keep it.\n\n"
                + "Your phone must be on the same Wi-Fi.\n\nOr type this into its browser:\n" + url
                + "\n\nThe remote stays on after you close this. New code stops phones that already have it.");
        box.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Phone remote")
                .setView(Ui.dialogBody(box))
                .setPositiveButton("Done", null)
                .setNegativeButton("Turn off", (x, w) -> { prefs.setPhoneRemote(false); RemoteServer.sync(this); render(); })
                .setNeutralButton("New code", (x, w) -> { prefs.newRemoteKey(); showPhoneRemote(); })
                .show();
        if (d.getWindow() != null) d.getWindow().setLayout(Ui.dp(this, 900), -2);
    }

    @Override protected void onStop() {
        if (phoneServer != null) { phoneServer.stop(); phoneServer = null; }
        super.onStop();
    }

    /** Add (index -1) or edit / remove a camera. */
    private void askCamera(int index) {
        java.util.List<String[]> cams = prefs.cameras();
        boolean editing = index >= 0 && index < cams.size();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, 0, p, 0);
        EditText name = new EditText(this);
        name.setHint("Name, e.g. Front door");
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText url = new EditText(this);
        url.setHint("rtsp://user:password@192.168.1.50/live0");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (editing) { name.setText(cams.get(index)[0]); url.setText(cams.get(index)[1]); }
        box.addView(name);
        box.addView(url);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(editing ? "Edit camera" : "Add camera")
                .setMessage("In the Eufy app: camera → Settings → Storage (or NAS) → RTSP stream. "
                        + "Turn it on, set a user name and password, and copy the address it shows.")
                .setView(Ui.dialogBody(box))
                .setPositiveButton("Save", (d, w) -> {
                    String n = name.getText().toString().trim(), u = url.getText().toString().trim();
                    if (u.isEmpty()) { Toast.makeText(this, "Enter the camera's stream address", Toast.LENGTH_LONG).show(); return; }
                    if (!u.matches("(?i)^(rtsps?|https?)://.+")) u = "rtsp://" + u;
                    // The video library splits the address at the first "@", so an "@" inside the
                    // user name or password sends it to the wrong address. Warn rather than fail later.
                    int s = u.indexOf("://") + 3, at = u.lastIndexOf('@');
                    if (at > s && u.substring(s, at).contains("@"))
                        Toast.makeText(this, "This camera's user name or password contains \"@\", which the player can't use. "
                                + "Change the camera's RTSP password in the Eufy app to one without \"@\".", Toast.LENGTH_LONG).show();
                    if (n.isEmpty()) n = "Camera " + (editing ? index + 1 : cams.size() + 1);
                    java.util.List<String[]> list = prefs.cameras();
                    if (editing) list.set(index, new String[]{n, u}); else list.add(new String[]{n, u});
                    prefs.setCameras(list);
                    AppLog.i("Cameras", (editing ? "Edited " : "Added ") + n + " · " + u);
                    render();
                })
                .setNegativeButton("Cancel", null);
        if (editing) b.setNeutralButton("Remove", (d, w) -> {
            java.util.List<String[]> list = prefs.cameras();
            AppLog.i("Cameras", "Removed " + list.get(index)[0]);
            list.remove(index);
            prefs.setCameras(list);
            render();
        });
        b.show();
    }

    /** Today's log, newest at the bottom (scroll with Up / Down). */
    private void showLog() {
        String all = AppLog.today();
        String[] lines = all.isEmpty() ? new String[0] : all.split("\n");
        int from = Math.max(0, lines.length - 400); // the end of the day is what matters; keep the dialog light
        StringBuilder sb = new StringBuilder();
        if (from > 0) sb.append("… ").append(from).append(" earlier lines not shown …\n");
        for (int k = from; k < lines.length; k++) sb.append(lines[k]).append('\n');
        if (lines.length == 0) sb.append("Nothing logged yet today.");
        sb.append("\nFiles: ").append(AppLog.folder());

        TextView t = Ui.text(this, 13, Ui.TEXT, false);
        t.setSingleLine(false);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setText(sb);
        int p = Ui.dp(this, 16);
        t.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.setFocusable(true); // so the remote's Up / Down scroll it
        sv.addView(t);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Log · today")
                .setView(Ui.dialogBody(sv))
                .setPositiveButton("Close", null)
                .show();
        sv.post(() -> { sv.fullScroll(View.FOCUS_DOWN); sv.requestFocus(); });
        if (d.getWindow() != null) d.getWindow().setLayout(Ui.dp(this, 900), Ui.dp(this, 480));
    }

    private void askWeather() {
        EditText in = new EditText(this);
        in.setHint("ZIP code or city (leave blank to turn off)");
        in.setText(prefs.weatherPlace());
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("Weather")
                .setMessage("Shown next to the clock. Uses Open-Meteo (free, no account).")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    String q = in.getText().toString().trim();
                    if (q.isEmpty()) {
                        prefs.setWeather("", "", "", prefs.weatherFahrenheit());
                        render();
                        return;
                    }
                    Toast.makeText(this, "Looking up " + q + "…", Toast.LENGTH_SHORT).show();
                    net.execute(() -> {
                        Weather.Place p = null;
                        try { p = Weather.geocode(q); } catch (Exception ignored) { }
                        final Weather.Place place = p;
                        ui.post(() -> {
                            if (place == null) {
                                Toast.makeText(this, "Couldn't find \"" + q + "\". Try a ZIP code or \"City, State\".",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            prefs.setWeather(place.name, place.lat, place.lon, place.fahrenheit);
                            Weather.get().refreshIfStale(this, null);
                            render();
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Search the network for Tunarr servers and let the user pick one (or turn Tunarr off). */
    private void findTunarr() {
        AlertDialog searching = new AlertDialog.Builder(this)
                .setTitle("Looking for Tunarr…")
                .setMessage("Searching your home network. This can take up to 15 seconds.")
                .setNegativeButton("Cancel", null)
                .show();
        net.execute(() -> {
            java.util.List<TunarrClient.Found> found = TunarrClient.find(prefs.tunerIp(), prefs.tunarrUrl());
            ui.post(() -> {
                if (!searching.isShowing()) return; // cancelled
                searching.dismiss();
                showTunarrChoices(found);
            });
        });
    }

    private void showTunarrChoices(java.util.List<TunarrClient.Found> found) {
        String current = prefs.tunarrUrl().isEmpty() ? "" : TunarrClient.normalize(prefs.tunarrUrl());
        java.util.List<CharSequence> items = new java.util.ArrayList<>();
        for (TunarrClient.Found f : found) {
            items.add((f.base.equals(current) ? "✓  " : "") + f.label() + "\n" + f.base);
        }
        items.add((current.isEmpty() ? "✓  " : "") + "Off\nDon't use Tunarr");
        items.add("Enter an address…");
        new AlertDialog.Builder(this)
                .setTitle(found.isEmpty() ? "No Tunarr server found" : found.size() == 1 ? "Found 1 Tunarr server" : "Found " + found.size() + " Tunarr servers")
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                    if (which < found.size()) {
                        TunarrClient.Found f = found.get(which);
                        prefs.setTunarrUrl(f.base);
                        AppLog.i("Channels", "Tunarr chosen: " + f.label() + " at " + f.base);
                        Toast.makeText(this, "Using " + f.label() + " at " + f.base, Toast.LENGTH_SHORT).show();
                    } else if (which == found.size()) {
                        prefs.setTunarrUrl("");
                    } else {
                        askTunarrUrl();
                        return;
                    }
                    ChannelStore.get().refresh(this);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
        if (found.isEmpty())
            Toast.makeText(this, "Check Tunarr is running and on the same network, or enter its address.", Toast.LENGTH_LONG).show();
    }

    // ---- Live TV Home DVR ----

    private void findDvr() {
        AlertDialog searching = new AlertDialog.Builder(this)
                .setTitle("Looking for the DVR…")
                .setMessage("Searching your home network. This takes a few seconds.")
                .setNegativeButton("Cancel", null)
                .show();
        net.execute(() -> {
            java.util.List<String> found = DvrClient.find();
            ui.post(() -> {
                if (!searching.isShowing()) return;
                searching.dismiss();
                java.util.List<CharSequence> items = new java.util.ArrayList<>();
                for (String f : found) items.add((f.equals(DvrClient.strip(prefs.dvrHomeUrl())) ? "✓  " : "") + "Live TV Home DVR\n" + f);
                items.add("Enter an address…");
                new AlertDialog.Builder(this)
                        .setTitle(found.isEmpty() ? "No DVR found" : found.size() == 1 ? "Found 1 DVR" : "Found " + found.size() + " DVRs")
                        .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                            if (which < found.size()) useDvr(found.get(which)); else askDvrUrl();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                if (found.isEmpty())
                    Toast.makeText(this, "Check the DVR is running and on the same network, or enter its address.", Toast.LENGTH_LONG).show();
            });
        });
    }

    private void askDvrUrl() {
        EditText in = new EditText(this);
        in.setHint("e.g. 192.168.1.20 or http://nas.local:8866 (blank to turn off)");
        in.setText(prefs.dvrHomeUrl());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("DVR server")
                .setMessage("Live TV goes through the DVR so it can share the tuners with recordings, and you can record from the Full Guide.")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    String v = in.getText().toString().trim();
                    if (v.isEmpty()) { prefs.setDvrUrl(""); ChannelStore.get().refresh(this); DvrStore.get().refresh(this); render(); }
                    else useDvr(DvrClient.strip(v));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The DVR's https:// address through the NAS's reverse proxy, used when the home one doesn't answer. */
    private void askDvrAwayUrl() {
        EditText in = new EditText(this);
        in.setHint("e.g. https://dvr.yourname.synology.me (blank for none)");
        in.setText(prefs.dvrAwayUrl());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("DVR away from home")
                .setMessage("When the address above doesn't answer (you're not at home), Live TV Home uses this one. "
                        + "Set it up on the NAS first: see \"Watching away from home\" in the DVR's instructions. The server needs an API key for this.")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    String v = in.getText().toString().trim();
                    if (!v.isEmpty() && !v.matches("(?i)^https?://.*")) v = "https://" + v;
                    final String url = v;
                    prefs.setDvrAwayUrl(url);
                    AppLog.i("DVR", url.isEmpty() ? "No away-from-home DVR address" : "DVR away-from-home address set: " + url);
                    if (url.isEmpty()) { ChannelStore.get().refresh(this); DvrStore.get().refresh(this); render(); return; }
                    net.execute(() -> {
                        DvrClient c = new DvrClient(url, prefs.dvrKey());
                        boolean ok = c.answers(), key = !ok && c.needsKey();
                        ui.post(() -> {
                            Toast.makeText(this, ok ? "The DVR answers at " + DvrClient.strip(url)
                                    : key ? "It answers, but needs the DVR's API key" : "Saved, but nothing answers there yet", Toast.LENGTH_LONG).show();
                            ChannelStore.get().refresh(this);
                            DvrStore.get().refresh(this);
                            render();
                            if (key) askDvrKey();
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askDvrKey() {
        EditText in = new EditText(this);
        in.setHint("The server's DVR_API_KEY");
        in.setText(prefs.dvrKey());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("DVR API key")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setDvrKey(in.getText().toString());
                    ChannelStore.get().refresh(this);
                    DvrStore.get().refresh(this);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Link a DVR: check it answers first, and ask for its key if it wants one. */
    private void useDvr(String url) {
        net.execute(() -> {
            DvrClient c = new DvrClient(url, prefs.dvrKey());
            boolean ok = c.answers(), key = !ok && c.needsKey();
            ui.post(() -> {
                prefs.setDvrUrl(url);
                AppLog.i("DVR", "DVR linked at " + url + (ok ? "" : key ? " (needs its API key)" : " (not answering yet)"));
                Toast.makeText(this, ok ? "Using the DVR at " + url : key ? "This DVR needs its API key" : "Saved, but the DVR isn't answering yet",
                        Toast.LENGTH_LONG).show();
                ChannelStore.get().refresh(this);
                DvrStore.get().refresh(this);
                render();
                if (key) askDvrKey();
            });
        });
    }

    private void askTunarrUrl() {
        EditText in = new EditText(this);
        in.setHint("e.g. http://192.168.1.50:8000 (leave blank to turn off)");
        in.setText(prefs.tunarrUrl());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("Tunarr server")
                .setMessage("Its channels are added after your antenna channels, with Tunarr's own guide.")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setTunarrUrl(in.getText().toString());
                    ChannelStore.get().refresh(this);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean isRestrictedProfile() { return Apps.isRestrictedProfile(this); }

    @Override protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        if (HomeApps.onResult(this, requestCode, resultCode)) { render(); return; }
        super.onActivityResult(requestCode, resultCode, data);
    }

    /** Which launcher the Home button opens: Live TV Home, the original one, or another installed. */
    private void chooseHomeApp() {
        java.util.List<HomeApps.Entry> apps = HomeApps.list(this);
        String current = HomeApps.currentPackage(this);
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            HomeApps.Entry e = apps.get(i);
            names[i] = e.label + (e.pkg.equals(current) ? "   ✓ current" : "");
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Home screen app")
                .setItems(names, (d, which) -> {
                    HomeApps.Entry e = apps.get(which);
                    if (e.pkg.equals(current)) return;
                    if (e.ours) { HomeApps.useOurs(this); return; }
                    new android.app.AlertDialog.Builder(this)
                            .setTitle("Switch to " + e.label + "?")
                            .setMessage("The Home button will open " + e.label + " instead of Live TV Home.\n\n"
                                    + "Live TV Home stays installed: open it from your apps, then Settings › System › "
                                    + "Home screen app to switch back.")
                            .setPositiveButton("Switch", (d2, w) -> HomeApps.switchTo(this, e))
                            .setNegativeButton("Cancel", null)
                            .show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Just the host, so playlist links with a username / password in them aren't shown on the TV. */
    private static String shortUrl(String u) {
        try {
            android.net.Uri p = android.net.Uri.parse(u.matches("(?i)^[a-z]+://.*") ? u : "http://" + u);
            return p.getHost() + (p.getPort() > 0 ? ":" + p.getPort() : "") + (p.getPath() != null && p.getPath().length() > 1 ? "/…" : "");
        } catch (Exception e) {
            return "set";
        }
    }

    // ---- IPTV sources ----

    private Prefs.IptvSource iptvSource(String id) {
        for (Prefs.IptvSource s : prefs.iptvSources()) if (s.id.equals(id)) return s;
        return null;
    }

    /** Saves one source's changes (or removes it with remove = true) and reloads the channels. */
    private void saveIptvSource(Prefs.IptvSource changed, boolean remove) {
        java.util.List<Prefs.IptvSource> all = prefs.iptvSources();
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (!all.get(i).id.equals(changed.id)) continue;
            found = true;
            if (remove) all.remove(i); else all.set(i, changed);
            break;
        }
        if (!found && !remove) all.add(changed);
        prefs.setIptvSources(all);
        IptvClient.forgetGuide();
        ChannelStore.get().refresh(this);
        render();
    }

    /** One source: name, playlist, guide, groups, remove. */
    private void iptvSourceMenu(String id) {
        Prefs.IptvSource s = iptvSource(id);
        if (s == null) return;
        int groups = ChannelStore.get().iptvGroups(id).size(), hidden = s.hidden.size();
        String guide = !s.guide.isEmpty() ? shortUrl(s.guide)
                : !IptvClient.xtreamGuide(s.url).isEmpty() ? "Automatic (your provider's xmltv.php)" : "From the playlist, if it names one";
        String[] items = {
                "Name:  " + s.name,
                "Playlist:  " + shortUrl(s.url),
                "Guide:  " + guide,
                "Channel groups:  " + (groups == 0 ? "none in the playlist"
                        : hidden == 0 ? "all " + groups + " shown" : (groups - Math.min(hidden, groups)) + " of " + groups + " shown"),
                "Remove this source",
        };
        new AlertDialog.Builder(this)
                .setTitle(s.name)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: askIptvText(s, "name"); break;
                        case 1: askIptvText(s, "url"); break;
                        case 2: askIptvText(s, "guide"); break;
                        case 3: pickIptvGroups(s); break;
                        default:
                            new AlertDialog.Builder(this)
                                    .setTitle("Remove " + s.name + "?")
                                    .setMessage(isRestrictedProfile()
                                            ? "Its channels leave the channel list. It can't be added back in a restricted profile."
                                            : "Its channels leave the channel list. (Favorites are kept, in case you add it back.)")
                                    .setPositiveButton("Remove", (d2, w) -> {
                                        AppLog.i("Channels", "IPTV source removed: " + s.name);
                                        saveIptvSource(s, true);
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** A restricted profile can't add playlists, or point a source it has at another one. */
    private void iptvLocked() {
        new AlertDialog.Builder(this)
                .setTitle("Restricted profile")
                .setMessage("IPTV sources can't be added, or their playlist changed, in a restricted profile.")
                .setPositiveButton("OK", null)
                .show();
    }

    /** A new source: its name and playlist (the guide can be set after). */
    private void addIptvSource() {
        if (isRestrictedProfile()) { iptvLocked(); return; }
        int count = prefs.iptvSources().size();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        EditText name = new EditText(this);
        name.setHint("Name, e.g. Sports");
        name.setText(count == 0 ? "IPTV" : "IPTV " + (count + 1));
        name.setSingleLine(true);
        box.addView(name);
        EditText url = new EditText(this);
        url.setHint("Playlist link, e.g. http://example.com/playlist.m3u");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(url);
        new AlertDialog.Builder(this)
                .setTitle("Add IPTV source")
                .setMessage("An M3U / M3U8 playlist link from an IPTV provider (an Xtream get.php?…type=m3u_plus link works too). "
                        + "Its channels are added after your other channels. Tip: typing links is easier from your phone.")
                .setView(Ui.dialogBody(box))
                .setPositiveButton("Add", (d, w) -> {
                    String u = url.getText().toString().trim();
                    if (u.isEmpty()) return;
                    Prefs.IptvSource s = new Prefs.IptvSource();
                    s.id = prefs.newIptvSourceId();
                    s.name = name.getText().toString().trim().isEmpty() ? "IPTV " + (count + 1) : name.getText().toString().trim();
                    s.url = u;
                    AppLog.i("Channels", "IPTV source added: " + s.name);
                    saveIptvSource(s, false);
                    Toast.makeText(this, "Loading " + s.name + "…", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Edit one text setting of a source: "name", "url" (playlist) or "guide". */
    private void askIptvText(Prefs.IptvSource s, String field) {
        boolean guide = field.equals("guide"), isName = field.equals("name");
        if (!guide && !isName && isRestrictedProfile()) { iptvLocked(); return; }
        EditText in = new EditText(this);
        in.setHint(isName ? "e.g. Sports" : guide ? "e.g. http://example.com/epg.xml.gz (blank = from the playlist)"
                : "e.g. http://example.com/playlist.m3u");
        in.setText(isName ? s.name : guide ? s.guide : s.url);
        in.setInputType(isName ? InputType.TYPE_CLASS_TEXT : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle(isName ? "Name" : guide ? s.name + " guide (XMLTV)" : s.name + " playlist (M3U)")
                .setMessage(isName ? "Shown in Settings and the log." : guide
                        ? "An XMLTV guide file (plain or .gz). Channels are matched by tvg-id, then by name."
                        : "An M3U / M3U8 playlist link (an Xtream get.php?…type=m3u_plus link works too).")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    String v = in.getText().toString().trim();
                    if (isName) { if (!v.isEmpty()) s.name = v; }
                    else if (guide) s.guide = v;
                    else {
                        if (v.isEmpty()) return;
                        if (!v.equals(s.url)) s.hidden = new java.util.HashSet<>(); // a different playlist: its own groups
                        s.url = v;
                    }
                    saveIptvSource(s, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Choose which playlist groups (group-title) of one source appear in the channel list. */
    private void pickIptvGroups(Prefs.IptvSource src) {
        java.util.List<String> groups = ChannelStore.get().iptvGroups(src.id);
        if (groups.isEmpty()) {
            Toast.makeText(this, "This playlist has no groups (or hasn't loaded yet).", Toast.LENGTH_LONG).show();
            return;
        }
        java.util.Set<String> hidden = src.hidden;
        String[] names = groups.toArray(new String[0]);
        boolean[] shown = new boolean[names.length];
        for (int i = 0; i < names.length; i++) shown[i] = !hidden.contains(names[i]);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("IPTV groups to show")
                .setMultiChoiceItems(names, shown, (d, i, on) -> shown[i] = on)
                .setPositiveButton("Save", (d, w) -> {
                    java.util.Set<String> h = new java.util.HashSet<>();
                    for (int i = 0; i < names.length; i++) if (!shown[i]) h.add(names[i]);
                    src.hidden = h;
                    saveIptvSource(src, false);
                    Toast.makeText(this, "Reloading channels…", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(allTrue(shown) ? "Hide all" : "Show all", null)
                .setNegativeButton("Cancel", null)
                .show();
        // Hide all / Show all ticks or clears every box without closing; Save applies it.
        android.widget.Button toggle = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
        toggle.setOnClickListener(v -> {
            boolean on = !allTrue(shown);
            android.widget.ListView lv = dlg.getListView();
            for (int i = 0; i < names.length; i++) {
                shown[i] = on;
                lv.setItemChecked(i, on);
            }
            toggle.setText(on ? "Hide all" : "Show all");
        });
        // Keep the label right as single boxes are ticked.
        dlg.getListView().setOnItemClickListener((parent, view, pos, id) -> {
            shown[pos] = dlg.getListView().isItemChecked(pos);
            toggle.setText(allTrue(shown) ? "Hide all" : "Show all");
        });
    }

    private static boolean allTrue(boolean[] b) {
        for (boolean x : b) if (!x) return false;
        return true;
    }

    private final android.os.Handler ui =new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService net = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** plex.tv/link sign-in: show a code, poll until it's entered, then find the server on the LAN. */
    private void linkPlex() {
        final PlexClient pc = new PlexClient(prefs.clientId());
        final TextView msg = Ui.text(this, 18, Ui.TEXT, false);
        msg.setSingleLine(false);
        msg.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 8));
        msg.setText("Getting a code from Plex…");
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Link Plex")
                .setView(Ui.dialogBody(msg))
                .setNegativeButton("Cancel", null)
                .show();
        net.execute(() -> {
            try {
                PlexClient.Pin pin = pc.createPin();
                ui.post(() -> msg.setText("On your phone or computer, go to\n\nplex.tv/link\n\nand enter:   "
                        + pin.code + "\n\nSign in as the Plex user you want this profile to use."));
                for (int i = 0; i < 150 && dlg.isShowing(); i++) { // ~5 minutes
                    Thread.sleep(2000);
                    String token = pc.checkPin(pin.id);
                    if (token == null) continue;
                    ui.post(() -> msg.setText("Linked. Finding your Plex server…"));
                    prefs.setPlexUserToken(token);
                    String[] server = pc.findServer(token);
                    prefs.setPlexUrl(server[0]);
                    prefs.setPlexToken(server[1]);
                    ui.post(() -> {
                        dlg.dismiss();
                        PlexStore.get().refresh(this);
                        Toast.makeText(this, "Plex connected · " + server[2], Toast.LENGTH_SHORT).show();
                        render();
                    });
                    return;
                }
            } catch (Exception e) {
                AppLog.w("Plex", "Linking failed: " + e.getMessage());
                String why = e instanceof java.net.UnknownHostException
                        ? "Couldn't reach plex.tv. Check that this device is online, and that a DNS or ad blocker isn't blocking plex.tv."
                        : "Couldn't link Plex: " + e.getMessage();
                ui.post(() -> msg.setText(why));
            }
        });
    }

    // ---- Streaming apps' Continue Watching ----

    private static final int REQ_TV_LISTINGS = 71;

    /** Sources group: Prime Video, Disney+, Netflix and Hulu in Continue Watching (WatchNextStore). */
    private void streamingGroup() {
        boolean on = prefs.streamingContinue(), allowed = WatchNextStore.allowed(this);
        int total = WatchNextStore.get().items().size();
        group("Streaming apps", !on ? "Off" : !allowed ? "Not allowed yet" : total + (total == 1 ? " title" : " titles") + " in Continue Watching",
                !on || !allowed ? DOT_OFF : total > 0 ? DOT_OK : DOT_WARN, () -> {
            row("Show in Continue Watching", !on ? "Off" : allowed ? "On" : "Click to allow", v -> {
                if (on && !allowed) { requestPermissions(new String[]{WatchNextStore.PERMISSION}, REQ_TV_LISTINGS); return; }
                prefs.setStreamingContinue(!on);
                WatchNextStore.get().refresh(this);
                render();
                if (!on && !allowed) requestPermissions(new String[]{WatchNextStore.PERMISSION}, REQ_TV_LISTINGS);
            });
            if (!on || !allowed) return;
            java.util.List<Apps.AppEntry> apps = Apps.list(this);
            for (String[] s : WatchNextStore.SERVICES) {
                String pkg = null;
                for (Apps.AppEntry e : apps) if (s[0].equals(WatchNextStore.serviceName(e.pkg))) { pkg = e.pkg; break; }
                int n = WatchNextStore.get().count(s[0]);
                String open = pkg;
                row(s[0], pkg == null ? "Not installed" : n == 0 ? "Shares nothing here"
                        : n + (n == 1 ? " title" : " titles"), v -> { if (open != null) Apps.launch(this, open); });
            }
        });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_TV_LISTINGS) return;
        boolean ok = WatchNextStore.allowed(this);
        AppLog.i("Streaming", "Permission to read TV listings: " + (ok ? "allowed" : "not allowed"));
        if (ok) WatchNextStore.get().refresh(this);
        else new android.app.AlertDialog.Builder(this)
                .setTitle("Permission needed")
                .setMessage("Android has to allow Live TV Home to read TV listings, where streaming apps share what you're watching. "
                        + "If it doesn't ask, open the app's Android settings and look under Permissions, or run this from a computer:\n\n"
                        + "adb shell pm grant " + getPackageName() + " " + WatchNextStore.PERMISSION)
                .setPositiveButton("App settings", (d, w) -> {
                    try {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", getPackageName(), null)));
                    } catch (RuntimeException e) {
                        Toast.makeText(this, "Android's app settings aren't available here", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
        render();
    }

    // ---- Jellyfin / Emby ----

    /** A Sources group for a Jellyfin or Emby server: address, sign in, sign out. */
    private void mediaGroup(String kind) {
        String name = MediaStore.sourceName(kind);
        boolean set = !prefs.mediaUrl(kind).isEmpty(), signed = prefs.mediaConnected(kind);
        boolean working = MediaStore.get().working(kind);
        String problem = MediaStore.get().status(kind);
        String summary = !set ? "Not set up" : !signed ? "Not signed in"
                : working ? "Signed in as " + prefs.mediaUserName(kind) : problem.isEmpty() ? "Connecting…" : problem;
        group(name, summary, !set ? DOT_OFF : signed && working ? DOT_OK : DOT_WARN, () -> {
            row(name + " server", set ? prefs.mediaUrl(kind) : "Click to add its address", v -> askMediaUrl(kind));
            if (set) row("Sign in", signed ? "Signed in as " + prefs.mediaUserName(kind) + " · click to switch"
                    : JellyfinClient.JELLYFIN.equals(kind) ? "Quick Connect, or username and password" : "Username and password",
                    v -> mediaSignIn(kind));
            if (signed) row("Sign out", "Removes " + name + " from Continue Watching", v -> {
                prefs.setMediaLogin(kind, "", "", "");
                AppLog.i(name, "Signed out");
                MediaStore.get().refresh(this);
                render();
            });
        });
    }

    private JellyfinClient mediaClient(String kind) {
        return new JellyfinClient(kind, prefs.mediaUrl(kind), prefs.clientId());
    }

    private void askMediaUrl(String kind) {
        String name = MediaStore.sourceName(kind);
        EditText in = new EditText(this);
        in.setHint("e.g. http://192.168.1.20:8096");
        in.setText(prefs.mediaUrl(kind));
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle(name + " server address")
                .setMessage("The address you open " + name + " at in a browser, with its port (usually 8096). "
                        + "Tip: typing it from your phone is easier (Set up from your phone).")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setMediaUrl(kind, in.getText().toString());
                    render();
                    if (prefs.mediaUrl(kind).isEmpty()) { MediaStore.get().refresh(this); return; }
                    // Check it answers, then go straight on to signing in.
                    JellyfinClient jc = mediaClient(kind);
                    net.execute(() -> {
                        try {
                            String[] info = jc.info();
                            AppLog.i(name, "Server found: " + info[0] + " (" + info[1] + " " + info[2] + ")");
                            ui.post(() -> {
                                Toast.makeText(this, "Found " + info[0], Toast.LENGTH_SHORT).show();
                                if (!prefs.mediaConnected(kind)) mediaSignIn(kind);
                            });
                        } catch (Exception e) {
                            AppLog.w(name, "No answer from " + prefs.mediaUrl(kind) + " (" + e.getMessage() + ")");
                            ui.post(() -> Toast.makeText(this, "No " + name + " server answered at that address",
                                    Toast.LENGTH_LONG).show());
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Jellyfin: offer Quick Connect when the server has it on; otherwise username and password. */
    private void mediaSignIn(String kind) {
        if (!JellyfinClient.JELLYFIN.equals(kind)) { mediaPasswordSignIn(kind); return; }
        JellyfinClient jc = mediaClient(kind);
        net.execute(() -> {
            boolean quick = jc.quickConnectEnabled();
            ui.post(() -> {
                if (!quick) { mediaPasswordSignIn(kind); return; }
                new AlertDialog.Builder(this)
                        .setTitle("Sign in to Jellyfin")
                        .setItems(new CharSequence[]{"Quick Connect\nApprove a code in the Jellyfin app on your phone",
                                "Username and password"}, (d, which) -> {
                            if (which == 0) mediaQuickConnect(kind); else mediaPasswordSignIn(kind);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        });
    }

    private void mediaPasswordSignIn(String kind) {
        String name = MediaStore.sourceName(kind);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        form.setPadding(p, Ui.dp(this, 8), p, 0);
        EditText user = new EditText(this);
        user.setHint("Username");
        user.setText(prefs.mediaUserName(kind));
        user.setInputType(InputType.TYPE_CLASS_TEXT);
        EditText pass = new EditText(this);
        pass.setHint("Password (blank if none)");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(user);
        form.addView(pass);
        new AlertDialog.Builder(this)
                .setTitle("Sign in to " + name)
                .setView(Ui.dialogBody(form))
                .setPositiveButton("Sign in", (d, w) -> {
                    String u = user.getText().toString().trim(), pw = pass.getText().toString();
                    JellyfinClient jc = mediaClient(kind);
                    net.execute(() -> {
                        try {
                            mediaSignedIn(kind, jc.signIn(u, pw));
                        } catch (Exception e) {
                            AppLog.w(name, "Sign-in failed (" + e.getMessage() + ")");
                            ui.post(() -> Toast.makeText(this, "Couldn't sign in: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void mediaQuickConnect(String kind) {
        final JellyfinClient jc = mediaClient(kind);
        final TextView msg = Ui.text(this, 18, Ui.TEXT, false);
        msg.setSingleLine(false);
        msg.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 8));
        msg.setText("Getting a code from Jellyfin…");
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Jellyfin Quick Connect")
                .setView(Ui.dialogBody(msg))
                .setNegativeButton("Cancel", null)
                .show();
        net.execute(() -> {
            try {
                JellyfinClient.QuickCode q = jc.quickConnectStart();
                ui.post(() -> msg.setText("In the Jellyfin app on your phone or computer, signed in as you, open\n\n"
                        + "Settings  ›  Quick Connect\n\nand enter:   " + q.code));
                for (int i = 0; i < 100 && dlg.isShowing(); i++) { // ~5 minutes
                    Thread.sleep(3000);
                    String[] login = jc.quickConnectCheck(q.secret);
                    if (login == null) continue;
                    ui.post(dlg::dismiss);
                    mediaSignedIn(kind, login);
                    return;
                }
            } catch (Exception e) {
                ui.post(() -> msg.setText("Couldn't use Quick Connect: " + e.getMessage()));
            }
        });
    }

    /** Saves a sign-in ({token, userId, userName}) and loads the rows. Called off the main thread. */
    private void mediaSignedIn(String kind, String[] login) {
        String name = MediaStore.sourceName(kind);
        prefs.setMediaLogin(kind, login[0], login[1], login[2]);
        AppLog.i(name, "Signed in as " + login[2]);
        ui.post(() -> {
            MediaStore.get().addListener(mediaLoaded);
            MediaStore.get().refresh(this);
            Toast.makeText(this, name + ": signed in as " + login[2], Toast.LENGTH_SHORT).show();
            render();
        });
    }

    /** Re-show Sources once the rows have loaded, so the status dot turns green. */
    private final ChannelStore.Listener mediaLoaded = new ChannelStore.Listener() {
        @Override public void onChannelsChanged() {
            MediaStore.get().removeListener(this);
            if (!isFinishing()) render();
        }
    };

    private void askPlexUrl() {
        EditText in = new EditText(this);
        in.setHint("e.g. http://192.168.1.20:32400");
        in.setText(prefs.plexUrl());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("Plex server address")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setPlexUrl(in.getText().toString());
                    PlexStore.get().refresh(this);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- Updates ----

    /** Ask GitHub for the newest release; offer to install it if it's newer than this one. */
    private void checkForUpdates() {
        UpdateUi.checkNow(this);
    }

    private void askPin() {
        EditText in = new EditText(this);
        in.setHint("4+ digits, blank to turn off");
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Launcher settings PIN")
                .setMessage("Guards this screen only. Your restricted-profile PIN is separate and unchanged.")
                .setView(Ui.dialogBody(in))
                .setPositiveButton("Save", (d, w) -> {
                    String s = in.getText().toString().trim();
                    if (!s.isEmpty() && s.length() < 4) {
                        Toast.makeText(this, "Use at least 4 digits", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    prefs.setPin(s);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String layoutName(String l) {
        switch (l) {
            case Prefs.LAYOUT_WALL: return "B · Channel Wall";
            case Prefs.LAYOUT_SIMPLE: return "C · Simple";
            default: return "A · Guide";
        }
    }

    private static String playerName(String p) {
        switch (p) {
            case Prefs.PLAYER_EXTERNAL: return "Another video app (VLC, Kodi…)";
            case Prefs.PLAYER_HDHR_APP: return "HDHomeRun app (opens its guide)";
            default: return "Built-in player (fastest)";
        }
    }
}
