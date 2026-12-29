package com.livetvhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/** All launcher settings. Stored per Android user, so the restricted profile has its own copy. */
public final class Prefs {
    public static final String LAYOUT_GUIDE = "guide";
    public static final String LAYOUT_WALL = "wall";
    public static final String LAYOUT_SIMPLE = "simple";

    public static final String PLAYER_BUILTIN = "builtin";
    public static final String PLAYER_EXTERNAL = "external";
    public static final String PLAYER_HDHR_APP = "hdhr";

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    public String layout() { return sp.getString("layout", LAYOUT_GUIDE); }
    public void setLayout(String v) { sp.edit().putString("layout", v).apply(); }

    public String player() { return sp.getString("player", PLAYER_BUILTIN); }
    public void setPlayer(String v) { sp.edit().putString("player", v).apply(); }

    public boolean favoritesOnly() { return sp.getBoolean("favoritesOnly", false); }
    public void setFavoritesOnly(boolean v) { sp.edit().putBoolean("favoritesOnly", v).apply(); }

    public String tunerIp() { return sp.getString("tunerIp", ""); }
    public void setTunerIp(String v) { sp.edit().putString("tunerIp", v == null ? "" : v.trim()).apply(); }

    /** Pop-up weather alerts (US, National Weather Service). */
    public boolean weatherAlerts() { return sp.getBoolean("weatherAlerts", true); }
    public void setWeatherAlerts(boolean v) { sp.edit().putBoolean("weatherAlerts", v).apply(); }

    /** IDs of alerts the user dismissed (kept until they've expired, then pruned). */
    public java.util.Set<String> dismissedAlerts() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        long now = System.currentTimeMillis();
        for (String s : sp.getStringSet("dismissedAlerts", java.util.Collections.emptySet())) {
            int bar = s.lastIndexOf('|');
            long until = bar > 0 ? Long.parseLong(s.substring(bar + 1)) : 0;
            if (until == 0 || until > now) ids.add(bar > 0 ? s.substring(0, bar) : s);
        }
        return ids;
    }
    public void dismissAlert(String id, long untilMs) {
        java.util.Set<String> keep = new java.util.HashSet<>();
        long now = System.currentTimeMillis();
        for (String s : sp.getStringSet("dismissedAlerts", java.util.Collections.emptySet())) {
            int bar = s.lastIndexOf('|');
            long until = bar > 0 ? Long.parseLong(s.substring(bar + 1)) : 0;
            if (until > now) keep.add(s); // prune expired ones
        }
        keep.add(id + "|" + (untilMs > 0 ? untilMs : now + 24 * 3600_000L));
        sp.edit().putStringSet("dismissedAlerts", keep).apply();
    }

    /** Muted live video of the selected channel in the Guide's preview panel (uses a tuner while shown). */
    public boolean livePreview() { return sp.getBoolean("livePreview", true); }
    public void setLivePreview(boolean v) { sp.edit().putBoolean("livePreview", v).apply(); }

    /** When the app starts (or the device boots), go straight to the last channel watched. */
    public boolean startOnLastChannel() { return sp.getBoolean("startOnLastChannel", true); }
    public void setStartOnLastChannel(boolean v) { sp.edit().putBoolean("startOnLastChannel", v).apply(); }

    /** Whether the one-time "set as your home screen?" prompt has been shown (or dismissed for good). */
    public boolean askedHome() { return sp.getBoolean("askedHome", false); }
    public void setAskedHome(boolean v) { sp.edit().putBoolean("askedHome", v).apply(); }

    /** Security cameras: [{"name":"Driveway","url":"rtsp://..."}] (stored only on this device). */
    public java.util.List<String[]> cameras() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp.getString("cameras", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.optString("name", "Camera " + (i + 1)), o.optString("url", "")});
            }
        } catch (Exception ignored) { }
        return out;
    }
    public void setCameras(java.util.List<String[]> cams) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (String[] c : cams) a.put(new org.json.JSONObject().put("name", c[0]).put("url", c[1]));
        } catch (Exception ignored) { }
        sp.edit().putString("cameras", a.toString()).apply();
    }

    /** Weather location (from Settings); blank latitude = weather off. */
    public String weatherPlace() { return sp.getString("weatherPlace", ""); }
    public String weatherLat() { return sp.getString("weatherLat", ""); }
    public String weatherLon() { return sp.getString("weatherLon", ""); }
    public boolean weatherFahrenheit() { return sp.getBoolean("weatherF", true); }
    public void setWeather(String place, String lat, String lon, boolean fahrenheit) {
        sp.edit().putString("weatherPlace", place == null ? "" : place)
                .putString("weatherLat", lat == null ? "" : lat)
                .putString("weatherLon", lon == null ? "" : lon)
                .putBoolean("weatherF", fahrenheit).apply();
    }

    /** One IPTV source: a playlist, its guide, and the playlist groups hidden from the channel list. */
    public static final class IptvSource {
        public String id = "", name = "", url = "", guide = "";
        public java.util.Set<String> hidden = new java.util.HashSet<>();
    }

    /**
     * Every IPTV source, in order. A setup from before there could be several (one playlist in
     * iptvUrl / iptvGuideUrl / iptvHiddenGroups) becomes the first source.
     */
    public java.util.List<IptvSource> iptvSources() {
        java.util.List<IptvSource> out = new java.util.ArrayList<>();
        String json = sp.getString("iptvSources", null);
        if (json == null) {
            if (!iptvUrl().isEmpty()) {
                IptvSource s = new IptvSource();
                s.id = "1";
                s.name = "IPTV";
                s.url = iptvUrl();
                s.guide = iptvGuideUrl();
                s.hidden = iptvHiddenGroups();
                out.add(s);
            }
            setIptvSources(out);
            return out;
        }
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                IptvSource s = new IptvSource();
                s.id = o.optString("id", String.valueOf(i + 1));
                s.name = o.optString("name", "IPTV");
                s.url = o.optString("url", "");
                s.guide = o.optString("guide", "");
                org.json.JSONArray h = o.optJSONArray("hidden");
                for (int j = 0; h != null && j < h.length(); j++) s.hidden.add(h.getString(j));
                if (!s.url.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) { }
        return out;
    }

    public void setIptvSources(java.util.List<IptvSource> list) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (IptvSource s : list) {
                a.put(new org.json.JSONObject().put("id", s.id).put("name", s.name).put("url", s.url)
                        .put("guide", s.guide).put("hidden", new org.json.JSONArray(s.hidden)));
            }
        } catch (Exception ignored) { }
        sp.edit().putString("iptvSources", a.toString()).apply();
    }

    /** A new source's id (unique among the current ones). */
    public String newIptvSourceId() {
        int max = 0;
        for (IptvSource s : iptvSources()) try { max = Math.max(max, Integer.parseInt(s.id)); } catch (Exception ignored) { }
        return String.valueOf(max + 1);
    }

    /** IPTV playlist (M3U / M3U8 or an Xtream get.php link); blank = not used. (Before several sources.) */
    public String iptvUrl() { return sp.getString("iptvUrl", ""); }
    public void setIptvUrl(String v) { sp.edit().putString("iptvUrl", v == null ? "" : v.trim()).apply(); }
    /** IPTV guide (XMLTV, may be .gz); blank = use the playlist's own url-tvg if it has one. */
    public String iptvGuideUrl() { return sp.getString("iptvGuideUrl", ""); }
    public void setIptvGuideUrl(String v) { sp.edit().putString("iptvGuideUrl", v == null ? "" : v.trim()).apply(); }
    /** IPTV groups (group-title) the user hid. */
    public java.util.Set<String> iptvHiddenGroups() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp.getString("iptvHiddenGroups", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { }
        return out;
    }
    public void setIptvHiddenGroups(java.util.Set<String> v) {
        sp.edit().putString("iptvHiddenGroups", new org.json.JSONArray(v).toString()).apply();
    }

    /** IPTV channels starred as favorites (by Channel.favKey); they sort to the top of the IPTV channels. */
    public java.util.Set<String> iptvFavorites() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp.getString("iptvFavorites", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { }
        return out;
    }
    public void setIptvFavorites(java.util.Set<String> v) {
        sp.edit().putString("iptvFavorites", new org.json.JSONArray(v).toString()).apply();
    }

    /** Tunarr server, e.g. http://192.168.1.50:8000; blank = not used. */
    public String tunarrUrl() { return sp.getString("tunarrUrl", ""); }
    public void setTunarrUrl(String v) { sp.edit().putString("tunarrUrl", v == null ? "" : v.trim()).apply(); }

    public String lastChannel() { return sp.getString("lastChannel", null); }
    public void setLastChannel(String v) {
        if (v == null) return;
        // Also the newest entry in the recent channels list (most recent first, no repeats).
        java.util.List<String> recent = recentChannels();
        recent.remove(v);
        recent.add(0, v);
        while (recent.size() > RECENT_MAX) recent.remove(recent.size() - 1);
        sp.edit().putString("lastChannel", v).putString("recentChannels", android.text.TextUtils.join("\n", recent)).apply();
    }

    static final int RECENT_MAX = 10;
    /** Channel numbers watched lately, most recent first. */
    public java.util.List<String> recentChannels() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String s : sp.getString("recentChannels", "").split("\n")) if (!s.isEmpty()) out.add(s);
        if (out.isEmpty() && lastChannel() != null) out.add(lastChannel());
        return out;
    }

    public boolean showAppRow() { return sp.getBoolean("showAppRow", true); }
    public void setShowAppRow(boolean v) { sp.edit().putBoolean("showAppRow", v).apply(); }

    /** Subtitles / closed captions in the player (the player's menu or CC button toggles it too). */
    /** Movies and shows: switch the TV to the video's frame rate (23.976 / 24 / 25 Hz …) while it plays. */
    public boolean matchFrameRate() { return sp.getBoolean("matchFrameRate", true); }
    public void setMatchFrameRate(boolean v) { sp.edit().putBoolean("matchFrameRate", v).apply(); }

    /**
     * Dolby Vision profile 7 (UHD Blu-ray): "auto" = Dolby Vision for MEL discs, HDR10 for FEL discs (which
     * flicker on the Shield); "dv" = always Dolby Vision; "hdr10" = always the HDR10 base layer.
     */
    public static final String DV7_AUTO = "auto", DV7_DV = "dv", DV7_HDR10 = "hdr10";
    public String dvProfile7Mode() { return sp.getString("dvP7Mode", DV7_AUTO); }
    public void setDvProfile7Mode(String v) { sp.edit().putString("dvP7Mode", v).apply(); }
    /** Per title: "fel" / "mel" once a profile 7 file has been checked (so it's only scanned once). */
    public String dvElKind(String titleKey) { return sp.getString("dvEl:" + titleKey, ""); }
    public void setDvElKind(String titleKey, String v) { sp.edit().putString("dvEl:" + titleKey, v).apply(); }

    /** Anonymous usage statistics (Usage.java), on unless turned off in Settings. */
    public boolean shareUsage() { return sp.getBoolean("shareUsage", true); }
    public void setShareUsage(boolean v) { sp.edit().putBoolean("shareUsage", v).apply(); }

    public boolean subtitles() { return sp.getBoolean("subtitles", false); }
    public void setSubtitles(boolean v) { sp.edit().putBoolean("subtitles", v).apply(); }

    /** The look: one of Ui.THEMES. */
    public String theme() { return sp.getString("theme", Ui.THEME_CLASSIC); }
    public void setTheme(String v) { sp.edit().putString("theme", v).apply(); }

    public boolean clock24h() { return sp.getBoolean("clock24h", false); }
    public void setClock24h(boolean v) { sp.edit().putBoolean("clock24h", v).apply(); }

    // ---- Plex ----
    public static final String PLEX_APP = "app";
    public static final String PLEX_BUILTIN = "builtin";

    public String plexUrl() { return sp.getString("plexUrl", ""); }
    public void setPlexUrl(String v) { sp.edit().putString("plexUrl", v == null ? "" : v.trim()).apply(); }
    public String plexToken() { return sp.getString("plexToken", ""); }
    public void setPlexToken(String v) { sp.edit().putString("plexToken", v == null ? "" : v.trim()).apply(); }
    /** The plex.tv sign-in itself (not the server's token): lets the app find the server again if it moves. */
    /** Live TV Home DVR server ("" = none: everything DVR-related stays off). */
    /** When this app last sent itself to the installer (0: not since), so the new version reopens. */
    public long updateStartedAt() { return sp.getLong("updateStartedAt", 0); }
    public void setUpdateStartedAt(long t) { sp.edit().putLong("updateStartedAt", t).commit(); }

    /** The DVR address in use: the home one, or the away-from-home one when that's what answers (DvrAddress). */
    public String dvrUrl() { return DvrAddress.current(dvrHomeUrl(), dvrAwayUrl()); }
    /** The address set for home (the NAS on the home network). */
    public String dvrHomeUrl() { return sp.getString("dvrUrl", ""); }
    public void setDvrUrl(String v) { sp.edit().putString("dvrUrl", v == null ? "" : v.trim()).apply(); DvrAddress.reset(); }
    /** Its address from outside the home, e.g. https://dvr.yourname.synology.me ("" = none). */
    public String dvrAwayUrl() { return sp.getString("dvrAwayUrl", ""); }
    public void setDvrAwayUrl(String v) { sp.edit().putString("dvrAwayUrl", v == null ? "" : v.trim()).apply(); DvrAddress.reset(); }
    /** A random name for this device, sent with its small streams (made once). */
    public String dvrDeviceId() {
        String id = sp.getString("dvrDeviceId", "");
        if (id.isEmpty()) {
            id = Long.toString(new java.security.SecureRandom().nextLong() & Long.MAX_VALUE, 36);
            sp.edit().putString("dvrDeviceId", id).apply();
        }
        return id;
    }
    /** Its API key, if it was set up with one (DVR_API_KEY). */
    public String dvrKey() { return sp.getString("dvrKey", ""); }
    public void setDvrKey(String v) { sp.edit().putString("dvrKey", v == null ? "" : v.trim()).apply(); DvrAddress.reset(); }
    public String plexUserToken() { return sp.getString("plexUserToken", ""); }
    public void setPlexUserToken(String v) { sp.edit().putString("plexUserToken", v == null ? "" : v.trim()).apply(); }
    /** Rows from Plex Discover (trending movies and shows, your Plex Watchlist) on the home screen. */
    public boolean plexDiscoverRows() { return sp.getBoolean("plexDiscoverRows", true); }
    public void setPlexDiscoverRows(boolean v) { sp.edit().putBoolean("plexDiscoverRows", v).apply(); }
    /** Prime Video, Disney+, Netflix and Hulu in Continue Watching (also needs Android's permission). */
    public boolean streamingContinue() { return sp.getBoolean("streamingContinue", true); }
    public void setStreamingContinue(boolean v) { sp.edit().putBoolean("streamingContinue", v).apply(); }
    // Built-in by default: the Plex app ignores "play this" links and just opens to its home screen.
    public String plexPlayer() { return sp.getString("plexPlayer", PLEX_BUILTIN); }
    public void setPlexPlayer(String v) { sp.edit().putString("plexPlayer", v).apply(); }

    // ---- Jellyfin / Emby (kind = JellyfinClient.JELLYFIN or EMBY) ----
    public String mediaUrl(String kind) { return sp.getString(kind + "Url", ""); }
    public String mediaToken(String kind) { return sp.getString(kind + "Token", ""); }
    public String mediaUserId(String kind) { return sp.getString(kind + "UserId", ""); }
    public String mediaUserName(String kind) { return sp.getString(kind + "UserName", ""); }
    public boolean mediaConnected(String kind) { return !mediaUrl(kind).isEmpty() && !mediaToken(kind).isEmpty(); }
    public void setMediaUrl(String kind, String v) {
        String u = v == null ? "" : v.trim();
        if (!u.isEmpty() && !u.matches("(?i)^https?://.*")) u = "http://" + u;
        // A new server: sign in again.
        if (!u.equals(mediaUrl(kind))) setMediaLogin(kind, "", "", "");
        sp.edit().putString(kind + "Url", u).apply();
    }
    public void setMediaLogin(String kind, String token, String userId, String userName) {
        sp.edit().putString(kind + "Token", token).putString(kind + "UserId", userId)
                .putString(kind + "UserName", userName).apply();
    }

    /** Stable per-install ID Plex uses to recognise this device. */
    public String clientId() {
        String id = sp.getString("clientId", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            sp.edit().putString("clientId", id).apply();
        }
        return id;
    }

    // ---- Streaming row ----
    /** Apps shown in the Streaming row, in order. Defaults to YouTube, Prime Video, Disney+, Plex. */
    public static final String[] DEFAULT_PINS = {
            "com.google.android.youtube.tv",
            "com.teamsmart.videomanager.tv",      // SmartTube, if you use it
            "com.amazon.amazonvideo.livingroom",  // Prime Video (Android TV)
            "com.disney.disneyplus",
            "com.plexapp.android",
    };

    public java.util.List<String> pinnedApps() {
        String s = sp.getString("pins", null);
        java.util.List<String> out = new java.util.ArrayList<>();
        if (s == null) { java.util.Collections.addAll(out, DEFAULT_PINS); return out; }
        for (String p : s.split(",")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    public void setPinnedApps(java.util.List<String> pkgs) {
        sp.edit().putString("pins", android.text.TextUtils.join(",", pkgs)).apply();
    }

    /** Pin or unpin; returns true if now pinned. */
    public boolean togglePin(String pkg) {
        java.util.List<String> l = pinnedApps();
        boolean pinned;
        if (l.remove(pkg)) pinned = false; else { l.add(pkg); pinned = true; }
        setPinnedApps(l);
        return pinned;
    }

    /** GitHub token for checking a private repo's Releases (read-only). Empty = none. */

    public String githubToken() { return sp.getString("githubToken", ""); }
    public void setGithubToken(String v) { sp.edit().putString("githubToken", v == null ? "" : v.trim()).apply(); }

    /** Phone remote (RemoteServer): on or off, and the key in its address, made the first time it's needed. */
    public boolean phoneRemote() { return sp.getBoolean("phoneRemote", false); }
    public void setPhoneRemote(boolean v) { sp.edit().putBoolean("phoneRemote", v).apply(); }
    public synchronized String remoteKey() {
        String k = sp.getString("remoteKey", "");
        if (k.isEmpty()) { newRemoteKey(); k = sp.getString("remoteKey", ""); }
        return k;
    }
    public void newRemoteKey() { sp.edit().putString("remoteKey", PhoneSetupServer.newKey()).apply(); }

    /** Optional PIN that guards the launcher's own Settings screen. Empty = no PIN. */
    public String pin() { return sp.getString("pin", ""); }
    public void setPin(String v) { sp.edit().putString("pin", v == null ? "" : v).apply(); }
}
