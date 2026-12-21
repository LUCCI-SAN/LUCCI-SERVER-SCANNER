package com.luccisan.serverscanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Passive request/response correlation for the OPBR UDP/6001 stream.
 *
 * The scanner never sends data, changes packets, or stores payload bytes. It keeps only
 * transient token fingerprints and timestamps. A result is a strong correlation candidate,
 * not proof of undocumented game-protocol semantics.
 */
final class PassiveUdpRttAnalyzer {
    static final int MIN_PACKETS_PER_DIRECTION = 50;
    static final int STRONG_TOKEN_BYTES = 8;
    static final int STRONG_MIN_MATCHES = 20;
    static final int STRONG_SCAN_BYTES = 256;
    static final int WEAK_TOKEN_BYTES = 4;
    static final int WEAK_MIN_MATCHES = 50;
    static final int WEAK_SCAN_BYTES = 64;
    static final int WEAK_SCAN_STEP = 4;

    private final TokenMatcher strong = new TokenMatcher(
            STRONG_TOKEN_BYTES, STRONG_SCAN_BYTES, 1);
    private final TokenMatcher weak = new TokenMatcher(
            WEAK_TOKEN_BYTES, WEAK_SCAN_BYTES, WEAK_SCAN_STEP);

    void onOutbound(byte[] payload, long nowNs) {
        strong.onOutbound(payload, nowNs);
        weak.onOutbound(payload, nowNs);
    }

    void onInbound(byte[] payload, long nowNs) {
        strong.onInbound(payload, nowNs);
        weak.onInbound(payload, nowNs);
    }

    Snapshot snapshot() {
        int strongSamples = strong.matchedPackets;
        int weakSamples = weak.matchedPackets;
        boolean enoughPackets = strong.txPackets >= MIN_PACKETS_PER_DIRECTION
                && strong.rxPackets >= MIN_PACKETS_PER_DIRECTION;

        String verdict;
        String basis;
        String reason;
        TokenMatcher selected = null;

        if (strongSamples >= STRONG_MIN_MATCHES) {
            verdict = "MEASUREMENT_FEASIBLE";
            basis = "UNIQUE_64_BIT_TOKEN_ECHO";
            reason = "تم رصد 20 استجابة على الأقل مرتبطة على نحو أحادي بمعرفات 64-bit فريدة.";
            selected = strong;
        } else if (weakSamples >= WEAK_MIN_MATCHES) {
            verdict = "MEASUREMENT_FEASIBLE";
            basis = "UNIQUE_ALIGNED_32_BIT_TOKEN_ECHO";
            reason = "تم رصد 50 استجابة على الأقل مرتبطة على نحو أحادي بمعرفات 32-bit مصطفّة؛ هذا مسار أضعف من فحص 64-bit.";
            selected = weak;
        } else if (enoughPackets) {
            verdict = "MEASUREMENT_NOT_FEASIBLE";
            basis = "NO_RELIABLE_PASSIVE_TOKEN_CORRELATION";
            reason = "اكتملت عينة الحركة المطلوبة في الاتجاهين، لكن عدد المطابقات الفريدة أقل من عتبة الاعتماد.";
        } else {
            verdict = "INSUFFICIENT_DATA";
            basis = "WAITING_FOR_MAPPED_MATCH_TRAFFIC";
            reason = "لم تُجمع بعد 50 حزمة صادرة و50 حزمة واردة على الأقل من مرشح خادم مباراة مرتبط بـ DNS الحالي.";
        }

        long min = selected == null ? 0L : selected.minRttMs();
        long median = selected == null ? 0L : selected.medianRttMs();
        long p95 = selected == null ? 0L : selected.p95RttMs();
        long max = selected == null ? 0L : selected.maxRttMs();

        return new Snapshot(
                verdict, basis, reason, enoughPackets,
                strong.txPackets, strong.rxPackets,
                strongSamples, weakSamples,
                strong.ambiguousOutboundTokens, strong.ambiguousInboundPackets,
                weak.ambiguousOutboundTokens, weak.ambiguousInboundPackets,
                strong.expiredRequestPackets, weak.expiredRequestPackets,
                strong.pendingTokens.size(), weak.pendingTokens.size(),
                min, median, p95, max);
    }

    static final class Snapshot {
        final String verdict;
        final String basis;
        final String reason;
        final boolean enoughPackets;
        final int outboundPackets;
        final int inboundPackets;
        final int strong64MatchSamples;
        final int weak32MatchSamples;
        final int strong64AmbiguousOutboundTokens;
        final int strong64AmbiguousInboundPackets;
        final int weak32AmbiguousOutboundTokens;
        final int weak32AmbiguousInboundPackets;
        final int strong64ExpiredRequests;
        final int weak32ExpiredRequests;
        final int strong64PendingTokens;
        final int weak32PendingTokens;
        final long selectedMinRttMs;
        final long selectedMedianRttMs;
        final long selectedP95RttMs;
        final long selectedMaxRttMs;

        Snapshot(String verdict, String basis, String reason, boolean enoughPackets,
                 int outboundPackets, int inboundPackets,
                 int strong64MatchSamples, int weak32MatchSamples,
                 int strong64AmbiguousOutboundTokens, int strong64AmbiguousInboundPackets,
                 int weak32AmbiguousOutboundTokens, int weak32AmbiguousInboundPackets,
                 int strong64ExpiredRequests, int weak32ExpiredRequests,
                 int strong64PendingTokens, int weak32PendingTokens,
                 long selectedMinRttMs, long selectedMedianRttMs,
                 long selectedP95RttMs, long selectedMaxRttMs) {
            this.verdict = verdict;
            this.basis = basis;
            this.reason = reason;
            this.enoughPackets = enoughPackets;
            this.outboundPackets = outboundPackets;
            this.inboundPackets = inboundPackets;
            this.strong64MatchSamples = strong64MatchSamples;
            this.weak32MatchSamples = weak32MatchSamples;
            this.strong64AmbiguousOutboundTokens = strong64AmbiguousOutboundTokens;
            this.strong64AmbiguousInboundPackets = strong64AmbiguousInboundPackets;
            this.weak32AmbiguousOutboundTokens = weak32AmbiguousOutboundTokens;
            this.weak32AmbiguousInboundPackets = weak32AmbiguousInboundPackets;
            this.strong64ExpiredRequests = strong64ExpiredRequests;
            this.weak32ExpiredRequests = weak32ExpiredRequests;
            this.strong64PendingTokens = strong64PendingTokens;
            this.weak32PendingTokens = weak32PendingTokens;
            this.selectedMinRttMs = selectedMinRttMs;
            this.selectedMedianRttMs = selectedMedianRttMs;
            this.selectedP95RttMs = selectedP95RttMs;
            this.selectedMaxRttMs = selectedMaxRttMs;
        }
    }

    private static final class PendingToken {
        final long packetId;
        PendingToken(long packetId) { this.packetId = packetId; }
    }

    private static final class TxPacket {
        final long sentAtNs;
        final Set<Long> tokens = new HashSet<>();
        TxPacket(long sentAtNs) { this.sentAtNs = sentAtNs; }
    }

    /**
     * A separate matcher is used for each token width. The 4-byte scan is deliberately
     * restricted to aligned fields and requires more matches to reduce random collisions.
     */
    private static final class TokenMatcher {
        private static final long TOKEN_TTL_NS = 5_000_000_000L;
        private static final int MAX_PENDING_TOKENS = 8192;
        private static final int MAX_RETIRED_TOKENS = 16384;
        private static final int MAX_RTT_SAMPLES = 128;

        final int tokenBytes;
        final int scanBytes;
        final int scanStep;
        final Map<Long, PendingToken> pendingTokens = new HashMap<>();
        final Map<Long, TxPacket> packets = new LinkedHashMap<>();
        final ArrayDeque<Long> packetOrder = new ArrayDeque<>();
        final LinkedHashSet<Long> retiredTokens = new LinkedHashSet<>();
        final ArrayList<Long> rttSamples = new ArrayList<>();

        long nextPacketId;
        int txPackets;
        int rxPackets;
        int matchedPackets;
        int ambiguousOutboundTokens;
        int ambiguousInboundPackets;
        int expiredRequestPackets;

        TokenMatcher(int tokenBytes, int scanBytes, int scanStep) {
            this.tokenBytes = tokenBytes;
            this.scanBytes = scanBytes;
            this.scanStep = scanStep;
        }

        void onOutbound(byte[] payload, long nowNs) {
            if (payload == null) return;
            txPackets++;
            pruneExpired(nowNs);
            Set<Long> tokens = extractTokens(payload);
            if (tokens.isEmpty()) return;

            long packetId = ++nextPacketId;
            TxPacket packet = new TxPacket(nowNs);
            for (Long token : tokens) {
                if (retiredTokens.contains(token)) continue;

                PendingToken previous = pendingTokens.remove(token);
                if (previous != null) {
                    TxPacket previousPacket = packets.get(previous.packetId);
                    if (previousPacket != null) {
                        previousPacket.tokens.remove(token);
                        if (previousPacket.tokens.isEmpty()) packets.remove(previous.packetId);
                    }
                    rememberRetired(token);
                    ambiguousOutboundTokens++;
                    continue;
                }

                packet.tokens.add(token);
                pendingTokens.put(token, new PendingToken(packetId));
            }

            if (!packet.tokens.isEmpty()) {
                packets.put(packetId, packet);
                packetOrder.addLast(packetId);
            }
            enforcePendingLimit();
        }

        void onInbound(byte[] payload, long nowNs) {
            if (payload == null) return;
            rxPackets++;
            pruneExpired(nowNs);

            Set<Long> responsePacketIds = new HashSet<>();
            for (Long token : extractTokens(payload)) {
                PendingToken pending = pendingTokens.get(token);
                if (pending != null) responsePacketIds.add(pending.packetId);
            }

            if (responsePacketIds.isEmpty()) return;
            if (responsePacketIds.size() > 1) {
                ambiguousInboundPackets++;
                for (Long packetId : responsePacketIds) retirePacket(packetId);
                return;
            }

            long packetId = responsePacketIds.iterator().next();
            TxPacket packet = packets.get(packetId);
            if (packet == null) return;
            long elapsedNs = nowNs - packet.sentAtNs;
            if (elapsedNs > 0L && elapsedNs <= TOKEN_TTL_NS) {
                long elapsedMs = Math.max(1L, elapsedNs / 1_000_000L);
                matchedPackets++;
                if (rttSamples.size() >= MAX_RTT_SAMPLES) rttSamples.remove(0);
                rttSamples.add(elapsedMs);
            }
            retirePacket(packetId);
        }

        private Set<Long> extractTokens(byte[] payload) {
            Set<Long> tokens = new HashSet<>();
            int end = Math.min(payload.length, scanBytes);
            if (end < tokenBytes) return tokens;

            for (int offset = 0; offset <= end - tokenBytes; offset += scanStep) {
                long token = 0L;
                for (int i = 0; i < tokenBytes; i++) {
                    token = (token << 8) | (payload[offset + i] & 0xFFL);
                }
                if (!isConstantBytePattern(token)) tokens.add(token);
            }
            return tokens;
        }

        private boolean isConstantBytePattern(long token) {
            int first = (int) (token & 0xFFL);
            for (int i = 1; i < tokenBytes; i++) {
                int current = (int) ((token >>> (i * 8)) & 0xFFL);
                if (current != first) return false;
            }
            return true;
        }

        private void pruneExpired(long nowNs) {
            while (!packetOrder.isEmpty()) {
                long packetId = packetOrder.peekFirst();
                TxPacket packet = packets.get(packetId);
                if (packet == null) {
                    packetOrder.removeFirst();
                    continue;
                }
                if (nowNs - packet.sentAtNs <= TOKEN_TTL_NS) break;
                packetOrder.removeFirst();
                expiredRequestPackets++;
                retirePacket(packetId);
            }
        }

        private void enforcePendingLimit() {
            while (pendingTokens.size() > MAX_PENDING_TOKENS && !packetOrder.isEmpty()) {
                long packetId = packetOrder.removeFirst();
                if (packets.containsKey(packetId)) {
                    expiredRequestPackets++;
                    retirePacket(packetId);
                }
            }
        }

        private void retirePacket(long packetId) {
            TxPacket packet = packets.remove(packetId);
            if (packet == null) return;
            for (Long token : packet.tokens) {
                PendingToken pending = pendingTokens.get(token);
                if (pending != null && pending.packetId == packetId) pendingTokens.remove(token);
                rememberRetired(token);
            }
        }

        private void rememberRetired(long token) {
            retiredTokens.add(token);
            while (retiredTokens.size() > MAX_RETIRED_TOKENS) {
                Iterator<Long> iterator = retiredTokens.iterator();
                if (!iterator.hasNext()) break;
                iterator.next();
                iterator.remove();
            }
        }

        long minRttMs() {
            if (rttSamples.isEmpty()) return 0L;
            return Collections.min(rttSamples);
        }

        long maxRttMs() {
            if (rttSamples.isEmpty()) return 0L;
            return Collections.max(rttSamples);
        }

        long medianRttMs() { return percentile(50); }
        long p95RttMs() { return percentile(95); }

        private long percentile(int percent) {
            if (rttSamples.isEmpty()) return 0L;
            ArrayList<Long> sorted = new ArrayList<>(rttSamples);
            Collections.sort(sorted);
            int index = (int) Math.ceil((percent / 100.0) * sorted.size()) - 1;
            index = Math.max(0, Math.min(sorted.size() - 1, index));
            return sorted.get(index);
        }
    }
}
