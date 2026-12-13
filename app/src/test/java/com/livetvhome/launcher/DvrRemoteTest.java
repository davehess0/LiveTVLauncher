package com.livetvhome.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class DvrRemoteTest {
    /** The same signature the DVR makes and checks (remote_test.go TestSignedLinks). */
    @Test public void signedLinksMatchTheDvr() {
        assertEquals("1800003600.kL_Bq6Isao8012cjRczHIuJz", DvrClient.sign("secret", "/live/hdhr-5.1", 1800003600L));
    }

    @Test public void aSignatureIsForOnePath() {
        assertNotEquals(DvrClient.sign("secret", "/live/hdhr-5.1", 1800003600L), DvrClient.sign("secret", "/live/hdhr-7.1", 1800003600L));
    }
}
