package com.livetvhome.launcher;

import android.content.Context;
import android.net.Uri;
import android.widget.FrameLayout;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.util.ArrayList;

/**
 * VLC's playback engine, used when this device can't decode a channel's (or file's) video or audio
 * itself — e.g. MPEG-2 video / AC-3 audio on phones and tablets. VLC brings its own decoders.
 */
final class VlcEngine {
    interface Listener {
        void onPlaying();
        void onBuffering(boolean buffering);
        void onError(String why);
        void onEnded();
    }

    private final LibVLC vlc;
    private final MediaPlayer mp;
    private final VLCVideoLayout layout;
    private boolean wantPlay = true;

    VlcEngine(Context c, FrameLayout parent, int indexInParent, Listener l) {
        this(c, parent, indexInParent, l, false);
    }

    /** overlay: this video sits on top of another one (picture-in-picture), so its surface must draw above it. */
    VlcEngine(Context c, FrameLayout parent, int indexInParent, Listener l, boolean overlay) {
        ArrayList<String> opts = new ArrayList<>();
        opts.add("--network-caching=1200"); // ms of buffer for live streams over the network
        opts.add("--no-stats");
        opts.add("--audio-time-stretch");
        vlc = new LibVLC(c, opts);
        mp = new MediaPlayer(vlc);
        layout = new VLCVideoLayout(c);
        parent.addView(layout, indexInParent, new FrameLayout.LayoutParams(-1, -1));
        mp.attachViews(layout, null, false, false);
        if (overlay) setMediaOverlay(layout); // before the surface is created on the next layout pass
        mp.setEventListener(e -> {
            switch (e.type) {
                case MediaPlayer.Event.Playing: l.onPlaying(); break;
                case MediaPlayer.Event.Buffering: l.onBuffering(e.getBuffering() < 100f); break;
                case MediaPlayer.Event.EncounteredError: l.onError("VLC could not play this stream"); break;
                case MediaPlayer.Event.EndReached: l.onEnded(); break;
                case MediaPlayer.Event.ESAdded: // captions / audio tracks can appear once playing
                    applySubtitles();
                    if (!audioOn) setAudioOn(false); // VLC picks an audio track for itself when one appears
                    break;
                default: break;
            }
        });
    }

    private static void setMediaOverlay(android.view.View v) {
        if (v instanceof android.view.SurfaceView) ((android.view.SurfaceView) v).setZOrderMediaOverlay(true);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) setMediaOverlay(g.getChildAt(i));
        }
    }

    /** The view the video is drawn in (to place / size it). */
    android.view.View view() { return layout; }

    /** Play a URL, optionally starting at a position (files only). */
    void play(String url, long startMs) {
        Media m = new Media(vlc, Uri.parse(url));
        if (startMs > 0) m.addOption(":start-time=" + (startMs / 1000.0));
        mp.setMedia(m);
        m.release();
        wantPlay = true;
        mp.play();
    }

    private boolean wantSubs;

    /** Subtitles / captions on (the first track there is) or off. */
    void setSubtitles(boolean on) {
        wantSubs = on;
        applySubtitles();
    }

    /** True if the current video has any subtitle or caption track. */
    boolean hasSubtitles() {
        MediaPlayer.TrackDescription[] t = mp.getSpuTracks();
        if (t == null) return false;
        for (MediaPlayer.TrackDescription d : t) if (d.id != -1) return true;
        return false;
    }

    private void applySubtitles() {
        try {
            if (!wantSubs) { if (mp.getSpuTrack() != -1) mp.setSpuTrack(-1); return; }
            if (mp.getSpuTrack() != -1) return;
            MediaPlayer.TrackDescription[] t = mp.getSpuTracks();
            if (t == null) return;
            for (MediaPlayer.TrackDescription d : t) if (d.id != -1) { mp.setSpuTrack(d.id); return; }
        } catch (Exception ignored) { }
    }

    /** Silence (for previews). */
    void setMuted(boolean muted) { mp.setVolume(muted ? 0 : 100); }

    private boolean audioOn = true;

    /**
     * Audio track on, or off entirely (for the quiet screen in two-screen mode), so it doesn't hold an
     * audio output of its own next to the main screen's. Tracks appear once playing: call it again then.
     */
    void setAudioOn(boolean on) {
        audioOn = on;
        mp.setVolume(on ? 100 : 0);
        try {
            if (!on) { if (mp.getAudioTrack() != -1) mp.setAudioTrack(-1); return; }
            if (mp.getAudioTrack() != -1) return;
            MediaPlayer.TrackDescription[] t = mp.getAudioTracks();
            if (t == null) return;
            for (MediaPlayer.TrackDescription d : t) if (d.id != -1) { mp.setAudioTrack(d.id); return; }
        } catch (Exception ignored) { }
    }

    boolean wantPlay() { return wantPlay; }
    void setWantPlay(boolean play) {
        wantPlay = play;
        if (play) mp.play(); else mp.pause();
    }
    boolean isPlaying() { return mp.isPlaying(); }
    long timeMs() { return Math.max(0, mp.getTime()); }
    long lengthMs() { return mp.getLength(); }
    void seekTo(long ms) { mp.setTime(Math.max(0, ms)); }

    void release() {
        try { mp.stop(); } catch (Exception ignored) { }
        mp.detachViews();
        mp.release();
        vlc.release();
        if (layout.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) layout.getParent()).removeView(layout);
    }
}
