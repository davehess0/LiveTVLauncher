package com.livetvhome.launcher;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Live TV Home DVR (github.com/davehess0/LiveTVHomeDVR), a server on the home network that owns the
 * tuners, records, and serves live TV. Only used once one is linked in Settings: with no DVR, nothing
 * here runs.
 */
public final class DvrClient {
    public static final int PORT = 8866;
    private static final String NAME = "Live TV Home DVR";

    private final String base, key;

    public DvrClient(String base, String key) {
        this.base = strip(base);
        this.key = key == null ? "" : key.trim();
    }

    static String strip(String s) {
        s = s == null ? "" : s.trim();
        if (!s.isEmpty() && !s.matches("(?i)^https?://.*")) s = "http://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        // An http:// address without a port is the DVR's own port. An https:// one is a reverse
        // proxy's (port 443), the address for away from home.
        if (!s.isEmpty() && !s.regionMatches(true, 0, "https:", 0, 6) && Uri.parse(s).getPort() < 0) s = s + ":" + PORT;
        return s;
    }

    public String base() { return base; }

    /**
     * For a link a player opens itself (it can't send a header): "?t=…", a signature for that path
     * alone that expires in a week, from a DVR that takes them; "?key=…" from an older one.
     */
    private String auth(String path) {
        if (key.isEmpty()) return "";
        if (!DvrAddress.signed(base)) return "?key=" + Uri.encode(key);
        return "?t=" + Uri.encode(sign(key, path, System.currentTimeMillis() / 1000L + 7 * 24 * 3600));
    }

    /** The DVR's signed link (remote.go signPath): expiry, and an HMAC-SHA256 of path and expiry under the key. */
    static String sign(String key, String path, long exp) {
        try {
            javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256");
            m.init(new javax.crypto.spec.SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
            byte[] h = m.doFinal((path + "\n" + exp).getBytes("UTF-8"));
            byte[] cut = java.util.Arrays.copyOf(h, 18);
            return exp + "." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(cut);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Where a channel plays. HLS channels (most IPTV): the provider's playlist through the DVR, so
     * the player streams it as HLS, as it does a playlist it reads itself (away from home too: the
     * video then comes from the provider, not the home's upload). Others: the DVR's continuous
     * stream, or away from home a small one (720p H.264) made for the trip.
     */
    String liveUrl(String id, boolean hls) {
        if (hls) {
            String path = "/live/" + id + ".m3u8";
            return base + "/live/" + Uri.encode(id) + ".m3u8" + auth(path);
        }
        if (DvrAddress.small(base)) {
            String path = "/small/live/" + id + ".m3u8";
            String a = auth(path);
            return base + "/small/live/" + Uri.encode(id) + ".m3u8" + (a.isEmpty() ? "?" : a + "&") + "c=" + Uri.encode(DvrAddress.device);
        }
        return base + "/live/" + Uri.encode(id) + auth("/live/" + id);
    }

    // ---- live TV ----

    /** The server's channels with a day of guide; each plays through the server (/live/…). */
    public List<Channel> channels() throws Exception {
        long now = System.currentTimeMillis() / 1000L;
        JSONArray rows = new JSONArray(request("GET", "/api/guide?start=" + (now - 3600) + "&hours=25", null));
        List<Channel> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i), c = row.getJSONObject("channel");
            Channel ch = new Channel();
            ch.dvr = true;
            ch.dvrId = c.getString("id");
            // The DVR's IPTV channels count as IPTV here too: always shown (also with "Favorites only",
            // which is about HDHomeRun favorites), starrable, listed after the antenna channels.
            ch.iptv = ch.dvrId.startsWith("m3u-");
            ch.number = c.optString("number");
            ch.name = c.optString("name");
            ch.hd = c.optBoolean("hd");
            ch.favorite = c.optBoolean("favorite");
            ch.group = c.optString("group", "");
            String logo = c.optString("logo", "");
            ch.logoUrl = logo.isEmpty() ? null : logo;
            // HLS channels (most IPTV): the provider's playlist through the DVR, so the player streams it
            // as HLS, the same way it does a playlist it reads itself. Others: the DVR's continuous stream.
            ch.streamUrl = liveUrl(ch.dvrId, c.optBoolean("hls"));
            JSONArray airs = row.optJSONArray("airings");
            for (int j = 0; airs != null && j < airs.length(); j++) {
                JSONObject a = airs.getJSONObject(j);
                Channel.Airing ai = new Channel.Airing();
                ai.start = a.getLong("start");
                ai.end = a.getLong("end");
                ai.title = a.optString("title");
                ai.episodeTitle = a.optString("episodeTitle", "");
                ai.episodeNumber = a.optString("episode", "");
                ai.synopsis = a.optString("synopsis", "");
                ai.movie = a.optBoolean("movie");
                ai.seriesId = a.optString("seriesId", "");
                String img = a.optString("image", "");
                ai.imageUrl = img.isEmpty() ? null : img;
                ch.airings.add(ai);
            }
            out.add(ch);
        }
        return out;
    }

    // ---- scores ----

    /**
     * Scores of the games in the guide that have started: channel id + "@" + start → "DAL 17 · SEA 21 · 4:12 - 3rd".
     * The DVR leaves out games it's recording, so a recording isn't spoiled.
     */
    public java.util.Map<String, String> scores() throws Exception {
        JSONArray arr = new JSONArray(request("GET", "/api/scores", null));
        java.util.Map<String, String> out = new java.util.HashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i), sc = o.optJSONObject("score");
            if (sc == null) continue;
            StringBuilder line = new StringBuilder();
            JSONArray teams = sc.optJSONArray("teams");
            for (int j = 0; teams != null && j < teams.length(); j++) {
                JSONObject t = teams.getJSONObject(j);
                String name = t.optString("abbr", "");
                if (name.isEmpty()) name = t.optString("name", "");
                if (line.length() > 0) line.append("  ·  ");
                line.append(name).append(' ').append(t.optString("score", ""));
            }
            String detail = sc.optString("detail", "");
            if (!detail.isEmpty()) line.append("  ·  ").append(detail);
            out.put(o.optString("channelId") + "@" + o.optLong("start"), line.toString());
        }
        return out;
    }

    // ---- recordings ----

    public static final class Recording {
        public String id = "", channelId = "", channelNumber = "", channelName = "", title = "", episode = "",
                episodeTitle = "", synopsis = "", image = "", status = "", ruleId = "", error = "";
        public long start, end, position, bytes;
        public int padBefore, padAfter;
        public boolean watched;
        /** Commercial breaks the DVR found: start, end, start, end… (seconds into the file). */
        public double[] commercials;
        /**
         * Scheduled, but won't get a tuner: the recordings holding them ("" = no conflict), how many
         * the source has, and a later airing of the same episode that would fit (altStart 0 = none).
         */
        public String conflictWith = "", altChannelNumber = "", alsoChannelNumber = "";
        public int conflictTuners;
        public long altStart;
        /** The same episode is already set to record at this other time (0 = not). */
        public long alsoStart;

        /** The file's length in seconds, when the DVR knows it differs (commercials cut out); 0 otherwise. */
        public double duration;
        /** The video's frame rate as the DVR read it from the file (0 = not known yet). */
        public double frameRate;

        /** The length of the file: the show plus the padding recorded before and after it (or less, cut). */
        public long lengthSec() { return duration > 0 ? Math.round(duration) : (end + padAfter) - (start - padBefore); }
    }

    public List<Recording> recordings() throws Exception {
        JSONArray a = new JSONArray(request("GET", "/api/recordings", null));
        List<Recording> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Recording r = new Recording();
            r.id = o.optString("id");
            r.channelId = o.optString("channelId");
            r.channelNumber = o.optString("channelNumber");
            r.channelName = o.optString("channelName");
            r.title = o.optString("title");
            r.episode = o.optString("episode", "");
            r.episodeTitle = o.optString("episodeTitle", "");
            r.synopsis = o.optString("synopsis", "");
            r.image = o.optString("image", "");
            r.status = o.optString("status");
            r.ruleId = o.optString("ruleId", "");
            r.error = o.optString("error", "");
            r.start = o.optLong("start");
            r.end = o.optLong("end");
            r.padBefore = o.optInt("padBefore");
            r.padAfter = o.optInt("padAfter");
            r.position = o.optLong("position");
            r.bytes = o.optLong("bytes");
            r.watched = o.optBoolean("watched");
            r.duration = o.optDouble("duration", 0);
            r.frameRate = o.optDouble("frameRate", 0);
            JSONArray cs = o.optJSONArray("commercials");
            if (cs != null && cs.length() > 0) {
                r.commercials = new double[cs.length() * 2];
                for (int k = 0; k < cs.length(); k++) {
                    r.commercials[2 * k] = cs.getJSONArray(k).getDouble(0);
                    r.commercials[2 * k + 1] = cs.getJSONArray(k).getDouble(1);
                }
            }
            JSONObject c = o.optJSONObject("conflict");
            if (c != null) {
                JSONArray with = c.optJSONArray("with");
                StringBuilder b = new StringBuilder();
                for (int k = 0; with != null && k < with.length(); k++) {
                    if (b.length() > 0) b.append(", ");
                    b.append(with.optString(k));
                }
                r.conflictWith = b.length() > 0 ? b.toString() : "other recordings";
                r.conflictTuners = c.optInt("tuners");
                JSONObject also = c.optJSONObject("also");
                if (also != null) {
                    r.alsoStart = also.optLong("start");
                    r.alsoChannelNumber = also.optString("channelNumber");
                }
                JSONObject alt = c.optJSONObject("alternative");
                if (alt != null) {
                    r.altStart = alt.optLong("start");
                    r.altChannelNumber = alt.optString("channelNumber");
                }
            }
            out.add(r);
        }
        return out;
    }

    public String streamUrl(String recordingId) {
        return base + "/api/recordings/" + Uri.encode(recordingId) + "/stream" + auth("/api/recordings/" + recordingId + "/stream");
    }

    /** Record the airing on a channel at a time. */
    public void record(String channelId, long start) throws Exception {
        request("POST", "/api/recordings", new JSONObject().put("channelId", channelId).put("start", start).toString());
    }

    /** Record the series: mode "new" (new episodes) or "all" (every episode not recorded yet). Returns how many it scheduled. */
    public int recordSeries(String channelId, long start, String mode, boolean anyChannel) throws Exception {
        JSONObject o = new JSONObject(request("POST", "/api/rules", new JSONObject().put("channelId", channelId)
                .put("start", start).put("mode", mode).put("anyChannel", anyChannel).toString()));
        return o.optInt("scheduled");
    }

    /** A scheduled recording that won't get a tuner: record the later airing the DVR suggests instead. */
    public void recordAlternative(String recordingId) throws Exception {
        request("POST", "/api/recordings/" + Uri.encode(recordingId) + "/alternative", "{}");
    }

    /** Cancel a scheduled recording (a series won't schedule that airing again) or stop one in progress. */
    public void cancel(String recordingId) throws Exception {
        request("DELETE", "/api/recordings/" + Uri.encode(recordingId), null);
    }

    /** Remove a finished (or failed) recording, and its file. */
    public void delete(String recordingId) throws Exception {
        request("DELETE", "/api/recordings/" + Uri.encode(recordingId) + "?deleteFile=1", null);
    }

    /** Mark a recording watched (Live TV Home and the web page both go by this) or not. */
    public void setWatched(String recordingId, boolean watched) throws Exception {
        request("PUT", "/api/recordings/" + Uri.encode(recordingId) + "/progress",
                new JSONObject().put("position", 0).put("watched", watched).toString());
    }

    // ---- series ----

    public static final class Rule {
        public String id = "", title = "", mode = "", channelId = "", channelNumber = "", channelName = "";
        public int keepLast; // keep only the newest N recorded episodes (0 = all)
    }

    public List<Rule> rules() throws Exception {
        JSONArray a = new JSONArray(request("GET", "/api/rules", null));
        List<Rule> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Rule r = new Rule();
            r.id = o.optString("id");
            r.title = o.optString("title");
            r.mode = o.optString("mode");
            r.channelId = o.optString("channelId", "");
            r.channelNumber = o.optString("channelNumber", "");
            r.channelName = o.optString("channelName", "");
            r.keepLast = o.optInt("keepLast");
            out.add(r);
        }
        return out;
    }

    public void setKeepLast(String ruleId, int n) throws Exception {
        request("PUT", "/api/rules/" + Uri.encode(ruleId), new JSONObject().put("keepLast", n).toString());
    }

    /** Stop recording a series (what's already recorded stays). */
    public void removeRule(String ruleId) throws Exception {
        request("DELETE", "/api/rules/" + Uri.encode(ruleId), null);
    }

    /** Free and total bytes where the recordings are kept ({-1, -1} if the server doesn't say). */
    public long[] disk() throws Exception {
        JSONObject o = new JSONObject(request("GET", "/api/status", null));
        return new long[]{o.optLong("diskFreeBytes", -1), o.optLong("diskTotalBytes", -1)};
    }

    public void progress(String recordingId, long positionSec, boolean watched) {
        try {
            request("PUT", "/api/recordings/" + Uri.encode(recordingId) + "/progress",
                    new JSONObject().put("position", positionSec).put("watched", watched).toString());
        } catch (Exception ignored) { }
    }

    // ---- finding the server ----

    /** True if a Live TV Home DVR answers at this address (and accepts the key). */
    /** The server's /api/status, or null if it doesn't answer (within connectMs) or turns us away. */
    JSONObject status(int connectMs) {
        try {
            JSONObject o = new JSONObject(request("GET", "/api/status", null, connectMs));
            return NAME.equals(o.optString("name")) ? o : null;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean answers() {
        try {
            return NAME.equals(new JSONObject(request("GET", "/api/status", null)).optString("name"));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Looks for DVR servers on the home network: every address on this device's /24 at the DVR's
     * port, a few dozen at a time. Takes a few seconds. Returns their addresses.
     */
    public static List<String> find() {
        List<String> out = java.util.Collections.synchronizedList(new ArrayList<>());
        String me = PhoneSetupServer.lanAddress();
        if (me == null) return out;
        String prefix = me.substring(0, me.lastIndexOf('.') + 1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(32);
        for (int i = 1; i < 255; i++) {
            final String host = prefix + i;
            pool.execute(() -> {
                try (java.net.Socket s = new java.net.Socket()) {
                    s.connect(new java.net.InetSocketAddress(host, PORT), 400);
                } catch (Exception e) {
                    return;
                }
                DvrClient c = new DvrClient(host, "");
                if (c.answers() || c.needsKey()) out.add(c.base);
            });
        }
        pool.shutdown();
        try { pool.awaitTermination(15, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        java.util.Collections.sort(out);
        return out;
    }

    /** A server that turned us away for want of its API key. */
    public boolean needsKey() {
        try {
            request("GET", "/api/status", null);
            return false;
        } catch (KeyNeeded e) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static final class KeyNeeded extends SourceError {
        KeyNeeded() { super("The DVR needs its API key (Settings › DVR server › API key)"); }
    }

    // ---- http ----

    private String request(String method, String path, String json) throws Exception {
        return request(method, path, json, 4000);
    }

    private String request(String method, String path, String json, int connectMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(20000);
        c.setRequestProperty("Accept", "application/json");
        if (!key.isEmpty()) c.setRequestProperty("X-Api-Key", key);
        try {
            if (json != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(json.getBytes("UTF-8")); }
            }
            int code = c.getResponseCode();
            if (code == 401) throw new KeyNeeded();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            String body = out.toString("UTF-8");
            if (code >= 400) {
                String msg = "DVR answered HTTP " + code;
                try { msg = new JSONObject(body).optString("error", msg); } catch (Exception ignored) { }
                throw new SourceError(msg, code);
            }
            return body;
        } finally {
            c.disconnect();
        }
    }
}
