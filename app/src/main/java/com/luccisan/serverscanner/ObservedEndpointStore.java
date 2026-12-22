package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.UUID;

public final class ObservedEndpointStore {
    private static final String PREFS = "lucci_dns_observer";
    private static final String KEY_ENDPOINTS = "endpoints";
    private static final int MAX_ENDPOINTS = 150;
    private ObservedEndpointStore() {}

    public static synchronized void beginSession(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray existing = getEndpoints(context);
        JSONArray migrated = new JSONArray();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject item = existing.optJSONObject(i);
            if (item == null) continue;
            // Remove legacy TCP/443 probe labels from reports created by older builds.
            item.remove("tcpTested");
            item.remove("tcpReachable");
            item.remove("tcpMillis");
            item.remove("quality");
            item.remove("testedAt");
            migrated.put(item);
        }
        prefs.edit().putString(KEY_ENDPOINTS, migrated.toString())
                .putString("active_session", UUID.randomUUID().toString()).apply();
    }

    public static synchronized void record(Context context, String domain, String ip) {
        if (domain == null || domain.trim().isEmpty() || ip == null || ip.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old = getEndpoints(context);
        JSONArray next = new JSONArray();
        String normalizedDomain = domain.trim().toLowerCase(java.util.Locale.ROOT);
        String session = prefs.getString("active_session", "unknown");
        long now = System.currentTimeMillis();
        boolean updated = false;

        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            boolean match = normalizedDomain.equals(item.optString("domain", "").toLowerCase(java.util.Locale.ROOT))
                    && ip.equals(item.optString("ip", ""));
            if (match && !updated) {
                try {
                    long firstSeen = item.optLong("firstSeen", now);
                    int observations = item.optInt("observations", 1) + 1;
                    int sessions = item.optInt("sessionsSeen", 1);
                    String previousSession = item.optString("lastSession", "");
                    if (!session.equals(previousSession)) sessions++;
                    item.put("domain", domain.trim());
                    item.put("ip", ip);
                    item.put("firstSeen", firstSeen);
                    item.put("lastSeen", now);
                    item.put("observations", observations);
                    item.put("sessionsSeen", sessions);
                    item.put("lastSession", session);
                    item.put("source", "OPBR DNS");
                } catch (JSONException ignored) {}
                next.put(item);
                updated = true;
            } else if (!match) {
                next.put(item);
            }
        }

        if (!updated) {
            JSONObject fresh = new JSONObject();
            try {
                fresh.put("domain", domain.trim());
                fresh.put("ip", ip);
                fresh.put("firstSeen", now);
                fresh.put("lastSeen", now);
                fresh.put("observations", 1);
                fresh.put("sessionsSeen", 1);
                fresh.put("lastSession", session);
                fresh.put("source", "OPBR DNS");
                next.put(fresh);
            } catch (JSONException ignored) { return; }
        }

        JSONArray limited = new JSONArray();
        int start = Math.max(0, next.length() - MAX_ENDPOINTS);
        for (int i = start; i < next.length(); i++) limited.put(next.opt(i));
        prefs.edit().putString(KEY_ENDPOINTS, limited.toString())
                .putLong("last_observed", now).apply();
    }

    public static JSONArray getEndpoints(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ENDPOINTS, "[]");
        try { return new JSONArray(raw); }
        catch (JSONException error) { return new JSONArray(); }
    }

    public static JSONArray getCurrentSessionEndpoints(Context context) {
        JSONArray current = new JSONArray();
        if (context == null) return current;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String session = prefs.getString("active_session", "unknown");
        JSONArray all = getEndpoints(context);
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item == null || !session.equals(item.optString("lastSession", ""))) continue;
            current.put(item);
        }
        return current;
    }


    public static boolean isRunning(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("running", false);
    }

    public static String getStatus(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("status", "المراقبة متوقفة");
    }

    public static void setState(Context context, boolean running, String status) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("running", running).putString("status", status).apply();
    }
}