package com.dave.livetvlauncher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Which app the Home button opens. Android only lets the system pick another app as the home screen,
 * so to hand Home back, Live TV Home switches off its own home-screen entry (the ".HomeAlias" in the
 * manifest) and opens the launcher you chose; Android then falls back to it, or to the original
 * launcher. Live TV Home stays installed and in the app row, so it can always be switched back on.
 */
final class HomeApps {
    private HomeApps() {}

    static final class Entry {
        final String pkg, cls, label;
        final boolean ours;
        Entry(String pkg, String cls, String label, boolean ours) {
            this.pkg = pkg; this.cls = cls; this.label = label; this.ours = ours;
        }
    }

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    private static ComponentName alias(Context c) {
        return new ComponentName(c, c.getPackageName() + ".HomeAlias");
    }

    /** Whether Live TV Home is offered as a home screen at all (switched off after choosing another). */
    static boolean oursEnabled(Context c) {
        int s = c.getPackageManager().getComponentEnabledSetting(alias(c));
        return s != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
    }

    static void setOursEnabled(Context c, boolean on) {
        c.getPackageManager().setComponentEnabledSetting(alias(c),
                on ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        AppLog.i("Home", "Live TV Home as a home screen: " + (on ? "on" : "off"));
    }

    /** Every installed home screen (launcher), Live TV Home first. */
    static List<Entry> list(Context c) {
        PackageManager pm = c.getPackageManager();
        List<Entry> out = new ArrayList<>();
        out.add(new Entry(c.getPackageName(), alias(c).getClassName(), "Live TV Home", true));
        for (ResolveInfo ri : pm.queryIntentActivities(homeIntent(), 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            // The system's "which app?" chooser and Settings' fallback home aren't launchers.
            if (pkg.equals("android") || pkg.equals("com.android.settings")) continue;
            out.add(new Entry(pkg, ri.activityInfo.name, String.valueOf(ri.loadLabel(pm)), false));
        }
        return out;
    }

    /** The package the Home button opens now, or null if Android would ask. */
    static String currentPackage(Context c) {
        ResolveInfo ri = c.getPackageManager().resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null || ri.activityInfo == null) return null;
        String pkg = ri.activityInfo.packageName;
        return pkg.equals("android") ? null : pkg; // "android" = the chooser
    }

    /** "Live TV Home", another launcher's name, or "Not set". */
    static String currentLabel(Context c) {
        String pkg = currentPackage(c);
        if (pkg == null) return "Not set";
        for (Entry e : list(c)) if (e.pkg.equals(pkg)) return e.label;
        return pkg;
    }

    /** Hand Home to another launcher: switch our home entry off, then open the chosen one. */
    static void switchTo(Activity a, Entry e) {
        AppLog.i("Home", "Switching the home screen to " + e.label + " (" + e.pkg + ")");
        setOursEnabled(a, false);
        try {
            a.startActivity(homeIntent().setClassName(e.pkg, e.cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Toast.makeText(a, "Home is now " + e.label + ". If Android asks which app to use for Home, pick "
                    + e.label + " and choose Always. Live TV Home is still in your apps.", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Toast.makeText(a, "Couldn't open " + e.label + ". Press Home to choose a home screen.", Toast.LENGTH_LONG).show();
        }
    }

    /** Make Live TV Home the home screen again (Android shows its own confirmation). */
    static void useOurs(Activity a) {
        setOursEnabled(a, true);
        requestHome(a);
    }

    static final int REQUEST_HOME = 4242;

    /** The Home button service (Accessibility) is switched on. */
    static boolean homeButtonOn(Context c) {
        String on = android.provider.Settings.Secure.getString(c.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(c.getPackageName() + "/");
    }

    /** "Live TV Home", "Live TV Home (Home button)", another launcher's name, or "Not set". */
    static String status(Context c) {
        if (isHome(c)) return "Live TV Home";
        if (homeButtonOn(c) && oursEnabled(c)) return "Live TV Home (Home button)";
        return currentLabel(c);
    }

    /** Explains, then opens Accessibility settings, where "Live TV Home: Home button" is switched on. */
    static void setUpHomeButton(Activity a) {
        AppLog.i("Home", "Opening Accessibility settings for the Home button");
        new android.app.AlertDialog.Builder(a)
                .setTitle("Make Home open Live TV Home")
                .setMessage("On the next screen, open \"Live TV Home: Home button\" and turn it on, then confirm.\n\n"
                        + "On the Shield it's under Accessibility (Settings → Device Preferences → Accessibility).\n\n"
                        + "From then on, whenever the TV's own home screen opens (the Home button, or leaving an app), "
                        + "Live TV Home opens instead. It doesn't read anything on screen. "
                        + "To undo it, turn it off there, or choose another home screen app in Live TV Home's Settings.")
                .setPositiveButton("Open Accessibility", (d, w) -> {
                    try {
                        HomeButtonService.pause(8000);
                        a.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(a, "Open Android Settings → Accessibility and turn on Live TV Home: Home button.",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** True if this app is the home screen now. */
    static boolean isHome(Context c) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                android.app.role.RoleManager rm = (android.app.role.RoleManager) c.getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME))
                    return rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
            } catch (Exception ignored) { }
        }
        return c.getPackageName().equals(currentPackage(c));
    }

    /**
     * Ask Android to make this the home app. On Android 10+ that's Android's own "Set as default home"
     * prompt; the answer comes back in {@link #onResult}. Many TV builds (Google TV, some Android TV) have
     * no such prompt and say no straight away; then the user is told what does work on that device.
     */
    static void requestHome(Activity a) {
        if (isHome(a) || (homeButtonOn(a) && oursEnabled(a))) {
            Toast.makeText(a, "Live TV Home is already your home screen.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                android.app.role.RoleManager rm = (android.app.role.RoleManager) a.getSystemService(Context.ROLE_SERVICE);
                boolean available = rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME);
                AppLog.i("Home", "Asking Android to make Live TV Home the home screen (home role available: " + available + ")");
                if (available) {
                    // Must be "for result": Android's prompt needs to know which app is asking, or it
                    // silently cancels.
                    a.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQUEST_HOME);
                    // Asked again, Android's prompt has the current launcher selected and "Set as default"
                    // greyed out until Live TV Home is picked, which is easy to miss with a remote.
                    Toast.makeText(a, "Select Live TV Home, then Set as default.", Toast.LENGTH_LONG).show();
                    return;
                }
            } catch (Exception e) {
                AppLog.w("Home", "Couldn't ask for the home role (" + e.getClass().getSimpleName() + ")");
            }
        }
        try {
            HomeButtonService.pause(8000);
            a.startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));
            AppLog.i("Home", "Opened Android's Home app settings");
        } catch (Exception e) {
            explain(a);
        }
    }

    /** Android's answer to {@link #requestHome}. Returns true if it was that request. */
    static boolean onResult(Activity a, int requestCode, int resultCode) {
        if (requestCode != REQUEST_HOME) return false;
        if (isHome(a)) {
            AppLog.i("Home", "Live TV Home is now the home screen");
            Toast.makeText(a, "Live TV Home is now your home screen.", Toast.LENGTH_LONG).show();
            return true;
        }
        AppLog.w("Home", "Android didn't make Live TV Home the home screen (result " + resultCode
                + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE + ")");
        explain(a);
        return true;
    }

    /** What does work on this kind of device, when Android's own prompt isn't available or said no. */
    static void explain(Activity a) {
        String adb = "adb shell cmd role add-role-holder android.app.role.HOME " + a.getPackageName();
        String msg;
        boolean offerButton = true;
        if (Apps.isRestrictedProfile(a)) {
            msg = "A restricted profile can't change the home screen. Switch to the main profile, open Live TV Home "
                    + "from the apps row there and choose Set as home.";
            offerButton = false;
        } else if ("Amazon".equalsIgnoreCase(android.os.Build.MANUFACTURER)) {
            msg = "Fire TV doesn't let other apps be the home screen. Live TV Home can take over the Home button "
                    + "instead (Set up Home button), or open it from Your Apps.";
        } else if (android.os.Build.VERSION.SDK_INT >= 29 && a.getPackageManager().hasSystemFeature("android.software.leanback")) {
            // Android TV / Google TV (the Shield included): no screen for approving another home app.
            msg = "This TV doesn't let apps become the home screen directly. Live TV Home can take over the Home "
                    + "button instead: choose Set up Home button and turn on \"Live TV Home: Home button\".\n\n"
                    + "(Or, from a computer with Android's adb tool:\n" + adb + ")";
        } else {
            msg = "Live TV Home isn't the home screen yet (Android's prompt was cancelled, or this device doesn't offer it). Try this:\n\n"
                    + "1. Choose Set as home again. In Android's prompt, select Live TV Home first (Set as default stays "
                    + "greyed out until you do), and leave Don't ask again unticked.\n\n"
                    + "2. Press Home on the remote. If Android asks which app to use, choose Live TV Home, then Always.\n\n"
                    + "3. If Home goes straight to the old home screen, it can be set once from a computer on the same "
                    + "network, with Android's adb tool:\n\n    " + adb;
        }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a)
                .setTitle("Set Live TV Home as the home screen")
                .setMessage(msg);
        if (offerButton) b.setPositiveButton("Set up Home button", (d, w) -> setUpHomeButton(a)).setNegativeButton("Not now", null);
        else b.setPositiveButton("OK", null);
        b.show();
    }

    private static boolean installed(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }
}
