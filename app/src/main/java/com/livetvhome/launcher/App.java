package com.livetvhome.launcher;

import android.app.Application;

/** Starts the log before any screen opens, so crashes anywhere are recorded. */
public final class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Telemetry.init(this); // first, so AppLog's crash handler (installed next) runs before Sentry's
        AppLog.init(this);
        Migration.importFromOld(this); // first start under the new ID: the old copy's settings
        Usage.init(this);
        Usage.daily();
        Ui.applyTheme(new Prefs(this).theme());
        RemoteServer.sync(this); // the phone remote, if it's on
        Reminders.scheduleAll(this); // alarms don't survive a restart or an app update
    }
}
