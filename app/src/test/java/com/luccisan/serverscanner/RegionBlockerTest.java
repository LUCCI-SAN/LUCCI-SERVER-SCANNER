package com.luccisan.serverscanner;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RegionBlockerTest {
    @Test public void blocksOnlyOtherKnownRegionsWhenEnabled() {
        RegionBlocker.beginSession();
        RegionBlocker.onDnsResolved("obr-oregon-act-03.bounty-rush.com", "192.0.2.1");
        RegionBlocker.onDnsResolved("obr-frankfurt-act-01.bounty-rush.com", "192.0.2.2");
        RegionBlocker.onDnsResolved("obr-sydney-act-01.bounty-rush.com", "192.0.2.3");

        RegionBlocker.configure(false, "frankfurt");
        assertFalse(RegionBlocker.shouldDrop("192.0.2.1", 6001));

        RegionBlocker.configure(true, "frankfurt");
        assertTrue(RegionBlocker.shouldDrop("192.0.2.1", 6001));
        assertTrue(RegionBlocker.shouldDrop("192.0.2.1", 5111));
        assertFalse(RegionBlocker.shouldDrop("192.0.2.1", 443));
        assertTrue(RegionBlocker.shouldDropTcp("192.0.2.1", 5000));
        assertTrue(RegionBlocker.shouldDropTcp("192.0.2.1", 5001));
        assertFalse(RegionBlocker.shouldDropTcp("192.0.2.1", 443));
        assertFalse(RegionBlocker.shouldDropTcp("192.0.2.2", 5000));
        assertFalse(RegionBlocker.shouldDrop("192.0.2.2", 6001));
        assertFalse(RegionBlocker.shouldDrop("192.0.2.3", 6001));
        assertFalse(RegionBlocker.shouldDrop("192.0.2.9", 6001));
        RegionBlocker.configure(false, "frankfurt");
    }
}
