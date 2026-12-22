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
 * Passive UDP/6001 token correlation.
 *
 * Payload bytes and token values are never persisted. Tokens exist only in memory for
 * correlation. Even a stable offset pair is reported as a protocol-correlation candidate,
 * not as proof that the undocumented field is a request identifier.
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
    static final double MIN_DOMINANT_OFFSET_RATIO = 0.80d;

    private final TokenMatcher strong = new TokenMatcher(STRONG_TOKEN_BYTES, STRONG_SCAN_BYTES, 1);
    private final TokenMatcher weak = new TokenMatcher(WEAK_TOKEN_BYTES, WEAK_SCAN_BYTES, WEAK_SCAN_STEP);

    void onOutbound(byte[] payload, long nowNs) {
        strong.onOutbound(payload, nowNs);
        weak.onOutbound(payload, nowNs);
    }

    void onInbound(byte[] payload, long nowNs) {
        strong.onInbound(payload, nowNs);
        weak.onInbound(payload, nowNs);
    }

    Snapshot snapshot() {
        boolean enoughPackets = strong.txPackets >= MIN_PACKETS_PER_DIRECTION
                && strong.rxPackets >= MIN_PACKETS_PER_DIRECTION;
        TokenMatcher selected = null;
        String verdict;
        String basis;
        String reason;

        if (strong.hasStableOffsetPair()) {
            selected = strong;
            verdict = "CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED";
            basis = "REPEATED_64_BIT_TX_RX_OFFSET_PAIR";
            reason = "تكررت مطابقة 64-bit الفريدة من زوج مواضع ثابت؛ هذا يثبت نمط ارتباط مرشحاً ولا يثبت معنى الحقل في بروتوكول اللعبة.";
        } else if (weak.hasStableOffsetPair()) {
            selected = weak;
            verdict = "CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED";
            basis = "REPEATED_ALIGNED_32_BIT_TX_RX_OFFSET_PAIR";
            reason = "تكررت مطابقة 32-bit المصطفّة من زوج مواضع ثابت؛ هذا دليل أضعف ويظل مرشح ارتباط لا إثباتاً لبروتوكول اللعبة.";
        } else if (enoughPackets) {
            verdict = "NO_STABLE_CORRELATION_PATTERN";
            basis = "NO_DOMINANT_UNIQUE_OFFSET_PAIR";
            reason = "اكتملت عينة الاتجاهين، لكن لم يتكرر زوج مواضع TX/RX واحد بالحد الكافي؛ لن تُعتمد أرقام RTT.";
        } else {
            verdict = "INSUFFICIENT_DATA";
            basis = "WAITING_FOR_MAPPED_MATCH_TRAFFIC";
            reason = "لم تُجمع بعد 50 حزمة صادرة و50 حزمة واردة على الأقل من مرشح مباراة مرتبط بـ DNS الحالي.";
        }

        return new Snapshot(
                verdict, basis, reason, enoughPackets,
                strong.txPackets, strong.rxPackets,
                strong.matchedPackets, weak.matchedPackets,
                strong.ambiguousOutboundTokens, strong.ambiguousInboundPackets,
                weak.ambiguousOutboundTokens, weak.ambiguousInboundPackets,
                strong.offsetAmbiguousPackets, weak.offsetAmbiguousPackets,
                strong.expiredRequestPackets, weak.expiredRequestPackets,
                strong.pendingTokens.size(), weak.pendingTokens.size(),
                strong.positionSamples(), weak.positionSamples(),
                strong.dominantTxOffset(), strong.dominantRxOffset(),
                strong.dominantPairCount(), strong.dominantPairRatio(),
                weak.dominantTxOffset(), weak.dominantRxOffset(),
                weak.dominantPairCount(), weak.dominantPairRatio(),
                selected == null ? 0L : selected.minRttMs(),
                selected == null ? 0L : selected.medianRttMs(),
                selected == null ? 0L : selected.p95RttMs(),
                selected == null ? 0L : selected.maxRttMs(),
                new LinkedHashMap<>(strong.pairCounts),
                new LinkedHashMap<>(weak.pairCounts));
    }

    static final class Snapshot {
        final String verdict, basis, reason;
        final boolean enoughPackets;
        final int outboundPackets, inboundPackets;
        final int strong64MatchSamples, weak32MatchSamples;
        final int strong64AmbiguousOutboundTokens, strong64AmbiguousInboundPackets;
        final int weak32AmbiguousOutboundTokens, weak32AmbiguousInboundPackets;
        final int strong64OffsetAmbiguousPackets, weak32OffsetAmbiguousPackets;
        final int strong64ExpiredRequests, weak32ExpiredRequests;
        final int strong64PendingTokens, weak32PendingTokens;
        final int strong64PositionSamples, weak32PositionSamples;
        final int strong64DominantTxOffset, strong64DominantRxOffset, strong64DominantPairSamples;
        final double strong64DominantPairRatio;
        final int weak32DominantTxOffset, weak32DominantRxOffset, weak32DominantPairSamples;
        final double weak32DominantPairRatio;
        final long selectedMinRttMs, selectedMedianRttMs, selectedP95RttMs, selectedMaxRttMs;
        final Map<String, Integer> strong64OffsetPairs, weak32OffsetPairs;

        Snapshot(String verdict, String basis, String reason, boolean enoughPackets,
                 int outboundPackets, int inboundPackets, int strong64MatchSamples, int weak32MatchSamples,
                 int strong64AmbiguousOutboundTokens, int strong64AmbiguousInboundPackets,
                 int weak32AmbiguousOutboundTokens, int weak32AmbiguousInboundPackets,
                 int strong64OffsetAmbiguousPackets, int weak32OffsetAmbiguousPackets,
                 int strong64ExpiredRequests, int weak32ExpiredRequests,
                 int strong64PendingTokens, int weak32PendingTokens,
                 int strong64PositionSamples, int weak32PositionSamples,
                 int strong64DominantTxOffset, int strong64DominantRxOffset,
                 int strong64DominantPairSamples, double strong64DominantPairRatio,
                 int weak32DominantTxOffset, int weak32DominantRxOffset,
                 int weak32DominantPairSamples, double weak32DominantPairRatio,
                 long selectedMinRttMs, long selectedMedianRttMs,
                 long selectedP95RttMs, long selectedMaxRttMs,
                 Map<String, Integer> strong64OffsetPairs, Map<String, Integer> weak32OffsetPairs) {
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
            this.strong64OffsetAmbiguousPackets = strong64OffsetAmbiguousPackets;
            this.weak32OffsetAmbiguousPackets = weak32OffsetAmbiguousPackets;
            this.strong64ExpiredRequests = strong64ExpiredRequests;
            this.weak32ExpiredRequests = weak32ExpiredRequests;
            this.strong64PendingTokens = strong64PendingTokens;
            this.weak32PendingTokens = weak32PendingTokens;
            this.strong64PositionSamples = strong64PositionSamples;
            this.weak32PositionSamples = weak32PositionSamples;
            this.strong64DominantTxOffset = strong64DominantTxOffset;
            this.strong64DominantRxOffset = strong64DominantRxOffset;
            this.strong64DominantPairSamples = strong64DominantPairSamples;
            this.strong64DominantPairRatio = strong64DominantPairRatio;
            this.weak32DominantTxOffset = weak32DominantTxOffset;
            this.weak32DominantRxOffset = weak32DominantRxOffset;
            this.weak32DominantPairSamples = weak32DominantPairSamples;
            this.weak32DominantPairRatio = weak32DominantPairRatio;
            this.selectedMinRttMs = selectedMinRttMs;
            this.selectedMedianRttMs = selectedMedianRttMs;
            this.selectedP95RttMs = selectedP95RttMs;
            this.selectedMaxRttMs = selectedMaxRttMs;
            this.strong64OffsetPairs = strong64OffsetPairs;
            this.weak32OffsetPairs = weak32OffsetPairs;
        }
    }

    private static final class PendingToken {
        final long packetId;
        final int txOffset;
        PendingToken(long packetId, int txOffset) {
            this.packetId = packetId;
            this.txOffset = txOffset;
        }
    }

    private static final class TxPacket {
        final long sentAtNs;
        final Set<Long> tokens = new HashSet<>();
        TxPacket(long sentAtNs) { this.sentAtNs = sentAtNs; }
    }

    private static final class TokenHit {
        final long packetId;
        final int txOffset;
        final int rxOffset;
        TokenHit(long packetId, int txOffset, int rxOffset) {
            this.packetId = packetId;
            this.txOffset = txOffset;
            this.rxOffset = rxOffset;
        }
    }

    private static final class TokenMatcher {
        private static final long TOKEN_TTL_NS = 5_000_000_000L;
        private static final int MAX_PENDING_TOKENS = 8192;
        private static final int MAX_RETIRED_TOKENS = 16384;
        private static final int MAX_RTT_SAMPLES = 128;

        final int tokenBytes, scanBytes, scanStep;
        final Map<Long, PendingToken> pendingTokens = new HashMap<>();
        final Map<Long, TxPacket> packets = new LinkedHashMap<>();
        final ArrayDeque<Long> packetOrder = new ArrayDeque<>();
        final LinkedHashSet<Long> retiredTokens = new LinkedHashSet<>();
        final Map<String, Integer> pairCounts = new LinkedHashMap<>();
        final Map<String, ArrayList<Long>> pairRttSamples = new LinkedHashMap<>();
        int txPackets, rxPackets, matchedPackets, ambiguousOutboundTokens;
        int ambiguousInboundPackets, offsetAmbiguousPackets, expiredRequestPackets;

        TokenMatcher(int tokenBytes, int scanBytes, int scanStep) {
            this.tokenBytes = tokenBytes;
            this.scanBytes = scanBytes;
            this.scanStep = scanStep;
        }

        void onOutbound(byte[] payload, long nowNs) {
            if (payload == null) return;
            txPackets++;
            pruneExpired(nowNs);
            Map<Long, Integer> tokens = extractTokens(payload);
            if (tokens.isEmpty()) return;

            long packetId = ++nextPacketId;
            TxPacket packet = new TxPacket(nowNs);
            for (Map.Entry<Long, Integer> entry : tokens.entrySet()) {
                long token = entry.getKey();
                if (entry.getValue() < 0 || retiredTokens.contains(token)) continue;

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
                pendingTokens.put(token, new PendingToken(packetId, entry.getValue()));
            }

            if (!packet.tokens.isEmpty()) {
                packets.put(packetId, packet);
                packetOrder.addLast(packetId);
            }
            enforcePendingLimit();
        }

        private long nextPacketId;

        void onInbound(byte[] payload, long nowNs) {
            if (payload == null) return;
            rxPackets++;
            pruneExpired(nowNs);

            Map<Long, Integer> inboundTokens = extractTokens(payload);
            Map<Long, ArrayList<TokenHit>> hitsByPacket = new HashMap<>();
            for (Map.Entry<Long, Integer> entry : inboundTokens.entrySet()) {
                PendingToken pending = pendingTokens.get(entry.getKey());
                if (pending == null) continue;
                ArrayList<TokenHit> hits = hitsByPacket.get(pending.packetId);
                if (hits == null) {
                    hits = new ArrayList<>();
                    hitsByPacket.put(pending.packetId, hits);
                }
                hits.add(new TokenHit(pending.packetId, pending.txOffset, entry.getValue()));
            }

            if (hitsByPacket.isEmpty()) return;
            if (hitsByPacket.size() > 1) {
                ambiguousInboundPackets++;
                for (Long packetId : hitsByPacket.keySet()) retirePacket(packetId);
                return;
            }

            Long packetId = hitsByPacket.keySet().iterator().next();
            TxPacket packet = packets.get(packetId);
            if (packet == null) return;
            ArrayList<TokenHit> hits = hitsByPacket.get(packetId);
            long elapsedNs = nowNs - packet.sentAtNs;
            if (hits.size() != 1 || hits.get(0).txOffset < 0 || hits.get(0).rxOffset < 0) {
                offsetAmbiguousPackets++;
            } else if (elapsedNs > 0L && elapsedNs <= TOKEN_TTL_NS) {
                TokenHit hit = hits.get(0);
                matchedPackets++;
                String pair = hit.txOffset + ":" + hit.rxOffset;
                pairCounts.put(pair, pairCounts.containsKey(pair) ? pairCounts.get(pair) + 1 : 1);
                ArrayList<Long> samples = pairRttSamples.get(pair);
                if (samples == null) {
                    samples = new ArrayList<>();
                    pairRttSamples.put(pair, samples);
                }
                if (samples.size() >= MAX_RTT_SAMPLES) samples.remove(0);
                samples.add(Math.max(1L, elapsedNs / 1_000_000L));
            }
            retirePacket(packetId);
        }

        private Map<Long, Integer> extractTokens(byte[] payload) {
            Map<Long, Integer> tokens = new HashMap<>();
            int end = Math.min(payload.length, scanBytes);
            if (end < tokenBytes) return tokens;

            for (int offset = 0; offset <= end - tokenBytes; offset += scanStep) {
                long token = 0L;
                for (int i = 0; i < tokenBytes; i++) {
                    token = (token << 8) | (payload[offset + i] & 0xFFL);
                }
                if (isConstantBytePattern(token)) continue;
                Integer previous = tokens.get(token);
                if (previous == null) tokens.put(token, offset);
                else if (previous != offset) tokens.put(token, -1);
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

        boolean hasStableOffsetPair() {
            return dominantPairCount() >= (tokenBytes == STRONG_TOKEN_BYTES
                    ? STRONG_MIN_MATCHES : WEAK_MIN_MATCHES)
                    && dominantPairRatio() >= MIN_DOMINANT_OFFSET_RATIO;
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

        int positionSamples() {
            int total = 0;
            for (Integer count : pairCounts.values()) total += count;
            return total;
        }

        int dominantPairCount() {
            int best = 0;
            for (Integer count : pairCounts.values()) best = Math.max(best, count);
            return best;
        }

        double dominantPairRatio() {
            int total = positionSamples();
            return total == 0 ? 0d : (double) dominantPairCount() / (double) total;
        }

        private String dominantPairKey() {
            String bestKey = null;
            int best = 0;
            for (Map.Entry<String, Integer> entry : pairCounts.entrySet()) {
                if (entry.getValue() > best) {
                    best = entry.getValue();
                    bestKey = entry.getKey();
                }
            }
            return bestKey;
        }

        int dominantTxOffset() {
            String key = dominantPairKey();
            return key == null ? -1 : Integer.parseInt(key.substring(0, key.indexOf(':')));
        }

        int dominantRxOffset() {
            String key = dominantPairKey();
            return key == null ? -1 : Integer.parseInt(key.substring(key.indexOf(':') + 1));
        }

        private ArrayList<Long> selectedSamples() {
            String key = dominantPairKey();
            ArrayList<Long> samples = key == null ? null : pairRttSamples.get(key);
            return samples == null ? new ArrayList<Long>() : samples;
        }

        long minRttMs() {
            ArrayList<Long> samples = selectedSamples();
            return samples.isEmpty() ? 0L : Collections.min(samples);
        }

        long maxRttMs() {
            ArrayList<Long> samples = selectedSamples();
            return samples.isEmpty() ? 0L : Collections.max(samples);
        }

        long medianRttMs() { return percentile(50); }
        long p95RttMs() { return percentile(95); }

        private long percentile(int percent) {
            ArrayList<Long> samples = selectedSamples();
            if (samples.isEmpty()) return 0L;
            ArrayList<Long> sorted = new ArrayList<>(samples);
            Collections.sort(sorted);
            int index = (int) Math.ceil((percent / 100.0) * sorted.size()) - 1;
            index = Math.max(0, Math.min(sorted.size() - 1, index));
            return sorted.get(index);
        }
    }
}
