package com.livetvhome.launcher;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Telling an HDHomeRun's JSON from some other device's web page (see HdhrClient.tunerJson). */
public class HdhrClientTest {
    @Test public void aWebPageIsNotATuner() {
        assertTrue(HdhrClient.webPage("<html><head><title>Router</title>"));
        assertTrue(HdhrClient.webPage("\n  <!DOCTYPE html>"));
    }

    @Test public void tunerJsonIsFine() {
        assertFalse(HdhrClient.webPage("{\"DeviceID\":\"1234ABCD\",\"LineupURL\":\"http://10.0.0.5/lineup.json\"}"));
        assertFalse(HdhrClient.webPage("[{\"GuideNumber\":\"2.1\"}]"));
        assertFalse(HdhrClient.webPage(""));
        assertFalse(HdhrClient.webPage(null));
    }
}
