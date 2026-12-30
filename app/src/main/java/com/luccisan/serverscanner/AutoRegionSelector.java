package com.luccisan.serverscanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Decides which regions stay reachable in automatic mode. Pure logic, no Android. */
final class AutoRegionSelector {
    static final String[] REGIONS = {"frankfurt", "tokyo", "oregon"};
    static final long MAX_PING_MS = 150;
    static final long MAX_JITTER_MS = 40;
    static final int MAX_LOSS_PERCENT = 20;

    static final class Stats {
        final String region;
        final long pingMs;   // median, -1 when nothing answered
        final long jitterMs; // mean difference between consecutive samples
        final int lossPercent;

        private Stats(String region, long pingMs, long jitterMs, int lossPercent) {
            this.region = region;
            this.pingMs = pingMs;
            this.jitterMs = jitterMs;
            this.lossPercent = lossPercent;
        }

        boolean reachable() { return pingMs >= 0; }

        boolean good() {
            return reachable() && pingMs <= MAX_PING_MS && jitterMs <= MAX_JITTER_MS
                    && lossPercent <= MAX_LOSS_PERCENT;
        }

        long score() { return pingMs + 2 * jitterMs + 5L * lossPercent; }
    }

    private AutoRegionSelector() {}

    /** @param samples round-trip times in ms, in the order taken; -1 marks a lost attempt. */
    static Stats stats(String region, long[] samples) {
        long[] ok = new long[samples.length];
        int n = 0;
        long jitterSum = 0;
        for (long sample : samples) {
            if (sample < 0) continue;
            if (n > 0) jitterSum += Math.abs(sample - ok[n - 1]);
            ok[n++] = sample;
        }
        if (n == 0) return new Stats(region, -1, 0, 100);
        long jitter = n > 1 ? jitterSum / (n - 1) : 0;
        int loss = (samples.length - n) * 100 / samples.length;
        long[] sorted = Arrays.copyOf(ok, n);
        Arrays.sort(sorted);
        long median = (sorted[(n - 1) / 2] + sorted[n / 2]) / 2;
        return new Stats(region, median, jitter, loss);
    }

    /**
     * Keeps every good region. If none is good, keeps the single best one. A region
     * that could not be measured is blocked only when another one was measured; if
     * nothing was measured, everything stays allowed.
     */
    static Set<String> allowed(List<Stats> measured) {
        Set<String> keep = new LinkedHashSet<>();
        Stats best = null;
        for (Stats s : measured) {
            if (s.good()) keep.add(s.region);
            if (s.reachable() && (best == null || s.score() < best.score())) best = s;
        }
        if (!keep.isEmpty()) return keep;
        if (best != null) keep.add(best.region);
        else keep.addAll(new ArrayList<>(Arrays.asList(REGIONS)));
        return keep;
    }
}
