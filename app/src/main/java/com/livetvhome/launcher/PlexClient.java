package com.livetvhome.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Plex Media Server + plex.tv calls.
 *
 *  - Sign-in: plex.tv "link" PIN (you type a 4-letter code at plex.tv/link on your phone),
 *    so you never type a token with the TV remote.
 *  - Server: picked from your plex.tv resources, using its LAN address.
 *  - Rows: Continue Watching (/library/onDeck) and Recently Added Movies.
 */
public final class PlexClient {
    public static final String PRODUCT = "Live TV Home";

    public static final class Item {
        /** Which server: "plex", or JellyfinClient.JELLYFIN / EMBY (ratingKey is then the item id). */
        public String source = "plex";
        public String mediaSourceId;   // Jellyfin / Emby: which version of the file
        public String ratingKey = "";
        public String title = "";
        public String subtitle = "";   // year, or "S2 · E5 · Show name"
        public String posterUrl;       // already sized + tokenized
        public String artUrl;          // wide background art, for the home-screen backdrop
        public String partKey;         // /library/parts/123/456/file.mkv — direct play
        public long viewOffsetMs;
        public long durationMs;
        // Plex Discover (source "discover" = a title that isn't on your server)
        public String summary = "";
        public String rating = "";      // e.g. "8.1"
        public String discoverKey = ""; // the title's id in Plex Discover (for the Watchlist)
        public boolean onWatchlist;
        /** DVR recordings: commercial breaks as start, end pairs (seconds into the file). */
        public double[] commercials;
        /** DVR recordings: the video's frame rate as the DVR read it (0 = not known). */
        public float frameRate;
        /** From a server shared with you (not the one linked in Settings): where it plays from. */
        public String serverBase, serverToken, machineId;
        /** When it was last watched (Unix seconds), to order Continue Watching across servers. */
        public long lastViewedAt;
        /** From a streaming app's Watch Next entry (WatchNextStore): the app, and its link to the title. */
        public String appPackage, intentUri;

        public float progress() {
            return durationMs > 0 ? Math.min(1f, viewOffsetMs / (float) durationMs) : 0f;
        }
    }

    /** A titled row of posters (Plex Discover: "Trending Movies", "Your Plex Watchlist"…). */
    public static final class Row {
        public String title = "";
        public final List<Item> items = new ArrayList<>();
    }

    public static final class Library {
        public final List<Item> continueWatching = new ArrayList<>();
        public final List<Item> recentMovies = new ArrayList<>();
        /** Plex Discover rows, filled in after the server's own rows. */
        public volatile List<Row> discover = java.util.Collections.emptyList();
        /** Live TV Home DVR recordings (empty unless a DVR is linked). */
        public final List<Item> dvrRecordings = new ArrayList<>();
        public String machineId = "";
        public String serverName = "";
    }

    public static final class Pin { public long id; public String code; }

    private final String clientId;

    public PlexClient(String clientId) { this.clientId = clientId; }

    // ---- sign-in ---------------------------------------------------------------------------

    public Pin createPin() throws Exception {
        JSONObject o = new JSONObject(request("POST", "https://plex.tv/api/v2/pins?strong=false", null));
        Pin p = new Pin();
        p.id = o.getLong("id");
        p.code = o.getString("code");
        return p;
    }

    /** Returns the auth token once the code has been entered at plex.tv/link, else null. */
    public String checkPin(long id) throws Exception {
        JSONObject o = new JSONObject(request("GET", "https://plex.tv/api/v2/pins/" + id, null));
        String t = o.optString("authToken", "");
        return (t.isEmpty() || "null".equals(t)) ? null : t;
    }

    /**
     * Finds a Plex server this account can use and returns {baseUrl, serverToken, serverName}.
     *
     * Every connection plex.tv lists is tried until one actually answers: your own servers before ones
     * shared with you, the home network before the internet, and the secure plex.direct address before
     * plain http (a server set to "Secure connections: Required" refuses http; one in Docker often
     * advertises an inside address the TV can't reach). Plex's relay is never used.
     */
    public String[] findServer(String userToken) throws Exception {
        JSONArray res = new JSONArray(request("GET",
                "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=0&includeIPv6=0", userToken));
        List<String[]> cands = new ArrayList<>(); // {rank, url, token, name}
        int servers = 0;
        for (int i = 0; i < res.length(); i++) {
            JSONObject r = res.getJSONObject(i);
            if (!r.optString("provides", "").contains("server")) continue;
            servers++;
            String token = r.optString("accessToken", userToken);
            String name = r.optString("name", "Plex");
            boolean owned = r.optBoolean("owned", false);
            JSONArray conns = r.optJSONArray("connections");
            if (conns == null) continue;
            for (int j = 0; j < conns.length(); j++) {
                JSONObject c = conns.getJSONObject(j);
                if (c.optBoolean("relay", false)) continue;
                boolean local = c.optBoolean("local", false);
                int rank = (owned ? 0 : 4) + (local ? 0 : 2);
                String uri = c.optString("uri", "");
                if (!uri.isEmpty()) cands.add(new String[]{String.valueOf(rank), strip(uri), token, name});
                String addr = c.optString("address", "");
                if (!addr.isEmpty()) cands.add(new String[]{String.valueOf(rank + 1), "http://" + addr + ":" + c.optInt("port", 32400), token, name});
            }
        }
        cands.sort((a, b) -> Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0])));
        java.util.Set<String> tried = new java.util.HashSet<>();
        for (String[] c : cands) {
            if (!tried.add(c[1])) continue;
            if (answers(c[1], c[2])) {
                AppLog.i("Plex", "Using server \"" + c[3] + "\" at " + c[1] + " (tried " + tried.size() + " of " + cands.size() + " addresses)");
                return new String[]{c[1], c[2], c[3]};
            }
        }
        if (servers == 0) throw new Exception("This Plex account has no servers (sign in as the account that owns or shares the server)");
        throw new Exception("Found " + servers + (servers == 1 ? " Plex server" : " Plex servers")
                + " but couldn't reach " + (servers == 1 ? "it" : "any of them") + " from this device");
    }

    /**
     * The other Plex servers this account can use (shared with you, or more of your own), each at the
     * first address that answers: {baseUrl, token, name, machineId}. Skips the server already linked.
     */
    public List<String[]> otherServers(String userToken, String skipMachineId) throws Exception {
        JSONArray res = new JSONArray(request("GET",
                "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=0", userToken));
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < res.length() && out.size() < 8; i++) {
            JSONObject r = res.getJSONObject(i);
            if (!r.optString("provides", "").contains("server")) continue;
            String machine = r.optString("clientIdentifier", "");
            if (machine.isEmpty() || machine.equals(skipMachineId)) continue;
            String token = r.optString("accessToken", userToken), name = r.optString("name", "Plex");
            JSONArray conns = r.optJSONArray("connections");
            if (conns == null) continue;
            List<String[]> cands = new ArrayList<>(); // {rank, url}
            for (int j = 0; j < conns.length(); j++) {
                JSONObject c = conns.getJSONObject(j);
                // Friends' servers are often reachable only through Plex's relay: last resort (it's slow
                // for video, but Continue Watching shows, and the Plex app plays it its own way).
                int rank = c.optBoolean("relay", false) ? 8 : c.optBoolean("local", false) ? 0 : 2;
                String uri = c.optString("uri", "");
                if (!uri.isEmpty()) cands.add(new String[]{String.valueOf(rank), strip(uri)});
                String addr = c.optString("address", "");
                if (!addr.isEmpty()) cands.add(new String[]{String.valueOf(rank + 1), "http://" + addr + ":" + c.optInt("port", 32400)});
            }
            cands.sort((a, b) -> Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0])));
            boolean found = false;
            for (String[] c : cands) {
                if (answers(c[1], token)) { out.add(new String[]{c[1], token, name, machine}); found = true; break; }
            }
            if (!found) AppLog.w("Plex", "Server \"" + name + "\" didn't answer at any of its addresses");
        }
        return out;
    }

    /** A server's Continue Watching, each item marked with where it plays from. */
    public List<Item> onDeck(String base, String token, String machineId, String serverName) throws Exception {
        base = strip(base);
        List<Item> out = new ArrayList<>();
        JSONArray deck = mc(request("GET", base + "/library/onDeck?X-Plex-Container-Size=20", token)).optJSONArray("Metadata");
        if (deck != null) for (int i = 0; i < deck.length(); i++) {
            Item it = item(deck.getJSONObject(i), base, token);
            it.serverBase = base;
            it.serverToken = token;
            it.machineId = machineId;
            it.subtitle = it.subtitle.isEmpty() ? serverName : it.subtitle + " · " + serverName;
            out.add(it);
        }
        return out;
    }

    /** True if the server answers at this address within a few seconds. */
    private boolean answers(String base, String token) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(strip(base) + "/identity").openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("X-Plex-Client-Identifier", clientId);
            c.setRequestProperty("X-Plex-Product", PRODUCT);
            c.setRequestProperty("X-Plex-Token", token);
            int code = c.getResponseCode();
            c.disconnect();
            return code == 200;
        } catch (Exception e) {
            return false;
        }
    }

    // ---- library ---------------------------------------------------------------------------

    public Library load(String base, String token) throws Exception {
        base = strip(base);
        Library lib = new Library();
        JSONObject id = mc(request("GET", base + "/identity", token));
        lib.machineId = id.optString("machineIdentifier", "");

        JSONObject root = mc(request("GET", base + "/", token));
        lib.serverName = root.optString("friendlyName", "Plex");

        JSONArray deck = mc(request("GET", base + "/library/onDeck?X-Plex-Container-Size=20", token))
                .optJSONArray("Metadata");
        if (deck != null) for (int i = 0; i < deck.length(); i++) {
            lib.continueWatching.add(item(deck.getJSONObject(i), base, token));
        }

        JSONArray sections = mc(request("GET", base + "/library/sections", token)).optJSONArray("Directory");
        if (sections != null) for (int s = 0; s < sections.length(); s++) {
            JSONObject sec = sections.getJSONObject(s);
            if (!"movie".equals(sec.optString("type"))) continue;
            JSONArray rec = mc(request("GET", base + "/library/sections/" + sec.optString("key")
                    + "/recentlyAdded?X-Plex-Container-Size=20", token)).optJSONArray("Metadata");
            if (rec == null) continue;
            for (int i = 0; i < rec.length() && lib.recentMovies.size() < 30; i++) {
                lib.recentMovies.add(item(rec.getJSONObject(i), base, token));
            }
        }
        return lib;
    }

    private Item item(JSONObject m, String base, String token) throws Exception {
        Item it = new Item();
        it.ratingKey = m.optString("ratingKey");
        boolean episode = "episode".equals(m.optString("type"));
        if (episode) {
            it.title = m.optString("grandparentTitle", m.optString("title"));
            it.subtitle = "S" + m.optInt("parentIndex") + " · E" + m.optInt("index") + " · " + m.optString("title");
        } else {
            it.title = m.optString("title");
            it.subtitle = m.has("year") ? String.valueOf(m.optInt("year")) : "";
        }
        it.summary = m.optString("summary", "");
        it.viewOffsetMs = m.optLong("viewOffset", 0);
        it.lastViewedAt = m.optLong("lastViewedAt", 0);
        it.durationMs = m.optLong("duration", 0);
        String thumb = episode ? m.optString("grandparentThumb", m.optString("thumb", "")) : m.optString("thumb", "");
        if (!thumb.isEmpty()) {
            it.posterUrl = base + "/photo/:/transcode?width=240&height=360&minSize=1&upscale=1&url="
                    + URLEncoder.encode(thumb, "UTF-8") + "&X-Plex-Token=" + URLEncoder.encode(token, "UTF-8");
        }
        String art = episode ? m.optString("grandparentArt", m.optString("art", "")) : m.optString("art", "");
        if (!art.isEmpty()) {
            it.artUrl = base + "/photo/:/transcode?width=1920&height=1080&minSize=1&upscale=1&url="
                    + URLEncoder.encode(art, "UTF-8") + "&X-Plex-Token=" + URLEncoder.encode(token, "UTF-8");
        }
        JSONArray media = m.optJSONArray("Media");
        if (media != null && media.length() > 0) {
            JSONArray parts = media.getJSONObject(0).optJSONArray("Part");
            if (parts != null && parts.length() > 0) it.partKey = parts.getJSONObject(0).optString("key", null);
        }
        return it;
    }

    // ---- Plex Discover (trending, Watchlist) -------------------------------------------------

    /** Plex's online catalog: the Discover rows and the Watchlist in the Plex apps. Not a documented API. */
    static final String DISCOVER = "https://discover.provider.plex.tv";

    /**
     * Trending rows and the Watchlist from Plex Discover, signed in as the plex.tv user. Each title that's
     * on the server (base / serverToken) becomes the server's own item, so it plays straight away; the
     * rest come back with source "discover" (a details card).
     */
    public List<Row> discoverRows(String userToken, String base, String serverToken) {
        List<Row> out = new ArrayList<>();
        java.util.Map<String, Item> matched = new java.util.HashMap<>();
        java.util.Set<String> watchKeys = new java.util.HashSet<>();
        Row watch = null;
        try {
            JSONArray md = mc(request("GET", DISCOVER + "/library/sections/watchlist/all?includeCollections=1"
                    + "&includeExternalMedia=1&X-Plex-Container-Start=0&X-Plex-Container-Size=40", userToken))
                    .optJSONArray("Metadata");
            watch = discoverRow("Your Plex Watchlist", md, base, serverToken, matched);
            for (Item it : watch.items) {
                it.onWatchlist = true;
                if (!it.discoverKey.isEmpty()) watchKeys.add(it.discoverKey);
            }
            AppLog.i("Plex", "Discover: Watchlist has " + watch.items.size() + " titles");
        } catch (Exception e) {
            AppLog.w("Plex", "Discover: couldn't read the Watchlist (" + e.getMessage() + ")");
        }
        try {
            JSONArray hubs = mc(request("GET", DISCOVER + "/hubs/sections/home?includeMeta=1&count=20", userToken))
                    .optJSONArray("Hub");
            StringBuilder names = new StringBuilder();
            List<JSONObject> picked = new ArrayList<>(), fallback = new ArrayList<>();
            for (int i = 0; hubs != null && i < hubs.length(); i++) {
                JSONObject h = hubs.getJSONObject(i);
                String t = h.optString("title", "");
                names.append(i == 0 ? "" : ", ").append('"').append(t).append('"');
                String low = t.toLowerCase(java.util.Locale.US);
                if (!low.contains("trending") && !low.contains("popular")) continue;
                // "Trending on Netflix" and the like are per streaming service; Plex's own come first.
                boolean service = low.contains(" on ") && !low.contains("on plex");
                (service ? fallback : picked).add(h);
            }
            AppLog.i("Plex", "Discover hubs: " + (names.length() == 0 ? "none" : names));
            if (picked.isEmpty()) picked = fallback;
            for (JSONObject h : picked) {
                if (out.size() >= 2) break;
                JSONArray md = h.optJSONArray("Metadata");
                String key = h.optString("key", "");
                if ((md == null || md.length() < 10) && key.startsWith("/")) {
                    try {
                        md = mc(request("GET", DISCOVER + key + (key.contains("?") ? "&" : "?") + "count=30", userToken))
                                .optJSONArray("Metadata");
                    } catch (Exception e) {
                        AppLog.w("Plex", "Discover: couldn't open \"" + h.optString("title") + "\" (" + e.getMessage() + ")");
                    }
                }
                Row r = discoverRow(h.optString("title", "Trending"), md, base, serverToken, matched);
                for (Item it : r.items) if (watchKeys.contains(it.discoverKey)) it.onWatchlist = true;
                if (r.items.size() >= 3) out.add(r);
                AppLog.i("Plex", "Discover: \"" + r.title + "\" · " + r.items.size() + " titles");
            }
        } catch (Exception e) {
            AppLog.w("Plex", "Discover: couldn't read the trending rows (" + e.getMessage() + ")");
        }
        if (watch != null && !watch.items.isEmpty()) out.add(watch);
        int own = 0;
        for (Item it : matched.values()) if (it != null) own++;
        AppLog.i("Plex", "Discover: " + out.size() + " rows · " + own + " of " + matched.size() + " titles are on your server");
        return out;
    }

    private Row discoverRow(String title, JSONArray md, String base, String serverToken, java.util.Map<String, Item> matched) throws Exception {
        Row r = new Row();
        r.title = title;
        for (int i = 0; md != null && i < md.length() && r.items.size() < 30; i++) {
            JSONObject m = md.getJSONObject(i);
            String type = m.optString("type", "");
            if (!"movie".equals(type) && !"show".equals(type)) continue;
            String guid = m.optString("guid", "");
            Item own = null;
            if (!guid.isEmpty() && base != null && !base.isEmpty()) {
                if (matched.containsKey(guid)) own = matched.get(guid);
                else {
                    own = onServer(base, serverToken, guid);
                    matched.put(guid, own);
                }
            }
            Item it;
            if (own != null) {
                it = copy(own);
                it.subtitle = (it.subtitle.isEmpty() ? "" : it.subtitle + " · ") + "In your library";
            } else {
                it = new Item();
                it.source = "discover";
                it.title = m.optString("title", "");
                String year = m.has("year") ? String.valueOf(m.optInt("year")) : "";
                it.subtitle = year + (year.isEmpty() ? "" : " · ") + ("show".equals(type) ? "TV show" : "Movie");
                String thumb = m.optString("thumb", "");
                if (thumb.startsWith("https://") || thumb.startsWith("http://")) it.posterUrl = thumb;
                String art = m.optString("art", "");
                if (art.startsWith("https://") || art.startsWith("http://")) it.artUrl = art;
            }
            it.discoverKey = m.optString("ratingKey", "");
            it.summary = m.optString("summary", it.summary);
            double score = m.optDouble("audienceRating", m.optDouble("rating", 0));
            if (score > 0) it.rating = String.format(java.util.Locale.US, "%.1f", score);
            if (!it.title.isEmpty()) r.items.add(it);
        }
        return r;
    }

    /** The server's own copy of a title, by its Plex id (plex://movie/…), or null when it isn't there. */
    private Item onServer(String base, String token, String guid) {
        try {
            base = strip(base);
            JSONArray md = mc(request("GET", base + "/library/all?guid=" + URLEncoder.encode(guid, "UTF-8"), token))
                    .optJSONArray("Metadata");
            if (md == null || md.length() == 0) return null;
            return item(md.getJSONObject(0), base, token);
        } catch (Exception e) {
            return null;
        }
    }

    private static Item copy(Item a) {
        Item b = new Item();
        b.source = a.source; b.mediaSourceId = a.mediaSourceId; b.ratingKey = a.ratingKey; b.title = a.title;
        b.subtitle = a.subtitle; b.posterUrl = a.posterUrl; b.artUrl = a.artUrl; b.partKey = a.partKey;
        b.viewOffsetMs = a.viewOffsetMs; b.durationMs = a.durationMs; b.summary = a.summary;
        return b;
    }

    /** Add a Discover title to (or take it off) the plex.tv user's Watchlist. */
    public void setOnWatchlist(String userToken, String discoverKey, boolean on) throws Exception {
        request("PUT", DISCOVER + "/actions/" + (on ? "addToWatchlist" : "removeFromWatchlist")
                + "?ratingKey=" + URLEncoder.encode(discoverKey, "UTF-8"), userToken);
    }

    // ---- progress reporting (built-in player) ----------------------------------------------

    /** Tells Plex where you are, so Continue Watching stays right. state: playing|paused|stopped. */
    public void timeline(String base, String token, String ratingKey, String state, long timeMs, long durationMs) {
        try {
            request("GET", strip(base) + "/:/timeline?ratingKey=" + ratingKey
                    + "&key=%2Flibrary%2Fmetadata%2F" + ratingKey
                    + "&state=" + state + "&time=" + timeMs + "&duration=" + durationMs, token);
        } catch (Exception ignored) { }
    }

    /** Marks the item watched. */
    public void scrobble(String base, String token, String ratingKey) {
        try {
            request("GET", strip(base) + "/:/scrobble?identifier=com.plexapp.plugins.library&key=" + ratingKey, token);
        } catch (Exception ignored) { }
    }

    // ---- http ------------------------------------------------------------------------------

    /** A subtitle file stored next to a movie on the Plex server (e.g. Movie.en.srt). */
    public static final class SubFile {
        public String url, mime, language, label;
    }

    /** The external subtitle files Plex knows for an item (embedded tracks play from the file itself). */
    /** The video's frame rate from the last subtitleFiles() lookup (0 = not known). */
    public volatile float lastFrameRate;
    /** Its Dolby Vision profile (0 = not Dolby Vision / not known). */
    public volatile int lastDvProfile;
    /** Its size, codec ("hevc", "h264", ...) and whether it's HDR / Dolby Vision (0 / "" = not known). */
    public volatile int lastWidth, lastHeight;
    public volatile String lastCodec = "";
    public volatile boolean lastHdr;

    /**
     * Plex's converted (transcoded) version, as HLS: the video re-encoded to fit maxW x maxH, and tone-mapped
     * from HDR to SDR when the server can (Plex Pass + "Enable HDR tone mapping"). Starts at the beginning;
     * the player seeks within it.
     */
    public String transcodeUrl(String base, String token, String ratingKey, int maxW, int maxH, String session) throws Exception {
        return strip(base) + "/video/:/transcode/universal/start.m3u8?path="
                + URLEncoder.encode("/library/metadata/" + ratingKey, "UTF-8")
                + "&mediaIndex=0&partIndex=0&protocol=hls&fastSeek=1&directPlay=0&directStream=0&directStreamAudio=1"
                + "&videoQuality=100&maxVideoBitrate=40000&videoResolution=" + maxW + "x" + maxH
                + "&subtitles=none&session=" + URLEncoder.encode(session, "UTF-8")
                + "&X-Plex-Session-Identifier=" + URLEncoder.encode(session, "UTF-8")
                + "&X-Plex-Client-Identifier=" + URLEncoder.encode(clientId, "UTF-8")
                + "&X-Plex-Product=" + URLEncoder.encode(PRODUCT, "UTF-8")
                + "&X-Plex-Platform=Android&X-Plex-Device=" + URLEncoder.encode(android.os.Build.MODEL, "UTF-8")
                + "&X-Plex-Token=" + URLEncoder.encode(token, "UTF-8");
    }

    /** Tell Plex to stop converting (it would also time out on its own). */
    public void stopTranscode(String base, String token, String session) {
        try {
            request("GET", strip(base) + "/video/:/transcode/universal/stop?session=" + URLEncoder.encode(session, "UTF-8"), token);
        } catch (Exception ignored) { }
    }

    public List<SubFile> subtitleFiles(String base, String token, String ratingKey) throws Exception {
        lastFrameRate = 0;
        lastDvProfile = 0;
        lastWidth = lastHeight = 0;
        lastCodec = "";
        lastHdr = false;
        List<SubFile> out = new ArrayList<>();
        JSONArray md = mc(request("GET", strip(base) + "/library/metadata/" + ratingKey, token)).optJSONArray("Metadata");
        if (md == null || md.length() == 0) return out;
        JSONArray media = md.getJSONObject(0).optJSONArray("Media");
        if (media == null || media.length() == 0) return out;
        JSONArray parts = media.getJSONObject(0).optJSONArray("Part");
        if (parts == null || parts.length() == 0) return out;
        JSONArray streams = parts.getJSONObject(0).optJSONArray("Stream");
        for (int i = 0; streams != null && i < streams.length(); i++) {
            JSONObject st = streams.getJSONObject(i);
            if (st.optInt("streamType") == 1 && lastFrameRate == 0) {
                lastFrameRate = (float) st.optDouble("frameRate", 0);
                lastDvProfile = st.optInt("DOVIProfile", 0);
                lastWidth = st.optInt("width", 0);
                lastHeight = st.optInt("height", 0);
                lastCodec = st.optString("codec", "").toLowerCase(java.util.Locale.US);
                String trc = st.optString("colorTrc", "");
                lastHdr = st.optBoolean("DOVIPresent", false) || "smpte2084".equals(trc) || "arib-std-b67".equals(trc);
            }
            String key = st.optString("key", "");
            if (st.optInt("streamType") != 3 || key.isEmpty()) continue; // 3 = subtitles; a key = separate file
            String codec = st.optString("codec", "").toLowerCase(java.util.Locale.US);
            String mime = codec.equals("srt") || codec.equals("subrip") ? "application/x-subrip"
                    : codec.equals("ass") || codec.equals("ssa") ? "text/x-ssa"
                    : codec.equals("vtt") || codec.equals("webvtt") ? "text/vtt" : null;
            if (mime == null) continue; // picture-based files can't be sideloaded
            SubFile f = new SubFile();
            f.url = strip(base) + key + (key.contains("?") ? "&" : "?") + "X-Plex-Token=" + URLEncoder.encode(token, "UTF-8");
            f.mime = mime;
            f.language = st.optString("languageCode", st.optString("language", ""));
            f.label = st.optString("displayTitle", f.language);
            out.add(f);
        }
        return out;
    }

    private static JSONObject mc(String body) throws Exception {
        return new JSONObject(body).getJSONObject("MediaContainer");
    }

    private String request(String method, String url, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("X-Plex-Product", PRODUCT);
        c.setRequestProperty("X-Plex-Version", "1.0");
        c.setRequestProperty("X-Plex-Client-Identifier", clientId);
        c.setRequestProperty("X-Plex-Device", "NVIDIA SHIELD");
        c.setRequestProperty("X-Plex-Platform", "Android");
        if (token != null) c.setRequestProperty("X-Plex-Token", token);
        try {
            if ("POST".equals(method) || "PUT".equals(method)) {
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) { o.write(new byte[0]); }
            }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new SourceError("Plex HTTP " + code, code);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    static String strip(String s) {
        s = s.trim();
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
