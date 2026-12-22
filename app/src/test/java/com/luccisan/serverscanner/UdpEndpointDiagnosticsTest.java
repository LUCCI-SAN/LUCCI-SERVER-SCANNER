package com.luccisan.serverscanner;

import org.junit.Test;

import static org.junit.Assert.*;

public class UdpEndpointDiagnosticsTest {
    @Test
    public void recordsEveryPortAndSeparatesLobbyFromMatchDirections() {
        UdpEndpointDiagnostics.beginSession();
        UdpEndpointDiagnostics.record("192.0.2.10", 5111, true, 80, "LOBBY", 1000L, 1_000_000_000L);
        UdpEndpointDiagnostics.record("192.0.2.10", 5111, false, 96, "LOBBY", 1010L, 1_010_000_000L);
        UdpEndpointDiagnostics.record("192.0.2.10", 5111, true, 84, "MATCH", 1020L, 1_020_000_000L);

        UdpEndpointDiagnostics.Stats stats = UdpEndpointDiagnostics.statsForTest("192.0.2.10", 5111);
        assertNotNull(stats);
        assertEquals(2L, stats.txPackets);
        assertEquals(1L, stats.rxPackets);
        assertEquals(1L, stats.lobbyTxPackets);
        assertEquals(1L, stats.matchTxPackets);
        assertEquals(1L, stats.lobbyRxPackets);
        assertEquals(0L, stats.matchRxPackets);
        assertEquals(164L, stats.txBytes);
        assertEquals(96L, stats.rxBytes);
    }

    @Test
    public void capturesPayloadSizeFamiliesAndInterArrivalWithoutCallingThemRtt() {
        UdpEndpointDiagnostics.beginSession();
        UdpEndpointDiagnostics.record("192.0.2.20", 6001, true, 120, "MATCH", 1000L, 1_000_000_000L);
        UdpEndpointDiagnostics.record("192.0.2.20", 6001, true, 128, "MATCH", 1500L, 1_500_000_000L);
        UdpEndpointDiagnostics.record("192.0.2.20", 6001, false, 220, "MATCH", 1510L, 1_510_000_000L);

        UdpEndpointDiagnostics.Stats stats = UdpEndpointDiagnostics.statsForTest("192.0.2.20", 6001);
        assertNotNull(stats);
        assertEquals(Long.valueOf(1L), stats.txSizeHistogram.get(120));
        assertEquals(Long.valueOf(1L), stats.txSizeHistogram.get(128));
        assertEquals(1L, stats.txGapCount);
        assertEquals(500L, stats.txGapMaxMs);
        assertEquals(1L, stats.txGap500msCount);
        assertEquals(0L, stats.rxGapCount);
    }

    @Test
    public void dnsMappingIsScopedToCurrentSession() {
        UdpEndpointDiagnostics.beginSession();
        UdpEndpointDiagnostics.onDnsResolved("obr-frankfurt-act-05.bounty-rush.com", "192.0.2.30");
        UdpEndpointDiagnostics.record("192.0.2.30", 6001, true, 64, "MATCH", 1000L, 1_000_000_000L);
        assertEquals("obr-frankfurt-act-05.bounty-rush.com",
                UdpEndpointDiagnostics.statsForTest("192.0.2.30", 6001).domain);

        UdpEndpointDiagnostics.beginSession();
        UdpEndpointDiagnostics.record("192.0.2.30", 6001, true, 64, "MATCH", 2000L, 2_000_000_000L);
        assertEquals("", UdpEndpointDiagnostics.statsForTest("192.0.2.30", 6001).domain);
    }

    @Test
    public void endpointLimitIsExplicitAndDoesNotSilentlyOverwriteExistingStats() {
        UdpEndpointDiagnostics.beginSession();
        for (int i = 0; i < UdpEndpointDiagnostics.MAX_ENDPOINTS + 1; i++) {
            UdpEndpointDiagnostics.record("198.51.100." + ((i % 250) + 1), i + 1,
                    true, 32, "LOBBY", 1000L + i, 1_000_000_000L + i);
        }
        assertEquals(UdpEndpointDiagnostics.MAX_ENDPOINTS, UdpEndpointDiagnostics.snapshot().optInt("trackedEndpointCount"));
        assertTrue(UdpEndpointDiagnostics.untrackedDatagramsForTest() > 0);
    }
}
