package com.luccisan.serverscanner;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PassiveUdpRttAnalyzerTest {
    private static final long START_NS = 10_000_000_000L;

    @Test
    public void unique64BitEchoesProduceFeasibleMeasurement() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 25; i++) {
            long token = 0x7A31B4C500000000L + i * 7919L;
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payload64(token, 0x11220000 + i), sentAt);
            analyzer.onInbound(reply64(token, 0x55660000 + i), sentAt + 47_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED", result.verdict);
        assertEquals("REPEATED_64_BIT_TX_RX_OFFSET_PAIR", result.basis);
        assertTrue(result.strong64MatchSamples >= 20);
        assertEquals(0, result.strong64DominantTxOffset);
        assertEquals(0, result.strong64DominantRxOffset);
        assertEquals(25, result.strong64DominantPairSamples);
        assertEquals(1.0d, result.strong64DominantPairRatio, 0.0001d);
        assertEquals(47L, result.selectedMedianRttMs);
        assertEquals(47L, result.selectedP95RttMs);
    }

    @Test
    public void aligned32BitEchoesAreAcceptedOnlyAtHigherThreshold() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 55; i++) {
            int token = 0x7135A000 + i * 101;
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payload32(token, i, false), sentAt);
            analyzer.onInbound(payload32(token, i, true), sentAt + 63_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED", result.verdict);
        assertEquals("REPEATED_ALIGNED_32_BIT_TX_RX_OFFSET_PAIR", result.basis);
        assertTrue(result.weak32MatchSamples >= 50);
        assertTrue(result.strong64MatchSamples < 20);
        assertEquals(63L, result.selectedMedianRttMs);
    }

    @Test
    public void repeatedStaticFieldsDoNotCreateFalseRttSamples() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 70; i++) {
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payloadWithStaticHeader(i, false), sentAt);
            analyzer.onInbound(payloadWithStaticHeader(i, true), sentAt + 35_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("NO_STABLE_CORRELATION_PATTERN", result.verdict);
        assertTrue(result.strong64MatchSamples < PassiveUdpRttAnalyzer.STRONG_MIN_MATCHES);
        assertTrue(result.weak32MatchSamples < PassiveUdpRttAnalyzer.WEAK_MIN_MATCHES);
        assertTrue(result.strong64AmbiguousOutboundTokens > 0);
        assertTrue(result.weak32AmbiguousOutboundTokens > 0);
    }

    @Test
    public void stableTokenAtDifferentTxAndRxOffsetsIsReportedPrecisely() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 25; i++) {
            long token = 0x4D21A6B700000000L + i * 104729L;
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payloadAt(token, 5, i, false), sentAt);
            analyzer.onInbound(payloadAt(token, 11, i, true), sentAt + 71_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED", result.verdict);
        assertEquals(5, result.strong64DominantTxOffset);
        assertEquals(11, result.strong64DominantRxOffset);
        assertEquals(25, result.strong64DominantPairSamples);
        assertEquals(71L, result.selectedMedianRttMs);
    }

    @Test
    public void changingTokenFieldPositionDoesNotCreateStableRttCandidate() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 60; i++) {
            long token = 0x3C51D8E900000000L + i * 65537L;
            long sentAt = START_NS + i * 100_000_000L;
            int txOffset = (i % 5) * 3;
            analyzer.onOutbound(payloadAt(token, txOffset, i, false), sentAt);
            analyzer.onInbound(payloadAt(token, 17, i, true), sentAt + 55_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("NO_STABLE_CORRELATION_PATTERN", result.verdict);
        assertTrue(result.strong64PositionSamples >= 20);
        assertTrue(result.strong64DominantPairRatio < PassiveUdpRttAnalyzer.MIN_DOMINANT_OFFSET_RATIO);
    }

    @Test
    public void inboundPacketMatchingMultipleRequestsIsRejectedAsAmbiguous() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        long first = 0x7A31B4C500000111L;
        long second = 0x6B42C5D600000222L;
        analyzer.onOutbound(payload64(first, 0x10203040), START_NS);
        analyzer.onOutbound(payload64(second, 0x50607080), START_NS + 10_000_000L);
        analyzer.onInbound(join(reply64(first, 0x11111111), reply64(second, 0x22222222)),
                START_NS + 80_000_000L);

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals(0, result.strong64MatchSamples);
        assertTrue(result.strong64AmbiguousInboundPackets > 0);
    }

    @Test
    public void unrelatedTrafficAndPacketSpacingNeverBecomeRtt() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        analyzer.onOutbound(payload64(0x7A31B4C500000333L, 0x01020304), START_NS);
        analyzer.onInbound(payload64(0x6B42C5D600000444L, 0x05060708),
                START_NS + 1_500_000_000L);

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals(0, result.strong64MatchSamples);
        assertEquals(0, result.weak32MatchSamples);
        assertEquals("INSUFFICIENT_DATA", result.verdict);
    }

    @Test
    public void expiredRequestCannotBeMatchedLater() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        long token = 0x7A31B4C500000555L;
        analyzer.onOutbound(payload64(token, 0x01020304), START_NS);
        analyzer.onInbound(reply64(token, 0x05060708), START_NS + 6_000_000_000L);

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals(0, result.strong64MatchSamples);
        assertTrue(result.strong64ExpiredRequests > 0);
    }

    @Test
    public void fewerThanRequiredIndependentEchoesRemainInconclusive() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 5; i++) {
            long token = 0x7A31B4C500000666L + i * 313L;
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payload64(token, 0x01020300 + i), sentAt);
            analyzer.onInbound(reply64(token, 0x05060700 + i), sentAt + 40_000_000L);
        }

        assertEquals("INSUFFICIENT_DATA", analyzer.snapshot().verdict);
    }

    @Test
    public void fortyNineAligned32BitEchoesAreNotEnough() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 49; i++) {
            int token = 0x7135A000 + i * 101;
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(payload32(token, i, false), sentAt);
            analyzer.onInbound(payload32(token, i, true), sentAt + 63_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("INSUFFICIENT_DATA", result.verdict);
        assertEquals(49, result.weak32MatchSamples);
    }

    @Test
    public void variableRequestAndResponseLengthsCanStillProduceOnlyAnUnvalidatedPattern() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        for (int i = 0; i < 60; i++) {
            long token = 0x5A41C2D300000000L + i * 65537L;
            long sentAt = START_NS + i * 100_000_000L;
            byte[] request = payloadAtLength(token, 4, 40 + (i % 4), i, false);
            byte[] response = payloadAtLength(token, 12, 52 + (i % 3), i, true);
            analyzer.onOutbound(request, sentAt);
            analyzer.onInbound(response, sentAt + 61_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED", result.verdict);
        assertTrue(result.strong64MatchSamples >= 20);
        assertEquals(4, result.strong64DominantTxOffset);
        assertEquals(12, result.strong64DominantRxOffset);
        // A stable byte pattern across synthetic frames is not protocol semantics.
    }

    @Test
    public void independentRandomFramesDoNotCreateAStableCorrelationPattern() {
        PassiveUdpRttAnalyzer analyzer = new PassiveUdpRttAnalyzer();
        Random outboundRandom = new Random(0x13579BDFL);
        Random inboundRandom = new Random(0x2468ACE0L);
        for (int i = 0; i < 120; i++) {
            byte[] outbound = new byte[96];
            byte[] inbound = new byte[104];
            outboundRandom.nextBytes(outbound);
            inboundRandom.nextBytes(inbound);
            long sentAt = START_NS + i * 100_000_000L;
            analyzer.onOutbound(outbound, sentAt);
            analyzer.onInbound(inbound, sentAt + 40_000_000L);
        }

        PassiveUdpRttAnalyzer.Snapshot result = analyzer.snapshot();
        assertEquals("NO_STABLE_CORRELATION_PATTERN", result.verdict);
        assertEquals(0, result.strong64MatchSamples);
        assertEquals(0, result.weak32MatchSamples);
    }

    private static byte[] payloadAt(long token, int offset, int index, boolean response) {
        byte[] data = new byte[48];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (0x31 + index * 11 + i * 7 + (response ? 0x43 : 0x17));
        }
        ByteBuffer.wrap(data, offset, Long.BYTES).putLong(token);
        return data;
    }

    private static byte[] payloadAtLength(long token, int offset, int length,
                                           int index, boolean response) {
        byte[] data = new byte[length];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (0x21 + index * 13 + i * 9 + (response ? 0x37 : 0x11));
        }
        ByteBuffer.wrap(data, offset, Long.BYTES).putLong(token);
        return data;
    }

    private static byte[] payload64(long token, int suffix) {
        return ByteBuffer.allocate(16).putLong(token).putInt(suffix).putInt(~suffix).array();
    }

    private static byte[] reply64(long token, int suffix) {
        return ByteBuffer.allocate(16).putLong(token).putInt(suffix).putInt(suffix ^ 0x55AA55AA).array();
    }

    private static byte[] payload32(int token, int index, boolean response) {
        byte[] data = new byte[40];
        long seed = 0x51A7D00DL + (response ? 0x31415927L : 0L) + index * 7919L;
        new Random(seed).nextBytes(data);
        ByteBuffer.wrap(data).putInt(token);
        return data;
    }

    private static byte[] payloadWithStaticHeader(int index, boolean response) {
        byte[] data = new byte[40];
        ByteBuffer.wrap(data).putLong(0x1020304050607080L);
        for (int i = 8; i < data.length; i++) {
            data[i] = (byte) ((response ? 0x70 : 0x20) + index * 5 + i * 3);
        }
        return data;
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] out = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, out, first.length, second.length);
        return out;
    }
}
