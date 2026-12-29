package com.livetvhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.InputMethodManager;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Presses buttons for the phone remote (see RemoteServer).
 *
 * While Live TV Home is in front, a press goes to its focused window the way a key from an on-screen
 * keyboard does, so focus, holding OK and pop-ups all behave as with the TV's own remote. Android lets
 * no ordinary app press keys in another app: there, only what the Home button service may do works
 * (Home and Back, plus the arrows and OK from Android 13).
 */
final class RemoteKeys {
    private RemoteKeys() { }

    private static final Map<String, Integer> KEYS = new HashMap<>();
    static {
        KEYS.put("up", KeyEvent.KEYCODE_DPAD_UP);
        KEYS.put("down", KeyEvent.KEYCODE_DPAD_DOWN);
        KEYS.put("left", KeyEvent.KEYCODE_DPAD_LEFT);
        KEYS.put("right", KeyEvent.KEYCODE_DPAD_RIGHT);
        KEYS.put("ok", KeyEvent.KEYCODE_DPAD_CENTER);
        KEYS.put("back", KeyEvent.KEYCODE_BACK);
        KEYS.put("guide", KeyEvent.KEYCODE_GUIDE);
        KEYS.put("info", KeyEvent.KEYCODE_INFO);
        KEYS.put("menu", KeyEvent.KEYCODE_MENU);
        KEYS.put("cc", KeyEvent.KEYCODE_CAPTIONS);
        KEYS.put("last", KeyEvent.KEYCODE_LAST_CHANNEL);
        KEYS.put("chup", KeyEvent.KEYCODE_CHANNEL_UP);
        KEYS.put("chdown", KeyEvent.KEYCODE_CHANNEL_DOWN);
        KEYS.put("rew", KeyEvent.KEYCODE_MEDIA_REWIND);
        KEYS.put("play", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        KEYS.put("ff", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
        for (int i = 0; i <= 9; i++) KEYS.put(String.valueOf(i), KeyEvent.KEYCODE_0 + i);
    }

    /** The key code for a button on the page, or null if there's no such key. */
    static Integer code(String button) { return KEYS.get(button); }

    /** OK is being held down: other presses are dropped until it's let go. */
    private static boolean holding;

    /** Presses a button (main thread). Returns "" when done, or why it couldn't be, for the phone to show. */
    static String press(Context app, String button, boolean hold) {
        switch (button) {
            case "volup": return volume(app, AudioManager.ADJUST_RAISE);
            case "voldown": return volume(app, AudioManager.ADJUST_LOWER);
            case "mute": return volume(app, AudioManager.ADJUST_TOGGLE_MUTE);
            case "sleep":
                return HomeButtonService.sleep() ? ""
                        : "To use Sleep, turn on the Home button service in the TV's Accessibility settings.";
            case "home": return home(app);
            default: break;
        }
        Integer code = code(button);
        if (code == null) return "Unknown button";
        View window = focusedWindow();
        if (window == null) return HomeButtonService.press(code) ? "" : "Another app is on screen. This button works only in Live TV Home.";
        if (holding) return "";
        long down = SystemClock.uptimeMillis();
        send(window, down, KeyEvent.ACTION_DOWN, code, 0, 0);
        if (!hold) {
            send(window, down, KeyEvent.ACTION_UP, code, 0, 0);
            return "";
        }
        // Held: the repeat marked "long press" is what a real remote sends at this point.
        holding = true;
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(() -> send(window, down, KeyEvent.ACTION_DOWN, code, 1, KeyEvent.FLAG_LONG_PRESS),
                ViewConfiguration.getLongPressTimeout());
        main.postDelayed(() -> {
            holding = false;
            send(window, down, KeyEvent.ACTION_UP, code, 0, 0);
        }, ViewConfiguration.getLongPressTimeout() + 100L);
        return "";
    }

    private static void send(View window, long downTime, int action, int code, int repeat, int flags) {
        KeyEvent e = new KeyEvent(downTime, SystemClock.uptimeMillis(), action, code, repeat, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD | InputDevice.SOURCE_DPAD);
        window.getContext().getSystemService(InputMethodManager.class).dispatchKeyEventFromInputMethod(window, e);
    }

    /** This app's window that has the focus (a screen or a pop-up), or null when another app is in front. */
    private static View focusedWindow() {
        for (View v : windows()) if (v.hasWindowFocus()) return v;
        return null;
    }

    private static List<View> windows() {
        if (Build.VERSION.SDK_INT >= 29) return android.view.inspector.WindowInspector.getGlobalWindowViews();
        try { // before Android 10 the same list has no public way in
            Class<?> c = Class.forName("android.view.WindowManagerGlobal");
            java.lang.reflect.Field f = c.getDeclaredField("mViews");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") List<View> l = (List<View>) f.get(c.getMethod("getInstance").invoke(null));
            return new java.util.ArrayList<>(l);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static String home(Context app) {
        if (focusedWindow() == null) {
            return HomeButtonService.openHome() ? ""
                    : "To use Home from another app, turn on the Home button service in the TV's Accessibility settings.";
        }
        app.startActivity(homeIntent(app));
        return "";
    }

    static Intent homeIntent(Context c) {
        return new Intent(c, LauncherActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    private static String volume(Context app, int direction) {
        AudioManager am = app.getSystemService(AudioManager.class);
        if (am.isVolumeFixed()) return "This device's volume is fixed. Use the TV's or receiver's remote.";
        try {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
            return "";
        } catch (SecurityException e) { // Do Not Disturb
            return "The TV didn't allow changing the volume.";
        }
    }

    /** What the accessibility service can press in other apps: its action for a key, or 0. */
    static int globalAction(int code, int sdk) {
        if (code == KeyEvent.KEYCODE_BACK) return AccessibilityService.GLOBAL_ACTION_BACK;
        if (sdk < 33) return 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return AccessibilityService.GLOBAL_ACTION_DPAD_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return AccessibilityService.GLOBAL_ACTION_DPAD_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return AccessibilityService.GLOBAL_ACTION_DPAD_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT;
            case KeyEvent.KEYCODE_DPAD_CENTER: return AccessibilityService.GLOBAL_ACTION_DPAD_CENTER;
            default: return 0;
        }
    }
}
