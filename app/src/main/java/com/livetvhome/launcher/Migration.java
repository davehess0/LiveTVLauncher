package com.livetvhome.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The move to the app's current ID. Live TV Home was first published under an older ID; Android can
 * only update an app to an APK with the same ID, so releases also carry a "bridge" build under the old
 * one (see build.gradle). The bridge installs this app, hands it the settings through
 * {@link Provider} (only to this app, signed with the same key), and from then on sends Home here.
 * This app then offers to remove the old copy.
 */
final class Migration {
    private Migration() { }

    /** The first ID (the bridge build's). */
    static final String OLD_ID = "com.dave.livetvlauncher";
    static final String NEW_ID = "com.livetvhome.launcher";
    private static final String AUTHORITY = OLD_ID + ".migrate";
    /** The settings files that move over (Prefs, Reminders). */
    private static final String[] FILES = {"launcher", "reminders"};

    static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The app an update installs: this one, or for the bridge, the app under the new ID. */
    static String updateTarget(Context c) {
        return BuildConfig.BRIDGE ? NEW_ID : c.getPackageName();
    }

    // ---- Bridge side ----

    /** Bridge: once the new app is installed, open it instead. Returns true if it did. */
    static boolean openNewApp(Context c) {
        if (!BuildConfig.BRIDGE || !installed(c, NEW_ID)) return false;
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN)
                    .setComponent(new ComponentName(NEW_ID, NEW_ID + ".LauncherActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            AppLog.w("Update", "Couldn't open the new app (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /** The bridge's settings, as JSON: {file: {key: [type, value]}}. */
    static String export(Context c) throws Exception {
        JSONObject all = new JSONObject();
        for (String f : FILES) {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, ?> e : c.getSharedPreferences(f, Context.MODE_PRIVATE).getAll().entrySet()) {
                Object v = e.getValue();
                String t = v instanceof String ? "s" : v instanceof Integer ? "i" : v instanceof Long ? "l"
                        : v instanceof Float ? "f" : v instanceof Boolean ? "b" : v instanceof Set ? "set" : null;
                if (t == null) continue;
                Object val = v instanceof Set ? new JSONArray((Set<?>) v) : v;
                o.put(e.getKey(), new JSONArray().put(t).put(val));
            }
            all.put(f, o);
        }
        return all.toString();
    }

    /**
     * Hands the settings to the new app only: the caller must be the new ID, signed with this app's
     * key. Declared in the bridge's manifest only.
     */
    public static final class Provider extends ContentProvider {
        @Override public boolean onCreate() { return true; }

        @Override public Bundle call(String method, String arg, Bundle extras) {
            if (!"export".equals(method)) return null;
            Context c = getContext();
            String caller = getCallingPackage();
            if (c == null || !NEW_ID.equals(caller)
                    || c.getPackageManager().checkSignatures(caller, c.getPackageName()) != PackageManager.SIGNATURE_MATCH) {
                AppLog.w("Update", "Refused settings to " + caller);
                return null;
            }
            try {
                Bundle b = new Bundle();
                b.putString("json", export(c));
                AppLog.i("Update", "Handed the settings to the new app");
                return b;
            } catch (Exception e) {
                AppLog.w("Update", "Couldn't hand over the settings (" + e.getClass().getSimpleName() + ")");
                return null;
            }
        }

        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }

    // ---- New app side ----

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("migration", Context.MODE_PRIVATE);
    }

    /** First start of the new app: bring over the old copy's settings, if it's the bridge. Once. */
    static void importFromOld(Context c) {
        if (BuildConfig.BRIDGE) return;
        SharedPreferences st = state(c);
        if (st.getBoolean("done", false)) return;
        boolean ok = false;
        if (installed(c, OLD_ID)) {
            try {
                Bundle b = c.getContentResolver().call(Uri.parse("content://" + AUTHORITY), "export", null, null);
                String json = b == null ? null : b.getString("json");
                if (json != null) {
                    apply(c, new JSONObject(json));
                    ok = true;
                }
            } catch (Exception e) {
                // An older copy without the bridge: nothing to bring over.
                AppLog.w("Update", "No settings from the old copy (" + e.getClass().getSimpleName() + ")");
            }
        }
        if (ok) AppLog.i("Update", "Brought the settings over from the old copy");
        st.edit().putBoolean("done", true).putBoolean("imported", ok).apply();
    }

    private static void apply(Context c, JSONObject all) throws Exception {
        for (String f : FILES) {
            JSONObject o = all.optJSONObject(f);
            if (o == null) continue;
            SharedPreferences.Editor ed = c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear();
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONArray tv = o.getJSONArray(k);
                switch (tv.getString(0)) {
                    case "s": ed.putString(k, tv.getString(1)); break;
                    case "i": ed.putInt(k, tv.getInt(1)); break;
                    case "l": ed.putLong(k, tv.getLong(1)); break;
                    case "f": ed.putFloat(k, (float) tv.getDouble(1)); break;
                    case "b": ed.putBoolean(k, tv.getBoolean(1)); break;
                    case "set": {
                        JSONArray a = tv.getJSONArray(1);
                        Set<String> s = new HashSet<>();
                        for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
                        ed.putStringSet(k, s);
                        break;
                    }
                    default: break;
                }
            }
            ed.commit();
        }
        Prefs p = new Prefs(c);
        p.setAskedHome(false); // this copy isn't the home screen yet: offer it
        p.setUpdateStartedAt(0);
    }

    private static boolean offeredRemove; // once per app run

    /** New app: while the old copy is still installed, offer to remove it. */
    static void maybeOfferRemoveOld(Activity a) {
        if (BuildConfig.BRIDGE || offeredRemove || !installed(a, OLD_ID)) return;
        if (Apps.isRestrictedProfile(a)) return; // apps are removed from the main profile
        offeredRemove = true;
        boolean imported = state(a).getBoolean("imported", false);
        String services = android.provider.Settings.Secure.getString(a.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean helper = services != null && services.contains(OLD_ID + "/");
        boolean tv = a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        new AlertDialog.Builder(a)
                .setTitle("Remove the old copy?")
                .setMessage("Live TV Home now installs as a new app, and the old copy is still on this device. "
                        + (imported ? "Your settings came along." : "Its settings couldn't come along: set things up here again, or use Set up from your phone.")
                        + (helper ? "\n\nYou used the Home button helper: turn it on again in Android Settings → Accessibility, for this copy." : "")
                        + (tv ? "\n\nA restricted profile on this TV? First allow the new Live TV Home there (Android Settings → Device "
                                + "Preferences → Security & restrictions → Restricted profile → Allowed apps), or that profile is "
                                + "left without its home screen." : "")
                        + "\n\nRemove the old copy now?")
                .setPositiveButton("Remove", (d, w) -> {
                    try {
                        a.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + OLD_ID)));
                    } catch (Exception e) {
                        AppLog.w("Update", "Couldn't open the uninstall screen (" + e.getClass().getSimpleName() + ")");
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }
}
