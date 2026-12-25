package com.luccisan.serverscanner;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Experimental, opt-in region block. Drops game UDP (5111 and 6001) sent to hosts
 * whose obr-{region}-act-N name belongs to one of the two regions the user did not
 * select. Unknown region names are never blocked.
 */
final class RegionBlocker {
    private static final Pattern HOST = Pattern.compile(
            "^obr-(frankfurt|tokyo|oregon)-act-[0-9]+\\.bounty-rush\\.com\\.?$");
    private static final Map<String, String> REGION_BY_IP = new ConcurrentHashMap<>();
    private static final AtomicLong DROPPED = new AtomicLong();
    private static final Map<String, AtomicLong> DROPPED_BY_IP = new ConcurrentHashMap<>();
    private static volatile boolean enabled;
    private static volatile String selected = "frankfurt";

    private RegionBlocker() {}

    static void configure(boolean on, String region) {
        selected = region;
        enabled = on;
    }

    static void beginSession() {
        REGION_BY_IP.clear();
        DROPPED.set(0);
        DROPPED_BY_IP.clear();
    }

    static String regionOf(String domain) {
        if (domain == null) return null;
        Matcher m = HOST.matcher(domain.trim().toLowerCase(Locale.ROOT));
        return m.matches() ? m.group(1) : null;
    }

    static void onDnsResolved(String domain, String ip) {
        String region = regionOf(domain);
        if (region != null && ip != null) REGION_BY_IP.put(ip.trim(), region);
    }

    static boolean shouldDrop(String ip, int port) {
        return (port == 5111 || port == 6001) && drop(ip);
    }

    /** The game also reaches these hosts over TCP, so UDP alone is not enough. */
    static boolean shouldDropTcp(String ip, int port) {
        return (port == 5000 || port == 5001) && drop(ip);
    }

    private static boolean drop(String ip) {
        if (!enabled || ip == null) return false;
        String region = REGION_BY_IP.get(ip);
        if (region == null || region.equals(selected)) return false;
        DROPPED.incrementAndGet();
        DROPPED_BY_IP.computeIfAbsent(ip, key -> new AtomicLong()).incrementAndGet();
        return true;
    }

    /** Every server address the blocker can recognise, with what it dropped for each. */
    static String summary() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> entry : REGION_BY_IP.entrySet()) {
            AtomicLong count = DROPPED_BY_IP.get(entry.getKey());
            out.append(entry.getKey()).append(' ').append(entry.getValue())
                    .append(" dropped=").append(count == null ? 0 : count.get()).append('\n');
        }
        return out.toString();
    }

    static long droppedCount() {
        return DROPPED.get();
    }
}
