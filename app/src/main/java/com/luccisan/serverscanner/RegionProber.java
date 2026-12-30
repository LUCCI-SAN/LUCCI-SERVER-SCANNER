package com.luccisan.serverscanner;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Measures each region with timed TCP connects. Game match hosts are tried first;
 * if none answers, the AWS endpoint of the same-named area is used as an estimate.
 * The VPN only carries OPBR, so these sockets always use the normal network.
 */
final class RegionProber {
    private static final int SAMPLES = 6;
    private static final int TIMEOUT_MS = 1500;

    static final class Report {
        final List<AutoRegionSelector.Stats> stats = new ArrayList<>();
        final Set<String> estimated = new LinkedHashSet<>();
        /** "ip region" of every match host that resolved, so it can be blocked at once. */
        final Set<String> hosts = new LinkedHashSet<>();
    }

    private RegionProber() {}

    /** Blocking; call from a background thread. */
    static Report run(Context context) throws Exception {
        Map<String, Set<String>> names = new LinkedHashMap<>();
        for (String region : AutoRegionSelector.REGIONS) names.put(region, new LinkedHashSet<>());
        JSONArray seen = ServerDiscoveryStore.snapshot(context);
        for (int i = seen.length() - 1; i >= 0; i--) {
            JSONObject item = seen.optJSONObject(i);
            if (item == null) continue;
            String host = item.optString("hostname");
            String region = RegionBlocker.regionOf(host);
            if (region != null && names.get(region).size() < 3) names.get(region).add(host);
        }
        for (String region : AutoRegionSelector.REGIONS) {
            for (int n = 1; n <= 3; n++) {
                names.get(region).add("obr-" + region + "-act-0" + n + ".bounty-rush.com");
            }
        }

        Report report = new Report();
        ExecutorService pool = Executors.newFixedThreadPool(AutoRegionSelector.REGIONS.length);
        try {
            List<Future<AutoRegionSelector.Stats>> jobs = new ArrayList<>();
            for (String region : AutoRegionSelector.REGIONS) {
                jobs.add(pool.submit(() -> measure(region, names.get(region), report)));
            }
            for (Future<AutoRegionSelector.Stats> job : jobs) report.stats.add(job.get());
        } finally {
            pool.shutdownNow();
        }
        return report;
    }

    private static AutoRegionSelector.Stats measure(String region, Set<String> names, Report report) {
        InetSocketAddress target = null;
        int attempts = 0; // bounds the wait when match hosts silently ignore us
        for (String name : names) {
            try {
                for (InetAddress address : InetAddress.getAllByName(name)) {
                    String ip = address.getHostAddress();
                    synchronized (report) { report.hosts.add(ip + " " + region); }
                    for (int port : new int[]{5000, 5001}) {
                        InetSocketAddress candidate = new InetSocketAddress(address, port);
                        if (target == null && attempts++ < 4 && connectMs(candidate) >= 0) target = candidate;
                    }
                }
            } catch (Exception ignored) { }
        }
        if (target == null) {
            synchronized (report) { report.estimated.add(region); }
            String aws = "tokyo".equals(region) ? "ap-northeast-1"
                    : "oregon".equals(region) ? "us-west-2" : "eu-central-1";
            target = new InetSocketAddress("dynamodb." + aws + ".amazonaws.com", 443);
        }
        long[] samples = new long[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) samples[i] = connectMs(target);
        return AutoRegionSelector.stats(region, samples);
    }

    private static long connectMs(InetSocketAddress target) {
        if (target.isUnresolved()) return -1;
        long start = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(target, TIMEOUT_MS);
        } catch (ConnectException refused) {
            // A refusal is still a full round trip; "unreachable" errors are not.
            String message = String.valueOf(refused.getMessage());
            if (!message.contains("ECONNREFUSED") && !message.contains("refused")) return -1;
        } catch (Exception error) {
            return -1;
        }
        return Math.max(1, (System.nanoTime() - start) / 1_000_000L);
    }
}
