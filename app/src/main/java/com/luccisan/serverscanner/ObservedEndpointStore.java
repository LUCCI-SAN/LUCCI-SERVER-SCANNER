package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

public final class ObservedEndpointStore {
    private static final String PREFS = "lucci_dns_observer";
    private static final String KEY_ENDPOINTS = "endpoints";
    private ObservedEndpointStore() {}

    public static synchronized void record(Context context, String domain, String ip) {
        if (domain == null || domain.trim().isEmpty() || ip == null || ip.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old = getEndpoints(context);
        JSONArray next = new JSONArray();
        Set<String> seen = new HashSet<>();
        String key = domain.toLowerCase() + "|" + ip;
        long now = System.currentTimeMillis();

        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            String existingKey = item.optString("domain", "").toLowerCase()
                    + "|" + item.optString("ip", "");
            if (!existingKey.equals(key) && seen.add(existingKey)) {
                next.put(item);
            }
        }
        JSONObject fresh = new JSONObject();
        try {
            fresh.put("domain", domain);
            fresh.put("ip", ip);
            fresh.put("lastSeen", now);
            fresh.put("source", "OPBR DNS");
            next.put(fresh);
        } catch (JSONException ignored) { return; }

        JSONArray limited = new JSONArray();
        int start = Math.max(0, next.length() - 100);
        for (int i = start; i < next.length(); i++) limited.put(next.opt(i));
        prefs.edit().putString(KEY_ENDPOINTS, limited.toString())
                .putLong("last_observed", now).apply();
    }


    public static synchronized void recordProbe(Context context, String ip,
                                                  boolean reachable, long tcpMillis) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old = getEndpoints(context);
        JSONArray next = new JSONArray();
        String quality = !reachable ? "تعذر TCP/443"
                : tcpMillis <= 80 ? "سريع"
                : tcpMillis <= 150 ? "جيد"
                : tcpMillis <= 250 ? "متوسط" : "بطيء";
        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            if (ip.equals(item.optString("ip", ""))) {
                try {
                    item.put("tcpTested", true);
                    item.put("tcpReachable", reachable);
                    item.put("tcpMillis", reachable ? tcpMillis : -1);
                    item.put("quality", quality);
                    item.put("testedAt", System.currentTimeMillis());
                } catch (JSONException ignored) {}
            }
            next.put(item);
        }
        prefs.edit().putString(KEY_ENDPOINTS, next.toString()).apply();
    }

    public static JSONArray getEndpoints(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ENDPOINTS, "[]");
        try { return new JSONArray(raw); }
        catch (JSONException error) { return new JSONArray(); }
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
