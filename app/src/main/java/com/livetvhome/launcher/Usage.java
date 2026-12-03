package com.livetvhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import io.sentry.Sentry;
import io.sentry.SentryAttribute;
import io.sentry.SentryAttributes;
import io.sentry.SentryLogLevel;
import io.sentry.logger.SentryLogParameters;
import io.sentry.metrics.SentryMetricsParameters;

/**
 * Anonymous usage statistics, to the same Sentry project as the error reports (Settings → Share
 * usage statistics turns them off). Two kinds:
 * - each use of a feature (a short fixed name such as "guide" or "live_tv.antenna"), counted as a
 *   Sentry metric and tallied on the device;
 * - once a day, a summary: the app version, the device model, the layout and theme, which kinds of
 *   source are set up (yes/no or how many), and the day's tallies.
 * Never names, titles, channels, addresses, tokens or which other apps are used. Installs are told
 * apart by a random ID made here, used for nothing else.
 */
final class Usage {
    private Usage() { }

    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static volatile Context app;

    static void init(Context c) {
        app = c.getApplicationContext();
    }

    private static SharedPreferences store() {
        return app.getSharedPreferences("usage", Context.MODE_PRIVATE);
    }

    private static boolean on() {
        return app != null && new Prefs(app).shareUsage();
    }

    /** A random ID for this install, made the first time it's needed. */
    private static String installId() {
        SharedPreferences s = store();
        String id = s.getString("install", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            s.edit().putString("install", id).apply();
        }
        return id;
    }

    /** A feature was used: feature is a fixed name from this app's code, never user data. */
    static void used(String feature) {
        if (!on()) return;
        try {
            SharedPreferences s = store();
            s.edit().putInt("n." + feature, s.getInt("n." + feature, 0) + 1).apply();
            Sentry.metrics().count("feature_used", 1.0, null, SentryMetricsParameters.create(SentryAttributes.of(
                    SentryAttribute.stringAttribute("feature", feature),
                    SentryAttribute.stringAttribute("install", installId()))));
        } catch (Throwable ignored) {
            // statistics must never break the app
        }
        daily();
    }

    /** Sends the day's summary if the last one was a day ago or more. Cheap to call often. */
    static void daily() {
        if (!on()) return;
        try {
            SharedPreferences s = store();
            long now = System.currentTimeMillis();
            if (now - s.getLong("lastSummary", 0) < DAY_MS) return;
            Prefs p = new Prefs(app);
            List<SentryAttribute> at = new ArrayList<>();
            StringBuilder text = new StringBuilder("Usage: daily summary · ");
            at.add(SentryAttribute.stringAttribute("install", installId()));
            at.add(SentryAttribute.stringAttribute("device", Build.MANUFACTURER + " " + Build.MODEL));
            at.add(SentryAttribute.stringAttribute("android", Build.VERSION.RELEASE));
            at.add(SentryAttribute.stringAttribute("layout", p.layout()));
            at.add(SentryAttribute.stringAttribute("theme", p.theme()));
            at.add(SentryAttribute.stringAttribute("player", p.player()));
            text.append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" · layout ").append(p.layout()).append(" · theme ").append(p.theme());

            // Which sources are set up (yes/no, or how many): never their addresses or names.
            Map<String, Integer> setup = new TreeMap<>();
            setup.put("tuner_ip_set", p.tunerIp().isEmpty() ? 0 : 1);
            setup.put("iptv_sources", p.iptvSources().size());
            setup.put("tunarr", p.tunarrUrl().isEmpty() ? 0 : 1);
            setup.put("plex", p.plexToken().isEmpty() ? 0 : 1);
            setup.put("jellyfin", p.mediaConnected(JellyfinClient.JELLYFIN) ? 1 : 0);
            setup.put("emby", p.mediaConnected(JellyfinClient.EMBY) ? 1 : 0);
            setup.put("dvr", p.dvrUrl().isEmpty() ? 0 : 1);
            setup.put("cameras", p.cameras().size());
            setup.put("weather", p.weatherLat().isEmpty() ? 0 : 1);
            setup.put("weather_alerts", p.weatherAlerts() ? 1 : 0);
            setup.put("settings_pin", p.pin().isEmpty() ? 0 : 1);
            setup.put("favorites_only", p.favoritesOnly() ? 1 : 0);
            setup.put("match_frame_rate", p.matchFrameRate() ? 1 : 0);
            setup.put("subtitles", p.subtitles() ? 1 : 0);
            setup.put("restricted_profile", Apps.isRestrictedProfile(app) ? 1 : 0);
            List<String> has = new ArrayList<>();
            for (Map.Entry<String, Integer> e : setup.entrySet()) {
                at.add(SentryAttribute.integerAttribute("setup." + e.getKey(), e.getValue()));
                if (e.getValue() > 0) has.add(e.getValue() == 1 ? e.getKey() : e.getKey() + "=" + e.getValue());
            }
            text.append(" · set up: ").append(has.isEmpty() ? "nothing" : String.join(", ", has));

            // The tallies since the last summary, then start again.
            Map<String, Integer> counts = new TreeMap<>();
            for (Map.Entry<String, ?> e : s.getAll().entrySet()) {
                if (e.getKey().startsWith("n.") && e.getValue() instanceof Integer)
                    counts.put(e.getKey().substring(2), (Integer) e.getValue());
            }
            List<String> used = new ArrayList<>();
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                at.add(SentryAttribute.integerAttribute("used." + e.getKey(), e.getValue()));
                used.add(e.getKey() + " " + e.getValue());
            }
            text.append(" · used: ").append(used.isEmpty() ? "nothing" : String.join(", ", used));

            Sentry.logger().log(SentryLogLevel.INFO,
                    SentryLogParameters.create(SentryAttributes.of(at.toArray(new SentryAttribute[0]))),
                    text.toString().replace("%", "%%"));
            SharedPreferences.Editor ed = s.edit().putLong("lastSummary", now);
            for (String k : counts.keySet()) ed.remove("n." + k);
            ed.apply();
        } catch (Throwable ignored) {
            // statistics must never break the app
        }
    }

    /** Live TV by where the channel comes from (by its address; the address itself isn't sent). */
    static String liveKind(Prefs p, String url) {
        if (url == null) return "live_tv.other";
        String dvr = p.dvrUrl(), tunarr = p.tunarrUrl();
        if (!dvr.isEmpty() && url.startsWith(dvr)) return "live_tv.dvr";
        if (!tunarr.isEmpty() && url.startsWith(tunarr)) return "live_tv.tunarr";
        if (url.toLowerCase(Locale.US).contains(":5004/auto/")) return "live_tv.antenna";
        return "live_tv.iptv";
    }
}
