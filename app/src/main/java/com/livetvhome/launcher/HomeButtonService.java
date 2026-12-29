package com.livetvhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The Home button on TVs that don't let another app be the home screen (NVIDIA Shield, Google TV):
 * Android TV has no screen for approving a new home app, so the role request is refused there.
 *
 * Once switched on in Accessibility settings, this notices when the TV's own home screen comes to the
 * front (the only thing it listens for; it reads nothing on screen) and opens Live TV Home instead.
 * Handing Home to another launcher in Settings (which switches Live TV Home's home entry off) stops it.
 */
public final class HomeButtonService extends AccessibilityService {
    private long lastLaunch;

    /**
     * Until when not to take over. Live TV Home sets it just before opening a system screen itself
     * (Android settings, Accessibility…): on the Shield those open over the TV's own home screen, which
     * comes to the front behind them, and taking over then would cover the screen that was asked for.
     */
    private static volatile long pausedUntil;

    static void pause(long ms) { pausedUntil = System.currentTimeMillis() + ms; }

    /** The service, while it's switched on (for the sleep timer and the phone remote). */
    private static volatile HomeButtonService running;

    /** Put the device to sleep, as its power button would (sleep timer). False if the service is off. */
    static boolean sleep() {
        HomeButtonService s = running;
        if (s == null || android.os.Build.VERSION.SDK_INT < 28) return false;
        boolean ok = s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        AppLog.i("Sleep", ok ? "Going to sleep" : "The Shield wouldn't go to sleep");
        return ok;
    }

    /** Phone remote: a button in another app. False if the service is off or Android has no way to press it. */
    static boolean press(int keyCode) {
        HomeButtonService s = running;
        int action = RemoteKeys.globalAction(keyCode, android.os.Build.VERSION.SDK_INT);
        return s != null && action != 0 && s.performGlobalAction(action);
    }

    /** Phone remote: Live TV Home over another app. False if the service is off. */
    static boolean openHome() {
        HomeButtonService s = running;
        if (s == null) return false;
        s.startActivity(RemoteKeys.homeIntent(s));
        return true;
    }

    @Override public boolean onUnbind(Intent intent) {
        running = null;
        return super.onUnbind(intent);
    }

    @Override protected void onServiceConnected() {
        running = this;
        // Listen only to the other home screens installed here.
        List<String> pkgs = new ArrayList<>();
        for (HomeApps.Entry e : HomeApps.list(this)) if (!e.ours) pkgs.add(e.pkg);
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && !pkgs.isEmpty()) {
            info.packageNames = pkgs.toArray(new String[0]);
            setServiceInfo(info);
        }
        AppLog.i("Home", "Home button service on · taking over from " + pkgs);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (pkg.equals(getPackageName())) return;
        if (!HomeApps.oursEnabled(this)) return;   // Home was handed to another launcher in Settings
        if (!isHomeApp(pkg)) return;
        long now = System.currentTimeMillis();
        if (now < pausedUntil) {
            AppLog.i("Home", "Home button: " + pkg + " came up while opening a system screen · left alone");
            return;
        }
        if (now - lastLaunch < 1500) return;      // one launch per Home press
        lastLaunch = now;
        AppLog.i("Home", "Home button: " + pkg + " came up · opening Live TV Home");
        try {
            startActivity(new Intent(this, LauncherActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Exception ex) {
            AppLog.w("Home", "Home button service couldn't open Live TV Home (" + ex.getClass().getSimpleName() + ")");
        }
    }

    private boolean isHomeApp(String pkg) {
        for (HomeApps.Entry x : HomeApps.list(this)) if (!x.ours && x.pkg.equals(pkg)) return true;
        return false;
    }

    @Override public void onInterrupt() { }
}
