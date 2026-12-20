package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Low-overhead diagnostics for the local SOCKS relay.
 * Counters are updated in memory and flushed by the VPN watchdog.
 * Events are reserved for stage changes and failures, not every packet.
 */
public final class RelayDiagnostics {
    public static final int SOCKS_ACCEPTS = 0;
    public static final int SOCKS_GREETINGS = 1;
    public static final int SOCKS_REQUESTS = 2;
    public static final int SOCKS_BAD_HANDSHAKES = 3;
    public static final int SOCKS_UNSUPPORTED_COMMANDS = 4;
    public static final int TCP_ATTEMPTS = 5;
    public static final int TCP_SUCCESS = 6;
    public static final int TCP_FAILURES = 7;
    public static final int TCP_GAME_TO_SERVER_BYTES = 8;
    public static final int TCP_SERVER_TO_GAME_BYTES = 9;
    public static final int TCP_COPY_ERRORS = 10;
    public static final int UDP_ASSOC_ATTEMPTS = 11;
    public static final int UDP_ASSOC_SUCCESS = 12;
    public static final int UDP_GAME_TO_SERVER_PACKETS = 13;
    public static final int UDP_GAME_TO_SERVER_BYTES = 14;
    public static final int UDP_SERVER_TO_GAME_PACKETS = 15;
    public static final int UDP_SERVER_TO_GAME_BYTES = 16;
    public static final int UDP_UNMATCHED_RESPONSES = 17;
    public static final int UDP_SEND_FAILURES = 18;
    public static final int UDP_REPLY_FAILURES = 19;
    public static final int UDP_MALFORMED = 20;
    public static final int UDP_RESOLVE_FAILURES = 21;
    public static final int UDP_DNS_QUERIES = 22;
    public static final int UDP_REPLY_FORWARDED = 23;
    public static final int UDP_ASSOC_FAILURES = 24;
    private static final int COUNT = 25;

    private static final String PREFS = "lucci_relay_diagnostics";
    private static final String EVENTS = "events";
    private static final String[] KEYS = {
            "socks_accepts", "socks_greetings", "socks_requests",
            "socks_bad_handshakes", "socks_unsupported_commands",
            "tcp_attempts", "tcp_success", "tcp_failures",
            "tcp_game_to_server_bytes", "tcp_server_to_game_bytes", "tcp_copy_errors",
            "udp_assoc_attempts", "udp_assoc_success",
            "udp_game_to_server_packets", "udp_game_to_server_bytes",
            "udp_server_to_game_packets", "udp_server_to_game_bytes",
            "udp_unmatched_responses", "udp_send_failures", "udp_reply_failures",
            "udp_malformed", "udp_resolve_failures", "udp_dns_queries",
            "udp_reply_forwarded", "udp_assoc_failures"
    };
    private static final AtomicLong[] COUNTERS = new AtomicLong[COUNT];

    static {
        for (int i = 0; i < COUNT; i++) COUNTERS[i] = new AtomicLong();
    }

    private RelayDiagnostics() {}

    public static synchronized void beginSession(Context context) {
        for (AtomicLong counter : COUNTERS) counter.set(0);
        if (context == null) return;
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().clear().putString(EVENTS, "[]");
        for (int i = 0; i < COUNT; i++) editor.putLong(KEYS[i], 0);
        editor.apply();
    }

    public static long increment(int index) {
        return add(index, 1);
    }

    public static long add(int index, long amount) {
        if (index < 0 || index >= COUNT || amount <= 0) return 0;
        return COUNTERS[index].addAndGet(amount);
    }

    public static void flush(Context context) {
        if (context == null) return;
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit();
        for (int i = 0; i < COUNT; i++) {
            editor.putLong(KEYS[i], COUNTERS[i].get());
        }
        editor.apply();
    }

    public static long[] snapshot(Context context) {
        SharedPreferences prefs = context == null ? null
                : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long[] values = new long[COUNT];
        for (int i = 0; i < COUNT; i++) {
            long live = COUNTERS[i].get();
            values[i] = live != 0 || prefs == null ? live : prefs.getLong(KEYS[i], 0);
        }
        return values;
    }

    public static synchronized void event(Context context, String message) {
        if (context == null || message == null || message.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old;
        try {
            old = new JSONArray(prefs.getString(EVENTS, "[]"));
        } catch (JSONException error) {
            old = new JSONArray();
        }

        String safe = message.trim();
        if (safe.length() > 180) safe = safe.substring(0, 177) + "...";
        JSONArray next = new JSONArray();
        JSONObject entry = new JSONObject();
        try {
            entry.put("time", System.currentTimeMillis());
            entry.put("message", safe);
            next.put(entry);
            for (int i = 0; i < old.length() && i < 11; i++) {
                JSONObject previous = old.optJSONObject(i);
                if (previous != null) next.put(previous);
            }
        } catch (JSONException ignored) {
            return;
        }
        prefs.edit().putString(EVENTS, next.toString()).apply();
    }

    public static JSONArray getEvents(Context context) {
        if (context == null) return new JSONArray();
        try {
            return new JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(EVENTS, "[]"));
        } catch (JSONException error) {
            return new JSONArray();
        }
    }
}
