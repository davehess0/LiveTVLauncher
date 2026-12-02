package com.dave.livetvlauncher;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How the player handles playback errors (see PlayerActivity.onPlayerError). */
public class PlayerErrorsTest {
    private static final int IO_UNSPECIFIED = 2000, PARSING_CONTAINER_UNSUPPORTED = 3003, DECODING_FAILED = 4003;

    @Test public void damagedRecordingIsAReaderCrash() {
        // ExoPlayer's AC-3 reader on a damaged frame: "Unexpected ArrayIndexOutOfBoundsException".
        Throwable crash = new androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException(
                new ArrayIndexOutOfBoundsException("length=3; index=3"));
        assertTrue(PlayerActivity.readerCrash(IO_UNSPECIFIED, crash));
        assertTrue(PlayerActivity.readerCrash(PARSING_CONTAINER_UNSUPPORTED, null));
        assertFalse(PlayerActivity.readerCrash(IO_UNSPECIFIED, new java.io.IOException("connection reset")));
    }

    @Test public void aRecordingThatCrashesTheReaderGoesToVlc() {
        assertTrue(PlayerActivity.recovers(true, false, true, 0, false));
        assertTrue(PlayerActivity.recovers(true, true, false, 0, false));
        assertFalse("a video that fails any other way can't play", PlayerActivity.recovers(true, false, false, 0, false));
    }

    @Test public void liveTvRetunesTwiceBeforeItsAnError() {
        // Tunarr's channel not sending yet: retuned (a warning), and only the third failure is an error.
        assertTrue(PlayerActivity.recovers(false, false, true, 0, false));
        assertTrue(PlayerActivity.recovers(false, false, true, 1, false));
        assertFalse(PlayerActivity.recovers(false, false, true, 2, false));
        assertTrue(PlayerActivity.recovers(false, true, false, 2, false));
        assertTrue(PlayerActivity.recovers(false, false, false, 2, true));
    }
}
