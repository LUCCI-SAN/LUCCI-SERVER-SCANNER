package com.luccisan.serverscanner;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Passive metadata-only accounting for every UDP endpoint observed by the SOCKS relay.
 * Payload contents are never retained. Inter-arrival gaps are descriptive timing only:
 * they are not RTT, packet loss, or proof of server delay.
 */
final class UdpEndpointDiagnostics {
    static final int MAX_ENDPOINTS = 256;
    private static final int MAX_SIZE_BUCKETS = 32;
    private static final int MAX_GAP_SAMPLES = 128;

    private static final Map<String, Stats> ENDPOINTS = new LinkedHashMap<>();
    private static final Map<String, String> CURRENT_SESSION_DOMAINS = new LinkedHashMap<>();
    private static long untrackedDatagrams;

    private UdpEndpointDiagnostics() {}

    static final class Stats {
        final String ip;
        final int port;
        String domain = "";
        long firstSeenEpochMs;
        long lastSeenEpochMs;
        String firstPhase = "";
        String lastPhase = "";
        long txPackets;
        long rxPackets;
        long txBytes;
        long rxBytes;
        long lobbyTxPackets;
        long lobbyRxPackets;
        long matchTxPackets;
        long matchRxPackets;
        int txMinBytes = Integer.MAX_VALUE;
        int txMaxBytes;
        int rxMinBytes = Integer.MAX_VALUE;
        int rxMaxBytes;
        long lastTxNs;
        long lastRxNs;
        long txGapCount;
        long rxGapCount;
        long txGap500msCount;
        long rxGap500msCount;
        long txGap1000msCount;
        long rxGap1000msCount;
        long txGapMaxMs;
        long rxGapMaxMs;
        long otherSizeSamples;
        final Map<Integer, Long> txSizeHistogram = new LinkedHashMap<>();
        final Map<Integer, Long> rxSizeHistogram = new LinkedHashMap<>();
        final List<Long> txGapSamplesMs = new ArrayList<>();
        final List<Long> rxGapSamplesMs = new ArrayList<>();

        Stats(String ip, int port, long nowMs) {
            this.ip = ip;
            this.port = port;
            this.firstSeenEpochMs = nowMs;
            this.lastSeenEpochMs = nowMs;
        }
    }

    static synchronized void beginSession() {
        ENDPOINTS.clear();
        CURRENT_SESSION_DOMAINS.clear();
        untrackedDatagrams = 0L;
    }

    /** DNS mappings are accepted only from answers observed in the current scanner session. */
    static synchronized void onDnsResolved(String domain, String ip) {
        if (!MatchServerTracker.isMatchDomain(domain) || ip == null || ip.trim().isEmpty()) return;
        String normalizedIp = ip.trim();
        String normalizedDomain = domain.trim().toLowerCase(java.util.Locale.ROOT);
        CURRENT_SESSION_DOMAINS.put(normalizedIp, normalizedDomain);
        for (Stats stats : ENDPOINTS.values()) {
            if (normalizedIp.equals(stats.ip)) stats.domain = normalizedDomain;
        }
    }

    static void record(String ip, int port, boolean outbound, int payloadLength, String phase) {
        record(ip, port, outbound, payloadLength, phase,
                System.currentTimeMillis(), System.nanoTime());
    }

    static synchronized void record(String ip, int port, boolean outbound, int payloadLength,
                                    String phase, long nowMs, long nowNs) {
        if (ip == null || ip.trim().isEmpty() || port < 1 || port > 65535 || payloadLength < 0) return;
        String normalizedIp = ip.trim();
        String key = normalizedIp + ":" + port;
        Stats stats = ENDPOINTS.get(key);
        if (stats == null) {
            if (ENDPOINTS.size() >= MAX_ENDPOINTS) {
                untrackedDatagrams++;
                return;
            }
            stats = new Stats(normalizedIp, port, nowMs);
            stats.domain = CURRENT_SESSION_DOMAINS.getOrDefault(normalizedIp, "");
            ENDPOINTS.put(key, stats);
        }
        if (stats.firstPhase.isEmpty()) stats.firstPhase = "MATCH".equals(phase) ? "MATCH" : "LOBBY";
        stats.lastPhase = "MATCH".equals(phase) ? "MATCH" : "LOBBY";
        stats.lastSeenEpochMs = nowMs;

        if (outbound) {
            stats.txPackets++;
            stats.txBytes += payloadLength;
            stats.txMinBytes = Math.min(stats.txMinBytes, payloadLength);
            stats.txMaxBytes = Math.max(stats.txMaxBytes, payloadLength);
            addSize(stats.txSizeHistogram, stats, payloadLength);
            if ("MATCH".equals(stats.lastPhase)) stats.matchTxPackets++;
            else stats.lobbyTxPackets++;
            addGap(stats.txGapSamplesMs, stats, true, stats.lastTxNs, nowNs);
            stats.lastTxNs = nowNs;
        } else {
            stats.rxPackets++;
            stats.rxBytes += payloadLength;
            stats.rxMinBytes = Math.min(stats.rxMinBytes, payloadLength);
            stats.rxMaxBytes = Math.max(stats.rxMaxBytes, payloadLength);
            addSize(stats.rxSizeHistogram, stats, payloadLength);
            if ("MATCH".equals(stats.lastPhase)) stats.matchRxPackets++;
            else stats.lobbyRxPackets++;
            addGap(stats.rxGapSamplesMs, stats, false, stats.lastRxNs, nowNs);
            stats.lastRxNs = nowNs;
        }
    }

    private static void addSize(Map<Integer, Long> histogram, Stats stats, int length) {
        if (!histogram.containsKey(length) && histogram.size() >= MAX_SIZE_BUCKETS) {
            stats.otherSizeSamples++;
            return;
        }
        histogram.put(length, histogram.getOrDefault(length, 0L) + 1L);
    }

    private static void addGap(List<Long> samples, Stats stats, boolean outbound,
                               long previousNs, long nowNs) {
        if (previousNs <= 0L || nowNs <= previousNs) return;
        long gapMs = (nowNs - previousNs) / 1_000_000L;
        if (samples.size() >= MAX_GAP_SAMPLES) samples.remove(0);
        samples.add(gapMs);
        if (outbound) {
            stats.txGapCount++;
            stats.txGapMaxMs = Math.max(stats.txGapMaxMs, gapMs);
            if (gapMs >= 500L) stats.txGap500msCount++;
            if (gapMs >= 1000L) stats.txGap1000msCount++;
        } else {
            stats.rxGapCount++;
            stats.rxGapMaxMs = Math.max(stats.rxGapMaxMs, gapMs);
            if (gapMs >= 500L) stats.rxGap500msCount++;
            if (gapMs >= 1000L) stats.rxGap1000msCount++;
        }
    }

    static synchronized JSONObject snapshot() {
        JSONObject root = new JSONObject();
        JSONArray endpoints = new JSONArray();
        try {
            root.put("mode", "PASSIVE_ALL_UDP_ENDPOINTS_METADATA_ONLY");
            root.put("payloadContentsStored", false);
            root.put("activeProbesSent", false);
            root.put("endpointLimit", MAX_ENDPOINTS);
            root.put("trackedEndpointCount", ENDPOINTS.size());
            root.put("untrackedDatagramsAfterEndpointLimit", untrackedDatagrams);
            root.put("interpretation", "UDP inter-arrival gaps are not RTT or packet loss. Bidirectional traffic does not alone prove a match-server role.");
            for (Stats stats : ENDPOINTS.values()) {
                JSONObject item = new JSONObject();
                item.put("ip", stats.ip);
                item.put("port", stats.port);
                item.put("domainCurrentSession", stats.domain);
                boolean matchDomain = MatchServerTracker.isMatchDomain(stats.domain);
                item.put("currentSessionMatchDomainObserved", matchDomain);
                item.put("roleAssessment", matchDomain && stats.port == 6001
                        ? "MATCH_ENDPOINT_HEURISTIC_NOT_PROTOCOL_PROOF"
                        : matchDomain ? "OBR_DOMAIN_OTHER_PORT_ROLE_UNKNOWN"
                        : "UNCLASSIFIED_UDP_ENDPOINT");
                item.put("firstSeenEpochMs", stats.firstSeenEpochMs);
                item.put("lastSeenEpochMs", stats.lastSeenEpochMs);
                item.put("firstPhase", stats.firstPhase);
                item.put("lastPhase", stats.lastPhase);
                item.put("txPackets", stats.txPackets);
                item.put("rxPackets", stats.rxPackets);
                item.put("txBytes", stats.txBytes);
                item.put("rxBytes", stats.rxBytes);
                item.put("txMinPayloadBytes", stats.txPackets == 0 ? 0 : stats.txMinBytes);
                item.put("txMaxPayloadBytes", stats.txMaxBytes);
                item.put("rxMinPayloadBytes", stats.rxPackets == 0 ? 0 : stats.rxMinBytes);
                item.put("rxMaxPayloadBytes", stats.rxMaxBytes);
                item.put("lobbyTxPackets", stats.lobbyTxPackets);
                item.put("lobbyRxPackets", stats.lobbyRxPackets);
                item.put("matchTxPackets", stats.matchTxPackets);
                item.put("matchRxPackets", stats.matchRxPackets);
                item.put("txPayloadSizeHistogram", histogramJson(stats.txSizeHistogram));
                item.put("rxPayloadSizeHistogram", histogramJson(stats.rxSizeHistogram));
                item.put("sizeSamplesInOverflowBucket", stats.otherSizeSamples);
                item.put("txInterArrival", gapJson(stats.txGapSamplesMs,
                        stats.txGapCount, stats.txGapMaxMs, stats.txGap500msCount, stats.txGap1000msCount));
                item.put("rxInterArrival", gapJson(stats.rxGapSamplesMs,
                        stats.rxGapCount, stats.rxGapMaxMs, stats.rxGap500msCount, stats.rxGap1000msCount));
                endpoints.put(item);
            }
            root.put("endpoints", endpoints);
        } catch (JSONException ignored) {
        }
        return root;
    }

    private static JSONArray histogramJson(Map<Integer, Long> histogram) {
        JSONArray result = new JSONArray();
        for (Map.Entry<Integer, Long> entry : histogram.entrySet()) {
            JSONObject bucket = new JSONObject();
            try {
                bucket.put("payloadBytes", entry.getKey());
                bucket.put("packets", entry.getValue());
                result.put(bucket);
            } catch (JSONException ignored) {
            }
        }
        return result;
    }

    private static JSONObject gapJson(List<Long> samples, long total, long max,
                                       long over500, long over1000) {
        JSONObject result = new JSONObject();
        try {
            List<Long> sorted = new ArrayList<>(samples);
            Collections.sort(sorted);
            result.put("sampleCountTotal", total);
            result.put("recentSampleCount", sorted.size());
            result.put("recentP50Ms", percentile(sorted, 50));
            result.put("recentP95Ms", percentile(sorted, 95));
            result.put("recentMaxMs", sorted.isEmpty() ? 0L : sorted.get(sorted.size() - 1));
            result.put("maxObservedMs", max);
            result.put("gapsAtLeast500ms", over500);
            result.put("gapsAtLeast1000ms", over1000);
        } catch (JSONException ignored) {
        }
        return result;
    }

    private static long percentile(List<Long> sorted, int percent) {
        if (sorted.isEmpty()) return 0L;
        int index = (int) Math.ceil((percent / 100.0d) * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, index)));
    }

    static synchronized Stats statsForTest(String ip, int port) {
        return ENDPOINTS.get(ip + ":" + port);
    }

    static synchronized long untrackedDatagramsForTest() {
        return untrackedDatagrams;
    }

    static synchronized int trackedEndpointCountForTest() {
        return ENDPOINTS.size();
    }
}
