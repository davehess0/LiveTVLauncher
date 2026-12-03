package com.livetvhome.launcher;

import android.content.Context;

import java.util.Arrays;

import io.sentry.Breadcrumb;
import io.sentry.Sentry;
import io.sentry.SentryEvent;
import io.sentry.SentryLevel;
import io.sentry.android.core.SentryAndroid;
import io.sentry.protocol.Message;
import io.sentry.protocol.SentryException;

/**
 * Error reporting and logs, to the developer's Sentry project (livetv-launcher). Crashes, the
 * app's ERROR lines (as issues) and its log lines (as Sentry logs) are sent, after the same
 * masking as the on-device log (Plex token, HDHomeRun DeviceAuth, URL passwords): see
 * {@link AppLog#mask}. No screen recording, and no personal information.
 */
final class Telemetry {
    private Telemetry() { }

    private static final String DSN =
            "https://4fc1d5553cf4212a2ff4af512a5f2aa8@o4512524403736576.ingest.us.sentry.io/4512524417892352";
    private static volatile boolean on;

    /** Call first in App.onCreate, before AppLog.init, so AppLog's crash handler runs before Sentry's. */
    static void init(Context ctx) {
        try {
            SentryAndroid.init(ctx, o -> {
                o.setDsn(DSN);
                o.setRelease("live-tv-home@" + BuildConfig.VERSION_NAME + "+" + BuildConfig.VERSION_CODE);
                o.setEnvironment(BuildConfig.DEBUG ? "development" : "production");
                // Every trace while developing; a sample of them from real installs.
                o.setTracesSampleRate(BuildConfig.DEBUG ? 1.0 : 0.1);
                o.getLogs().setEnabled(true);
                o.setSendDefaultPii(false);
                o.setAttachScreenshot(false);
                o.setAttachViewHierarchy(false);
                o.getSessionReplay().setSessionSampleRate(0.0);
                o.getSessionReplay().setOnErrorSampleRate(0.0);
                o.setBeforeSend((event, hint) -> masked(event));
                o.setBeforeBreadcrumb((b, hint) -> masked(b));
                o.getLogs().setBeforeSend(log -> {
                    log.setBody(AppLog.mask(log.getBody()));
                    return log;
                });
            });
            on = true;
        } catch (Throwable t) {
            on = false; // reporting must never stop the launcher from starting
        }
    }

    /** A log line (already masked). ERROR lines also become issues, grouped by area and error type. */
    static void log(String level, String tag, String text, Throwable t) {
        if (!on) return;
        try {
            String line = tag + ": " + text;
            switch (level) {
                case "ERROR": Sentry.logger().error(line); break;
                case "WARN": Sentry.logger().warn(line); break;
                default: Sentry.logger().info(line);
            }
            if (!"ERROR".equals(level)) return;
            SentryEvent ev = new SentryEvent(t);
            Message m = new Message();
            m.setFormatted(line);
            ev.setMessage(m);
            ev.setLevel(SentryLevel.ERROR);
            ev.setTag("area", tag);
            ev.setFingerprints(Arrays.asList("applog", tag, t != null ? t.getClass().getName() : "message"));
            Sentry.captureEvent(ev);
        } catch (Throwable ignored) {
            // never let reporting break the app
        }
    }

    private static SentryEvent masked(SentryEvent e) {
        if (e.getMessage() != null) {
            Message m = e.getMessage();
            if (m.getFormatted() != null) m.setFormatted(AppLog.mask(m.getFormatted()));
            if (m.getMessage() != null) m.setMessage(AppLog.mask(m.getMessage()));
        }
        if (e.getExceptions() != null) {
            for (SentryException x : e.getExceptions()) {
                if (x.getValue() != null) x.setValue(AppLog.mask(x.getValue()));
            }
        }
        return e;
    }

    private static Breadcrumb masked(Breadcrumb b) {
        if (b.getMessage() != null) b.setMessage(AppLog.mask(b.getMessage()));
        Object url = b.getData("url");
        if (url instanceof String) b.setData("url", AppLog.mask((String) url));
        return b;
    }
}
