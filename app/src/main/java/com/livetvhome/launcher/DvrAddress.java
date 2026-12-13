package com.livetvhome.launcher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Which of the DVR's two addresses to use: the one at home (straight to the NAS, full quality), or
 * the one for away from home (an https:// address through the NAS's reverse proxy), when the home
 * one doesn't answer. Also what that server can do: signed links, which keep the API key out of
 * stream addresses, and small streams (720p H.264) for away from home, where the antenna's
 * full-size picture won't fit through a home's upload.
 *
 * {@link #pick} asks the network, so it runs off the main thread; everything else just reads what
 * it found.
 */
final class DvrAddress {
    private DvrAddress() { }

    private static final long RECHECK_MS = 60_000;

    private static volatile String home = "", away = "", chosen = "";
    private static volatile boolean signed, small, outside;
    /** This device, to the DVR: its next small stream replaces its last one (not another TV's at the same place). */
    static volatile String device = "";
    private static volatile long checkedAt;

    /** The address in use, for the addresses set now (the home one until {@link #pick} says otherwise). */
    static String current(String homeUrl, String awayUrl) {
        String h = DvrClient.strip(homeUrl), a = DvrClient.strip(awayUrl);
        if (h.isEmpty()) return "";
        if (h.equals(home) && a.equals(away) && !chosen.isEmpty()) return chosen;
        return h;
    }

    /** The server at this address takes signed links (?t=) instead of the key itself. */
    static boolean signed(String base) { return base.equals(chosen) && signed; }

    /** Play live TV from this address as a small stream: it's the away address and the server makes them. */
    static boolean small(String base) { return base.equals(chosen) && small && outside; }

    /** Whether the DVR is being reached from away from home now. */
    static boolean away() { return outside && !chosen.isEmpty(); }

    /** Forget what was found (the addresses or the key changed). */
    static void reset() {
        checkedAt = 0;
        chosen = "";
    }

    /**
     * Works out which address answers: home first (quick to fail when it isn't there), then the away
     * one. Network: off the main thread. Asks again at most once a minute unless forced.
     */
    static void pick(Context ctx, boolean force) {
        Prefs p = new Prefs(ctx);
        device = p.dvrDeviceId();
        String h = DvrClient.strip(p.dvrHomeUrl()), a = DvrClient.strip(p.dvrAwayUrl()), key = p.dvrKey();
        long now = System.currentTimeMillis();
        if (!force && h.equals(home) && a.equals(away) && now - checkedAt < RECHECK_MS) return;
        if (h.isEmpty()) {
            set(h, a, "", null);
            return;
        }
        JSONObject st = new DvrClient(h, key).status(a.isEmpty() ? 4000 : 1500);
        if (st == null && !a.isEmpty()) {
            JSONObject far = new DvrClient(a, key).status(8000);
            if (far != null) {
                if (!away()) AppLog.i("DVR", "Away from home: using the DVR at " + a);
                set(h, a, a, far);
                return;
            }
        }
        if (away() && st != null) AppLog.i("DVR", "Back home: using the DVR at " + h);
        set(h, a, h, st);
    }

    private static void set(String h, String a, String use, JSONObject status) {
        boolean sig = false, sm = false;
        JSONArray f = status == null ? null : status.optJSONArray("features");
        for (int i = 0; f != null && i < f.length(); i++) {
            if ("signed".equals(f.optString(i))) sig = true;
            if ("small".equals(f.optString(i))) sm = true;
        }
        signed = sig;
        small = sm;
        // The server says whether it sees us as outside; an older one doesn't, and then it's the away address.
        outside = status != null && (status.has("outside") ? status.optBoolean("outside") : use.equals(a) && !a.isEmpty());
        home = h;
        away = a;
        chosen = use;
        checkedAt = System.currentTimeMillis();
    }
}
