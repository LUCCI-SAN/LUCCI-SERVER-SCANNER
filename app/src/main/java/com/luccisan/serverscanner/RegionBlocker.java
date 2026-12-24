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
        if (!enabled || ip == null || (port != 5111 && port != 6001)) return false;
        String region = REGION_BY_IP.get(ip);
        if (region == null || region.equals(selected)) return false;
        DROPPED.incrementAndGet();
        return true;
    }

    static long droppedCount() {
        return DROPPED.get();
    }
}
