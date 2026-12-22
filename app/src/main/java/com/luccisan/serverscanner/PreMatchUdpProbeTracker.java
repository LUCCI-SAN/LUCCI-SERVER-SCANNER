package com.luccisan.serverscanner;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.zip.CRC32;

/**
 * Passive, current-session observation of UDP/5111 and UDP/6001 traffic across all recorded phases.
 * It shares the relay datagram callback with the general traffic recorder.
 * It records match-phase directional silence intervals; it never sends probes, drops packets, or stores payload contents.
 */
final class PreMatchUdpProbeTracker {
    private static final String PREFS = "lucci_prematch_udp_probe";
    private static final int TARGET_PORT = 5111;
    private static final int MATCH_PORT = 6001;
    private static final int MAX_ENDPOINTS = 32;
    private static final int MAX_INTERVAL_SAMPLES = 256;
    private static final int MAX_RTT_SAMPLES = 128;
    private static final int MAX_PENDING_TOTAL = 256;
    private static final long PENDING_TTL_NS = 4_000_000_000L;
    private static final int MAX_PENDING_PER_SIGNATURE = 8;
    private static final long FLUSH_INTERVAL_NS = 1_500_000_000L;

    private static final Object LOCK = new Object();
    private static final Map<String, EndpointStats> ENDPOINTS = new LinkedHashMap<>();
    private static final Map<String, String> CURRENT_SESSION_DOMAINS = new LinkedHashMap<>();
    private static long lastFlushNs;
    private static int pendingTotal;

    private PreMatchUdpProbeTracker() {}

    private static final class Pending {
        final long sentAtNs;
        Pending(long sentAtNs) { this.sentAtNs = sentAtNs; }
    }

    private static final class EndpointStats {
        final String ip;
        final int port;
        String domain = "";
        final PassiveUdpRttAnalyzer passiveRttAnalyzer = new PassiveUdpRttAnalyzer();
        long firstSeenMs;
        long lastSeenMs;
        long firstTxMs;
        long firstRxMs;
        long lastTxNs;
        long lastRxNs;
        String lastTxPhase = "";
        String lastRxPhase = "";
        long rxStall500Count;
        long rxStall1000Count;
        long rxStallWithTxActivityCount;
        long rxStallWithoutTxActivityCount;
        long rxStallMaxMs;
        long txStall500Count;
        long txStall1000Count;
        long txStallWithRxActivityCount;
        long txStallWithoutRxActivityCount;
        long txStallMaxMs;
        long txPackets;
        long rxPackets;
        long lobbyTxPackets;
        long lobbyRxPackets;
        long matchTxPackets;
        long matchRxPackets;
        String firstPhase = "";
        String lastPhase = "";
        long txBytes;
        long rxBytes;
        int txMinBytes = Integer.MAX_VALUE;
        int txMaxBytes;
        int rxMinBytes = Integer.MAX_VALUE;
        int rxMaxBytes;
        final ArrayList<Long> txGapsMs = new ArrayList<>();
        final ArrayList<Long> rxGapsMs = new ArrayList<>();
        final ArrayList<Long> payloadFingerprintReturnMs = new ArrayList<>();
        final Map<String, ArrayDeque<Pending>> pendingBySignature = new LinkedHashMap<>();

        EndpointStats(String ip, int port, long nowMs) {
            this.ip = ip;
            this.port = port;
            firstSeenMs = nowMs;
            lastSeenMs = nowMs;
        }
    }

    static void beginSession(Context context) {
        synchronized (LOCK) {
            ENDPOINTS.clear();
            CURRENT_SESSION_DOMAINS.clear();
            pendingTotal = 0;
            lastFlushNs = 0L;
            if (context != null) {
                JSONObject initial = emptySnapshot();
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("snapshot", initial.toString())
                        .putLong("started_at", System.currentTimeMillis())
                        .apply();
            }
        }
    }

    static void onDnsResolved(String domain, String ip) {
        if (domain == null || ip == null || !MatchServerTracker.isMatchDomain(domain)) return;
        String normalizedIp = ip.trim();
        String normalizedDomain = domain.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalizedIp.isEmpty()) return;
        synchronized (LOCK) {
            CURRENT_SESSION_DOMAINS.put(normalizedIp, normalizedDomain);
            for (EndpointStats stats : ENDPOINTS.values()) {
                if (normalizedIp.equals(stats.ip)) stats.domain = normalizedDomain;
            }
        }
    }

    static void onDatagram(Context context, String address, int port,
                           boolean outbound, byte[] payload) {
        if (context == null || address == null
                || (port != TARGET_PORT && port != MATCH_PORT) || payload == null) return;
        String phase = ObservedTrafficStore.getPhase(context);
        if (!"MATCH".equals(phase)) phase = "LOBBY";

        long nowNs = SystemClock.elapsedRealtimeNanos();
        long nowMs = System.currentTimeMillis();
        String ip = address.trim();
        if (ip.isEmpty()) return;

        synchronized (LOCK) {
            String endpointKey = ip + ":" + port;
            EndpointStats stats = ENDPOINTS.get(endpointKey);
            if (stats == null) {
                if (ENDPOINTS.size() >= MAX_ENDPOINTS) return;
                stats = new EndpointStats(ip, port, nowMs);
                ENDPOINTS.put(endpointKey, stats);
            }
            String mappedDomain = CURRENT_SESSION_DOMAINS.get(ip);
            if (mappedDomain != null) stats.domain = mappedDomain;
            stats.lastSeenMs = nowMs;
            if (stats.firstPhase.isEmpty()) stats.firstPhase = phase;
            stats.lastPhase = phase;

            if (outbound) {
                if ("MATCH".equals(phase)) stats.matchTxPackets++;
                else stats.lobbyTxPackets++;
                stats.txPackets++;
                stats.txBytes += payload.length;
                stats.txMinBytes = Math.min(stats.txMinBytes, payload.length);
                stats.txMaxBytes = Math.max(stats.txMaxBytes, payload.length);
                if (stats.firstTxMs == 0L) stats.firstTxMs = nowMs;
                if ("MATCH".equals(phase) && "MATCH".equals(stats.lastTxPhase)
                        && stats.lastTxNs > 0L) {
                    long gapMs = (nowNs - stats.lastTxNs) / 1_000_000L;
                    if (gapMs >= 500L) {
                        stats.txStall500Count++;
                        stats.txStallMaxMs = Math.max(stats.txStallMaxMs, gapMs);
                        if (stats.lastRxNs > stats.lastTxNs) stats.txStallWithRxActivityCount++;
                        else stats.txStallWithoutRxActivityCount++;
                    }
                    if (gapMs >= 1000L) stats.txStall1000Count++;
                }
                addGap(stats.txGapsMs, stats.lastTxNs, nowNs);
                stats.lastTxNs = nowNs;
                stats.lastTxPhase = phase;
                addPending(stats, payloadFingerprint(payload), nowNs);
            } else {
                if ("MATCH".equals(phase)) stats.matchRxPackets++;
                else stats.lobbyRxPackets++;
                stats.rxPackets++;
                stats.rxBytes += payload.length;
                stats.rxMinBytes = Math.min(stats.rxMinBytes, payload.length);
                stats.rxMaxBytes = Math.max(stats.rxMaxBytes, payload.length);
                if (stats.firstRxMs == 0L) stats.firstRxMs = nowMs;
                if ("MATCH".equals(phase) && "MATCH".equals(stats.lastRxPhase)
                        && stats.lastRxNs > 0L) {
                    long gapMs = (nowNs - stats.lastRxNs) / 1_000_000L;
                    if (gapMs >= 500L) {
                        stats.rxStall500Count++;
                        stats.rxStallMaxMs = Math.max(stats.rxStallMaxMs, gapMs);
                        if (stats.lastTxNs > stats.lastRxNs) stats.rxStallWithTxActivityCount++;
                        else stats.rxStallWithoutTxActivityCount++;
                    }
                    if (gapMs >= 1000L) stats.rxStall1000Count++;
                }
                addGap(stats.rxGapsMs, stats.lastRxNs, nowNs);
                stats.lastRxNs = nowNs;
                stats.lastRxPhase = phase;
                matchPayloadFingerprint(stats, payloadFingerprint(payload), nowNs);
            }
            if (port == MATCH_PORT && "MATCH".equals(phase)
                    && MatchServerTracker.isMatchDomain(stats.domain)) {
                if (outbound) stats.passiveRttAnalyzer.onOutbound(payload, nowNs);
                else stats.passiveRttAnalyzer.onInbound(payload, nowNs);
            }
        }
    }

    private static void addGap(ArrayList<Long> samples, long previousNs, long nowNs) {
        if (previousNs <= 0L || nowNs <= previousNs) return;
        long millis = (nowNs - previousNs) / 1_000_000L;
        if (samples.size() >= MAX_INTERVAL_SAMPLES) samples.remove(0);
        samples.add(millis);
    }

    private static String payloadFingerprint(byte[] payload) {
        CRC32 crc = new CRC32();
        crc.update(payload, 0, payload.length);
        return payload.length + ":" + Long.toHexString(crc.getValue());
    }

    private static void addPending(EndpointStats stats, String signature, long nowNs) {
        prunePending(stats, nowNs);
        ArrayDeque<Pending> queue = stats.pendingBySignature.get(signature);
        if (queue == null) {
            queue = new ArrayDeque<>();
            stats.pendingBySignature.put(signature, queue);
        }
        if (queue.size() >= MAX_PENDING_PER_SIGNATURE) {
            queue.removeFirst();
            pendingTotal = Math.max(0, pendingTotal - 1);
        }
        queue.addLast(new Pending(nowNs));
        pendingTotal++;
        while (pendingTotal > MAX_PENDING_TOTAL) {
            boolean removed = false;
            Iterator<Map.Entry<String, ArrayDeque<Pending>>> iterator =
                    stats.pendingBySignature.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, ArrayDeque<Pending>> entry = iterator.next();
                if (!entry.getValue().isEmpty()) {
                    entry.getValue().removeFirst();
                    pendingTotal--;
                    if (entry.getValue().isEmpty()) iterator.remove();
                    removed = true;
                    break;
                }
            }
            if (!removed) break;
        }
    }

    private static void prunePending(EndpointStats stats, long nowNs) {
        Iterator<Map.Entry<String, ArrayDeque<Pending>>> iterator =
                stats.pendingBySignature.entrySet().iterator();
        while (iterator.hasNext()) {
            ArrayDeque<Pending> queue = iterator.next().getValue();
            while (!queue.isEmpty() && nowNs - queue.peekFirst().sentAtNs > PENDING_TTL_NS) {
                queue.removeFirst();
                pendingTotal = Math.max(0, pendingTotal - 1);
            }
            if (queue.isEmpty()) iterator.remove();
        }
    }

    private static void matchPayloadFingerprint(EndpointStats stats, String signature, long nowNs) {
        prunePending(stats, nowNs);
        Queue<Pending> queue = stats.pendingBySignature.get(signature);
        if (queue == null || queue.isEmpty()) return;
        Pending pending = queue.remove();
        pendingTotal = Math.max(0, pendingTotal - 1);
        if (queue.isEmpty()) stats.pendingBySignature.remove(signature);
        long elapsedMs = (nowNs - pending.sentAtNs) / 1_000_000L;
        if (elapsedMs < 0L || elapsedMs > PENDING_TTL_NS / 1_000_000L) return;
        if (stats.payloadFingerprintReturnMs.size() >= MAX_RTT_SAMPLES) {
            stats.payloadFingerprintReturnMs.remove(0);
        }
        stats.payloadFingerprintReturnMs.add(elapsedMs);
    }

    static void flush(Context context) {
        if (context == null) return;
        long nowNs = SystemClock.elapsedRealtimeNanos();
        synchronized (LOCK) {
            if (lastFlushNs != 0L && nowNs - lastFlushNs < FLUSH_INTERVAL_NS) return;
            lastFlushNs = nowNs;
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("snapshot", buildSnapshotLocked().toString())
                    .apply();
        }
    }

    static JSONObject snapshot(Context context) {
        synchronized (LOCK) {
            if (!ENDPOINTS.isEmpty()) return buildSnapshotLocked();
            if (context != null) {
                String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getString("snapshot", "");
                if (!raw.isEmpty()) {
                    try { return new JSONObject(raw); }
                    catch (JSONException ignored) { }
                }
            }
            return emptySnapshot();
        }
    }

    private static JSONObject emptySnapshot() {
        JSONObject result = new JSONObject();
        try {
            result.put("port", TARGET_PORT);
            result.put("ports", new JSONArray().put(TARGET_PORT).put(MATCH_PORT));
            result.put("mode", "PASSIVE_CURRENT_SESSION_ALL_PHASES");
            result.put("phaseAccounting", "LOBBY_AND_MATCH_COUNTERS_PER_ENDPOINT");
            result.put("status", "NO_UDP_5111_OR_6001_OBSERVED");
            result.put("note", "رصد سلبي لـ UDP/5111 وUDP/6001 فقط. لا تُرسل حزم اختبار ولا يُحجب أي اتصال. فواصل الحزم ليست Ping؛ وتطابق بصمة CRC32 مع طول الحزمة مجرد مرشح زمني، وليس تطابق حمولة مؤكداً أو RTT مثبتاً.");
            result.put("endpoints", new JSONArray());
        } catch (JSONException ignored) { }
        return result;
    }

    private static JSONObject buildSnapshotLocked() {
        JSONObject result = new JSONObject();
        JSONArray endpoints = new JSONArray();
        try {
            result.put("port", TARGET_PORT);
            result.put("mode", "PASSIVE_CURRENT_SESSION_ALL_PHASES");
            result.put("status", ENDPOINTS.isEmpty()
                    ? "NO_UDP_5111_OR_6001_OBSERVED" : "UDP_5111_OR_6001_TRAFFIC_OBSERVED");
            result.put("ports", new JSONArray().put(TARGET_PORT).put(MATCH_PORT));
            result.put("note", "رصد سلبي لـ UDP/5111 وUDP/6001 فقط. لا تُرسل حزم اختبار ولا يُحجب أي اتصال. فواصل الحزم تقيس الإيقاع فقط وليست Ping. تطابق بصمة CRC32 مع طول الحزمة مرشح زمني فقط، وقد يحدث تصادم؛ وليس RTT مثبتاً لبروتوكول اللعبة.");
            for (EndpointStats stats : ENDPOINTS.values()) {
                JSONObject item = new JSONObject();
                item.put("ip", stats.ip);
                item.put("domain", stats.domain);
                item.put("port", stats.port);
                item.put("txPackets", stats.txPackets);
                item.put("rxPackets", stats.rxPackets);
                item.put("lobbyTxPackets", stats.lobbyTxPackets);
                item.put("lobbyRxPackets", stats.lobbyRxPackets);
                item.put("matchTxPackets", stats.matchTxPackets);
                item.put("matchRxPackets", stats.matchRxPackets);
                item.put("firstPhase", stats.firstPhase);
                item.put("lastPhase", stats.lastPhase);
                item.put("txBytes", stats.txBytes);
                item.put("rxBytes", stats.rxBytes);
                item.put("txAverageBytes", stats.txPackets == 0 ? 0 : stats.txBytes / stats.txPackets);
                item.put("rxAverageBytes", stats.rxPackets == 0 ? 0 : stats.rxBytes / stats.rxPackets);
                item.put("txMinBytes", stats.txPackets == 0 ? 0 : stats.txMinBytes);
                item.put("txMaxBytes", stats.txMaxBytes);
                item.put("rxMinBytes", stats.rxPackets == 0 ? 0 : stats.rxMinBytes);
                item.put("rxMaxBytes", stats.rxMaxBytes);
                item.put("firstSeen", stats.firstSeenMs);
                item.put("lastSeen", stats.lastSeenMs);
                item.put("firstOutbound", stats.firstTxMs);
                item.put("firstInbound", stats.firstRxMs);
                addIntervalSummary(item, "txGap", stats.txGapsMs);
                addIntervalSummary(item, "rxGap", stats.rxGapsMs);
                item.put("matchRxStall500msCount", stats.rxStall500Count);
                item.put("matchRxStall1000msCount", stats.rxStall1000Count);
                item.put("matchRxStallMaxMs", stats.rxStallMaxMs);
                item.put("matchRxStallWithTxActivityCount", stats.rxStallWithTxActivityCount);
                item.put("matchRxStallWithoutTxActivityCount", stats.rxStallWithoutTxActivityCount);
                item.put("matchTxStall500msCount", stats.txStall500Count);
                item.put("matchTxStall1000msCount", stats.txStall1000Count);
                item.put("matchTxStallMaxMs", stats.txStallMaxMs);
                item.put("matchTxStallWithRxActivityCount", stats.txStallWithRxActivityCount);
                item.put("matchTxStallWithoutRxActivityCount", stats.txStallWithoutRxActivityCount);
                item.put("payloadFingerprintReturnSamples", stats.payloadFingerprintReturnMs.size());
                addIntervalSummary(item, "payloadFingerprintReturnIntervalMs", stats.payloadFingerprintReturnMs);
                item.put("interpretation", interpretation(stats));
                if (stats.port == MATCH_PORT) {
                    item.put("passiveRtt", rttSnapshot(stats.passiveRttAnalyzer.snapshot()));
                }
                endpoints.put(item);
            }
            result.put("endpoints", endpoints);
            result.put("matchRttFeasibility", buildMatchRttFeasibilityLocked());
        } catch (JSONException ignored) { }
        return result;
    }

    static JSONObject matchRttFeasibilitySnapshot() {
        synchronized (LOCK) {
            return buildMatchRttFeasibilityLocked();
        }
    }

    private static JSONObject buildMatchRttFeasibilityLocked() {
        JSONObject summary = new JSONObject();
        JSONArray candidates = new JSONArray();
        int observedUdp6001 = 0;
        int mappedCandidates = 0;
        boolean anyFeasible = false;
        boolean allMappedCandidatesEnoughData = true;
        try {
            for (EndpointStats stats : ENDPOINTS.values()) {
                if (stats.port != MATCH_PORT) continue;
                observedUdp6001++;
                if (!MatchServerTracker.isMatchDomain(stats.domain)) continue;
                mappedCandidates++;

                PassiveUdpRttAnalyzer.Snapshot sample = stats.passiveRttAnalyzer.snapshot();
                if ("CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED".equals(sample.verdict)) anyFeasible = true;
                if (!sample.enoughPackets) allMappedCandidatesEnoughData = false;

                JSONObject endpoint = new JSONObject();
                endpoint.put("ip", stats.ip);
                endpoint.put("domain", stats.domain);
                endpoint.put("status", sample.verdict);
                endpoint.put("basis", sample.basis);
                endpoint.put("reason", sample.reason);
                endpoint.put("outboundPacketsAnalyzed", sample.outboundPackets);
                endpoint.put("inboundPacketsAnalyzed", sample.inboundPackets);
                endpoint.put("strong64BitMatchedSamples", sample.strong64MatchSamples);
                endpoint.put("weak32BitMatchedSamples", sample.weak32MatchSamples);
                endpoint.put("strong64BitAmbiguousOutboundTokens", sample.strong64AmbiguousOutboundTokens);
                endpoint.put("strong64BitAmbiguousInboundPackets", sample.strong64AmbiguousInboundPackets);
                endpoint.put("weak32BitAmbiguousOutboundTokens", sample.weak32AmbiguousOutboundTokens);
                endpoint.put("weak32BitAmbiguousInboundPackets", sample.weak32AmbiguousInboundPackets);
                endpoint.put("strong64BitExpiredRequests", sample.strong64ExpiredRequests);
                endpoint.put("weak32BitExpiredRequests", sample.weak32ExpiredRequests);
                endpoint.put("strong64BitPendingTokens", sample.strong64PendingTokens);
                endpoint.put("weak32BitPendingTokens", sample.weak32PendingTokens);
                endpoint.put("strong64BitOffsetAmbiguousPackets", sample.strong64OffsetAmbiguousPackets);
                endpoint.put("weak32BitOffsetAmbiguousPackets", sample.weak32OffsetAmbiguousPackets);
                endpoint.put("strong64BitPositionSamples", sample.strong64PositionSamples);
                endpoint.put("weak32BitPositionSamples", sample.weak32PositionSamples);
                endpoint.put("strong64BitDominantTxOffset", sample.strong64DominantTxOffset);
                endpoint.put("strong64BitDominantRxOffset", sample.strong64DominantRxOffset);
                endpoint.put("strong64BitDominantPairSamples", sample.strong64DominantPairSamples);
                endpoint.put("strong64BitDominantPairRatio", sample.strong64DominantPairRatio);
                endpoint.put("weak32BitDominantTxOffset", sample.weak32DominantTxOffset);
                endpoint.put("weak32BitDominantRxOffset", sample.weak32DominantRxOffset);
                endpoint.put("weak32BitDominantPairSamples", sample.weak32DominantPairSamples);
                endpoint.put("weak32BitDominantPairRatio", sample.weak32DominantPairRatio);
                endpoint.put("strong64BitOffsetPairs", offsetPairArray(sample.strong64OffsetPairs));
                endpoint.put("weak32BitOffsetPairs", offsetPairArray(sample.weak32OffsetPairs));
                endpoint.put("selectedRttMinMs", sample.selectedMinRttMs);
                endpoint.put("selectedRttMedianMs", sample.selectedMedianRttMs);
                endpoint.put("selectedRttP95Ms", sample.selectedP95RttMs);
                endpoint.put("selectedRttMaxMs", sample.selectedMaxRttMs);
                candidates.put(endpoint);
            }

            String status;
            String reason;
            if (anyFeasible) {
                status = "CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED";
                reason = "ظهر زوج مواضع متكرر وفريد في TX/RX؛ لا يثبت ذلك وحده أن الحقل معرف طلب/رد حقيقي أو أن RTT يقيس استجابة الخادم دون عبء الوسيط.";
            } else if (mappedCandidates > 0 && allMappedCandidatesEnoughData) {
                status = "MEASUREMENT_NOT_FEASIBLE";
                reason = "اكتملت عينة الحركة على خادم مباراة مرتبط بـ DNS الحالي، لكن لا توجد مطابقة موثوقة بالعدد المطلوب.";
            } else {
                status = "INSUFFICIENT_DATA";
                reason = mappedCandidates == 0
                        ? "لم يُرصد بعد خادم UDP/6001 مرتبطاً بنطاق مباراة من DNS في الجلسة الحالية."
                        : "لم تصل حركة الخوادم المرتبطة إلى الحد الأدنى المطلوب في الاتجاهين.";
            }

            summary.put("status", status);
            summary.put("reason", reason);
            summary.put("method", "PASSIVE_UNIQUE_TOKEN_OFFSET_PAIR_CORRELATION");
            summary.put("protocolSemanticsValidated", false);
            summary.put("rttApprovedForServerQualityDecisions", false);
            summary.put("minimumDominantOffsetPairRatio", PassiveUdpRttAnalyzer.MIN_DOMINANT_OFFSET_RATIO);
            summary.put("observedUdp6001Endpoints", observedUdp6001);
            summary.put("dnsMappedMatchEndpoints", mappedCandidates);
            summary.put("minimumPacketsPerDirection", PassiveUdpRttAnalyzer.MIN_PACKETS_PER_DIRECTION);
            summary.put("strong64BitTokenBytes", PassiveUdpRttAnalyzer.STRONG_TOKEN_BYTES);
            summary.put("strong64BitScanFirstBytes", PassiveUdpRttAnalyzer.STRONG_SCAN_BYTES);
            summary.put("strong64BitMinimumMatchedSamples", PassiveUdpRttAnalyzer.STRONG_MIN_MATCHES);
            summary.put("weak32BitTokenBytes", PassiveUdpRttAnalyzer.WEAK_TOKEN_BYTES);
            summary.put("weak32BitScanFirstBytes", PassiveUdpRttAnalyzer.WEAK_SCAN_BYTES);
            summary.put("weak32BitScanStepBytes", PassiveUdpRttAnalyzer.WEAK_SCAN_STEP);
            summary.put("weak32BitMinimumMatchedSamples", PassiveUdpRttAnalyzer.WEAK_MIN_MATCHES);
            summary.put("activeProbesSent", false);
            summary.put("packetsBlockedOrDelayed", false);
            summary.put("payloadContentsStored", false);
            summary.put("tcpConnectTimingUsedAsRtt", false);
            summary.put("packetSpacingUsedAsRtt", false);
            summary.put("endpoints", candidates);
            summary.put("limitations", "يسجل الفحص موضع حقل 64-bit ضمن أول 256 بايت، أو 32-bit مصطفّاً كل 4 بايت ضمن أول 64 بايت، ويشترط تكرار زوج مواضع TX/RX بنسبة 80% على الأقل. هذا يثبت نمط ارتباط مرشحاً فقط؛ لا يثبت معنى الحقل كبروتوكول طلب/رد ولا يجعل RTT صالحاً بعد لاتخاذ قرارات جودة الخادم. زمن العينة يتضمن عبء الوسيط المحلي. لا تُحفظ قيم الحقول أو الحمولة ولا تُرسل probes أو تُحجب الحزم.");
        } catch (JSONException ignored) { }
        return summary;
    }

    private static JSONObject rttSnapshot(PassiveUdpRttAnalyzer.Snapshot sample) {
        JSONObject item = new JSONObject();
        try {
            item.put("status", sample.verdict);
            item.put("basis", sample.basis);
            item.put("reason", sample.reason);
            item.put("outboundPacketsAnalyzed", sample.outboundPackets);
            item.put("inboundPacketsAnalyzed", sample.inboundPackets);
            item.put("strong64BitMatchedSamples", sample.strong64MatchSamples);
            item.put("weak32BitMatchedSamples", sample.weak32MatchSamples);
            item.put("strong64BitAmbiguousOutboundTokens", sample.strong64AmbiguousOutboundTokens);
            item.put("strong64BitAmbiguousInboundPackets", sample.strong64AmbiguousInboundPackets);
            item.put("weak32BitAmbiguousOutboundTokens", sample.weak32AmbiguousOutboundTokens);
            item.put("weak32BitAmbiguousInboundPackets", sample.weak32AmbiguousInboundPackets);
            item.put("strong64BitExpiredRequests", sample.strong64ExpiredRequests);
            item.put("weak32BitExpiredRequests", sample.weak32ExpiredRequests);
            item.put("strong64BitOffsetAmbiguousPackets", sample.strong64OffsetAmbiguousPackets);
            item.put("weak32BitOffsetAmbiguousPackets", sample.weak32OffsetAmbiguousPackets);
            item.put("strong64BitPositionSamples", sample.strong64PositionSamples);
            item.put("weak32BitPositionSamples", sample.weak32PositionSamples);
            item.put("strong64BitDominantTxOffset", sample.strong64DominantTxOffset);
            item.put("strong64BitDominantRxOffset", sample.strong64DominantRxOffset);
            item.put("strong64BitDominantPairSamples", sample.strong64DominantPairSamples);
            item.put("strong64BitDominantPairRatio", sample.strong64DominantPairRatio);
            item.put("weak32BitDominantTxOffset", sample.weak32DominantTxOffset);
            item.put("weak32BitDominantRxOffset", sample.weak32DominantRxOffset);
            item.put("weak32BitDominantPairSamples", sample.weak32DominantPairSamples);
            item.put("weak32BitDominantPairRatio", sample.weak32DominantPairRatio);
            item.put("strong64BitOffsetPairs", offsetPairArray(sample.strong64OffsetPairs));
            item.put("weak32BitOffsetPairs", offsetPairArray(sample.weak32OffsetPairs));
            item.put("selectedRttMinMs", sample.selectedMinRttMs);
            item.put("selectedRttMedianMs", sample.selectedMedianRttMs);
            item.put("selectedRttP95Ms", sample.selectedP95RttMs);
            item.put("selectedRttMaxMs", sample.selectedMaxRttMs);
        } catch (JSONException ignored) { }
        return item;
    }

    private static JSONArray offsetPairArray(Map<String, Integer> counts) throws JSONException {
        JSONArray result = new JSONArray();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            int split = entry.getKey().indexOf(':');
            JSONObject pair = new JSONObject();
            pair.put("txOffset", Integer.parseInt(entry.getKey().substring(0, split)));
            pair.put("rxOffset", Integer.parseInt(entry.getKey().substring(split + 1)));
            pair.put("samples", entry.getValue());
            result.put(pair);
        }
        return result;
    }

    private static String interpretation(EndpointStats stats) {
        if (stats.txPackets == 0 || stats.rxPackets == 0) return "ONE_WAY_OR_INSUFFICIENT_BIDIRECTIONAL_DATA";
        if (!stats.payloadFingerprintReturnMs.isEmpty()) return "CRC32_LENGTH_FINGERPRINT_RETURN_CANDIDATES_ONLY_NOT_VALIDATED_RTT";
        return "BIDIRECTIONAL_TRAFFIC_ONLY_PROTOCOL_CORRELATION_NOT_FOUND";
    }

    private static void addIntervalSummary(JSONObject item, String prefix,
                                           ArrayList<Long> values) throws JSONException {
        if (values.isEmpty()) {
            item.put(prefix + "Samples", 0);
            return;
        }
        ArrayList<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        long total = 0L;
        for (Long value : sorted) total += value;
        item.put(prefix + "Samples", sorted.size());
        item.put(prefix + "Min", sorted.get(0));
        item.put(prefix + "Median", percentile(sorted, 50));
        item.put(prefix + "P95", percentile(sorted, 95));
        item.put(prefix + "Max", sorted.get(sorted.size() - 1));
        item.put(prefix + "Average", total / sorted.size());
    }

    private static long percentile(ArrayList<Long> sorted, int percent) {
        if (sorted.isEmpty()) return 0L;
        int index = (int) Math.ceil((percent / 100.0) * sorted.size()) - 1;
        index = Math.max(0, Math.min(sorted.size() - 1, index));
        return sorted.get(index);
    }
}
