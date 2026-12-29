package com.livetvhome.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

import java.net.InetAddress;

public class PhoneRemoteTest {
    @Test public void onlyTheHomeNetworkGetsIn() throws Exception {
        for (String home : new String[]{"192.168.1.20", "10.0.0.5", "172.16.4.4", "127.0.0.1", "169.254.3.3"})
            assertTrue(home, RemoteServer.isHome(InetAddress.getByName(home)));
        for (String outside : new String[]{"8.8.8.8", "172.32.0.1", "2001:4860:4860::8888"})
            assertFalse(outside, RemoteServer.isHome(InetAddress.getByName(outside)));
    }

    @Test public void savedAppOpensWithItsKey() {
        String m = RemoteServer.manifest("a-b_c123");
        assertTrue(m, m.contains("\"start_url\":\"/?k=a-b_c123\""));
        assertTrue(m, m.contains("\"src\":\"/icon.png?s=512&k=a-b_c123\",\"sizes\":\"512x512\""));
    }

    @Test public void otherAppsGetOnlyWhatAndroidAllows() {
        assertNotEquals(0, RemoteKeys.globalAction(KeyEvent.KEYCODE_BACK, 30));
        assertEquals(0, RemoteKeys.globalAction(KeyEvent.KEYCODE_DPAD_UP, 30)); // the Shield: Android 11
        assertNotEquals(0, RemoteKeys.globalAction(KeyEvent.KEYCODE_DPAD_UP, 33));
        assertEquals(0, RemoteKeys.globalAction(KeyEvent.KEYCODE_GUIDE, 33));
    }
}
