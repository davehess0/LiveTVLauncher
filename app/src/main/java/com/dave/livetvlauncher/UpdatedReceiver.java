package com.dave.livetvlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Android's "this app was just updated" (MY_PACKAGE_REPLACED). Android doesn't reopen an app after
 * an update replaces it, and on a TV with nothing else in front, the screen was left blank until a
 * restart. So the new version opens itself again, as long as the update came from inside Live TV
 * Home (not from adb or another app's install, while you're doing something else).
 */
public final class UpdatedReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        Prefs p = new Prefs(ctx);
        long asked = p.updateStartedAt();
        p.setUpdateStartedAt(0);
        boolean ours = asked > 0 && System.currentTimeMillis() - asked < 30 * 60_000L;
        AppLog.i("Update", "Updated to " + Updater.currentVersion(ctx) + (ours ? " · opening Live TV Home again" : ""));
        if (!ours) return;
        try {
            ctx.startActivity(new Intent(ctx, LauncherActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (Exception e) {
            AppLog.w("Update", "Couldn't reopen after the update (" + e.getClass().getSimpleName() + ")");
        }
    }
}
