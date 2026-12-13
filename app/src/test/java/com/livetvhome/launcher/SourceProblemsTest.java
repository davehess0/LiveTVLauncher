package com.livetvhome.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which source failures are the user's setup (warnings) rather than bugs (error reports). */
public class SourceProblemsTest {
    @Test public void unreachableSourcesAreNotBugs() {
        assertTrue(AppLog.unreachable(new java.net.UnknownHostException("no such host")));
        assertTrue(AppLog.unreachable(new java.net.SocketTimeoutException("connect timed out")));
        assertTrue(AppLog.unreachable(new java.net.ConnectException("refused")));
        assertTrue(AppLog.unreachable(new SourceError("HTTP 404 from http://x/list.m3u", 404)));
        assertTrue("wrapped", AppLog.unreachable(new RuntimeException(new java.net.UnknownHostException("x"))));
    }

    @Test public void realBugsStillGetReported() {
        assertFalse(AppLog.unreachable(new NullPointerException()));
        assertFalse(AppLog.unreachable(new java.io.IOException("Not in GZIP format")));
        assertFalse(AppLog.unreachable(new IllegalStateException("oops")));
        assertFalse(AppLog.unreachable(null));
    }

    @Test public void gitHubFilePagesBecomeTheFile() {
        assertEquals("https://raw.githubusercontent.com/someone/lists/main/grouped.m3u",
                IptvClient.rawGithub("https://github.com/someone/lists/blob/main/grouped.m3u"));
        assertEquals("https://raw.githubusercontent.com/someone/lists/main/dir/a.m3u",
                IptvClient.rawGithub("github.com/someone/lists/raw/main/dir/a.m3u"));
        assertEquals("other addresses are left alone", "http://example.com/a.m3u",
                IptvClient.rawGithub("http://example.com/a.m3u"));
        assertEquals("https://github.com/someone/lists", IptvClient.rawGithub("https://github.com/someone/lists"));
    }
}
