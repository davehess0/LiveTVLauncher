package com.livetvhome.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * Sleep timer (hold OK while watching › Sleep timer): when it runs out, what's playing stops and, with
 * the Home button service on, the Shield goes to sleep (the TV turns off with it, if it's set to).
 * Without the service, playback stops and the Shield sleeps on its own schedule. One timer for the
 * whole app: it keeps counting if you change channels or go back to the home screen.
 */
final class SleepTimer {
    private SleepTimer() { }

    private static final Handler handler = new Handler(Looper.getMainLooper());
    /** When it runs out (wall-clock ms; 0 = off). */
    private static long endsAt;
    /** What it was set to, for the menu: "in 30 minutes", "at the end of NCIS". */
    private static String what = "";
    private static Context app;
    /** The player on screen, if any: told to stop when the timer runs out. */
    static Runnable stopPlayer;

    static boolean on() { return endsAt > 0; }

    static long leftMs() { return on() ? Math.max(0, endsAt - System.currentTimeMillis()) : 0; }

    /** "Off", or "42 min left". */
    static String status() {
        if (!on()) return "Off";
        long min = (leftMs() + 59_999) / 60_000;
        return min >= 60 ? (min / 60) + " hr " + (min % 60) + " min left" : min + " min left";
    }

    static void set(Context c, long ms, String description) {
        cancel();
        app = c.getApplicationContext();
        endsAt = System.currentTimeMillis() + ms;
        what = description;
        handler.postDelayed(warn, Math.max(0, ms - 60_000));
        handler.postDelayed(fire, ms);
        Usage.used("sleep_timer");
        AppLog.i("Sleep", "Timer set: " + description + " (" + ms / 60_000 + " min)");
        Toast.makeText(app, "Sleep timer: " + description, Toast.LENGTH_SHORT).show();
    }

    static void cancel() {
        if (on()) AppLog.i("Sleep", "Timer off");
        endsAt = 0;
        what = "";
        handler.removeCallbacks(warn);
        handler.removeCallbacks(fire);
    }

    private static final Runnable warn = () -> {
        if (app != null) Toast.makeText(app, "Sleep timer: going to sleep in 1 minute (hold OK › Sleep timer to change it)",
                Toast.LENGTH_LONG).show();
    };

    private static final Runnable fire = () -> {
        AppLog.i("Sleep", "Timer ran out (" + what + ")");
        endsAt = 0;
        what = "";
        if (stopPlayer != null) stopPlayer.run();
        // Let the player close (and the TV's picture settle) first.
        handler.postDelayed(() -> {
            if (!HomeButtonService.sleep()) AppLog.i("Sleep", "Playback stopped; the Shield sleeps on its own schedule (the Home button service is off)");
        }, 2000);
    };
}
