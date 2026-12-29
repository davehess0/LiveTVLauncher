package com.livetvhome.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * "Phone remote": a remote control as a web page on the home network, served by the TV like the
 * phone setup page (PhoneSetupServer). Unlike that page it stays on while the app runs, and its
 * address keeps working, so it can be saved on the phone. Off until switched on in Settings.
 *
 * Every request must carry the remote's own random key (?k=…). The key only presses buttons: it
 * doesn't open the setup page, and "New code" in Settings replaces it.
 */
final class RemoteServer {
    private static final int PORT = 8766;
    private static RemoteServer current;

    private final Context app;
    private final Prefs prefs;
    private final ServerSocket server;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Semaphore slots = new Semaphore(12);

    private RemoteServer(Context app) throws IOException {
        this.app = app;
        prefs = new Prefs(app);
        // Each Android profile runs its own copy of the app, so each gets its own port: a saved
        // address then always reaches the same profile.
        ServerSocket s;
        try {
            s = new ServerSocket(PORT + android.os.Process.myUid() / 100_000);
        } catch (IOException busy) {
            s = new ServerSocket(0);
        }
        server = s;
    }

    /** Starts or stops it to match the setting. */
    static synchronized void sync(Context c) {
        boolean on = new Prefs(c).phoneRemote();
        if (on && current == null) {
            try {
                RemoteServer r = new RemoteServer(c.getApplicationContext());
                Thread t = new Thread(r::acceptLoop, "phone-remote");
                t.setDaemon(true);
                t.start();
                current = r;
                AppLog.i("Remote", "Phone remote on, port " + r.server.getLocalPort());
            } catch (IOException e) {
                AppLog.w("Remote", "Phone remote couldn't start (" + e.getMessage() + ")");
            }
        } else if (!on && current != null) {
            try { current.server.close(); } catch (IOException ignored) { }
            current = null;
            AppLog.i("Remote", "Phone remote off");
        }
    }

    /** The remote's address, or null if it isn't running or the TV is offline. */
    static synchronized String url() {
        String ip = PhoneSetupServer.lanAddress();
        return current == null || ip == null ? null
                : "http://" + ip + ":" + current.server.getLocalPort() + "/?k=" + current.prefs.remoteKey();
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket s = server.accept();
                if (!isHome(s.getInetAddress()) || !slots.tryAcquire()) {
                    try { s.close(); } catch (IOException ignored) { }
                    continue;
                }
                Thread t = new Thread(() -> { try { handle(s); } finally { slots.release(); } }, "phone-remote-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!server.isClosed()) android.os.SystemClock.sleep(500); // e.g. a connection reset before it was taken
            }
        }
    }

    /** Only the home network: it's on all the time, so nothing from the internet gets as far as the key. */
    static boolean isHome(InetAddress a) {
        return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress();
    }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(5_000);
            InputStream in = new BufferedInputStream(sock.getInputStream());
            String request = PhoneSetupServer.readLine(in);
            if (request == null) return; // the browser opened a spare connection
            int headers = 0;
            for (String h; (h = PhoneSetupServer.readLine(in)) != null && !h.isEmpty(); ) {
                if (++headers > 100) return;
            }
            String[] parts = request.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            int mark = target.indexOf('?');
            String path = mark < 0 ? target : target.substring(0, mark);
            Map<String, String> q = PhoneSetupServer.parseForm(mark < 0 ? "" : target.substring(mark + 1));
            OutputStream out = sock.getOutputStream();

            if (path.equals("/favicon.ico")) { PhoneSetupServer.send(out, 404, "text/plain", "none"); return; }
            String k = q.get("k");
            if (k == null || !MessageDigest.isEqual(k.getBytes(StandardCharsets.UTF_8), prefs.remoteKey().getBytes(StandardCharsets.UTF_8))) {
                PhoneSetupServer.send(out, 403, "text/html", PhoneSetupServer.page("Scan the code again",
                        "<p>This remote's link no longer works. Open <b>Settings → Sources → Phone remote</b> on the TV and scan the code.</p>"));
                return;
            }
            if (path.equals("/")) {
                PhoneSetupServer.send(out, 200, "text/html", pageHtml());
            } else if (path.equals("/manifest.webmanifest")) {
                PhoneSetupServer.send(out, 200, "application/manifest+json", manifest(k));
            } else if (path.equals("/icon.png")) {
                String size = q.get("s");
                PhoneSetupServer.send(out, 200, "image/png", icon("512".equals(size) ? 512 : "180".equals(size) ? 180 : 192));
            } else if (path.equals("/key") && parts[0].equals("POST")) {
                String button = q.get("b");
                boolean hold = "1".equals(q.get("hold"));
                FutureTask<String> press = new FutureTask<>(() -> RemoteKeys.press(app, button == null ? "" : button, hold));
                main.post(press);
                PhoneSetupServer.send(out, 200, "text/plain", press.get(4, TimeUnit.SECONDS));
            } else {
                PhoneSetupServer.send(out, 404, "text/plain", "none");
            }
        } catch (Exception e) {
            AppLog.w("Remote", "Request failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    private String pageHtml() throws IOException {
        try (InputStream in = app.getResources().openRawResource(R.raw.remote)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toString("UTF-8").replace("__KEY__", prefs.remoteKey());
        }
    }

    /**
     * Makes the page an app on the phone's home screen: its name, icon and own full-screen window. (No
     * service worker: browsers allow one only over HTTPS, and without the TV there's nothing to show.)
     * The key goes in the start address, or the saved icon would open to "Scan the code again".
     */
    static String manifest(String key) {
        String icon = "{\"src\":\"/icon.png?s=%1$d&k=" + key + "\",\"sizes\":\"%1$dx%1$d\",\"type\":\"image/png\"}";
        return "{\"id\":\"/\",\"name\":\"Live TV Home remote\",\"short_name\":\"TV remote\",\"start_url\":\"/?k=" + key + "\",\"scope\":\"/\","
                + "\"display\":\"standalone\",\"orientation\":\"portrait\",\"background_color\":\"#0a0a0c\",\"theme_color\":\"#0a0a0c\","
                + "\"icons\":[" + String.format(java.util.Locale.US, icon, 192) + "," + String.format(java.util.Locale.US, icon, 512) + "]}";
    }

    /** The app's own icon as a square PNG. */
    private byte[] icon(int size) {
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bmp);
        c.drawColor(0xFF0A0A0C); // phones fill see-through corners with black or white
        android.graphics.drawable.Drawable d = app.getDrawable(R.drawable.icon);
        // Drawn at its own size and scaled: its TV shape has a fixed size inside the circle.
        int own = d.getIntrinsicWidth();
        c.scale((float) size / own, (float) size / own);
        d.setBounds(0, 0, own, own);
        d.draw(c);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, b);
        return b.toByteArray();
    }
}
