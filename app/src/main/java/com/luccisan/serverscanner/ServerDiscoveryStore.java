package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/** Stores metadata-only observations of match-pattern DNS names on this device. */
public final class ServerDiscoveryStore {
    private static final String PREFS = "lucci_server_discoveries";
    private static final String KEY = "observed";
    private static final int MAX_RECORDS = 150;

    private ServerDiscoveryStore() {}

    public static synchronized void record(Context context, String hostname, String ip) {
        if (context == null || hostname == null || ip == null) return;
        String normalizedHost = hostname.trim().toLowerCase(Locale.ROOT);
        String normalizedIp = ip.trim();
        if (!MatchServerTracker.isMatchDomain(normalizedHost) || normalizedIp.isEmpty()) return;

        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray current;
        try {
            current = new JSONArray(prefs.getString(KEY, "[]"));
        } catch (JSONException error) {
            current = new JSONArray();
        }

        long now = System.currentTimeMillis();
        boolean found = false;
        JSONArray updated = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject item = current.optJSONObject(i);
            if (item == null) continue;
            if (normalizedHost.equals(item.optString("hostname"))
                    && normalizedIp.equals(item.optString("ip"))) {
                try {
                    item.put("lastSeenEpochMs", now);
                    item.put("observations", item.optInt("observations", 0) + 1);
                    item.put("evidence", "dns-pattern-only");
                } catch (JSONException ignored) { }
                found = true;
            }
            updated.put(item);
        }

        if (!found) {
            JSONObject item = new JSONObject();
            try {
                item.put("hostname", normalizedHost);
                item.put("ip", normalizedIp);
                item.put("firstSeenEpochMs", now);
                item.put("lastSeenEpochMs", now);
                item.put("observations", 1);
                item.put("regionToken", regionToken(normalizedHost));
                item.put("evidence", "dns-pattern-only");
                item.put("uploaded", false);
                updated.put(item);
            } catch (JSONException ignored) { }
        }

        while (updated.length() > MAX_RECORDS) {
            JSONArray trimmed = new JSONArray();
            for (int i = 1; i < updated.length(); i++) trimmed.put(updated.opt(i));
            updated = trimmed;
        }
        prefs.edit().putString(KEY, updated.toString()).apply();
    }

    public static synchronized JSONArray snapshot(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            return new JSONArray(prefs.getString(KEY, "[]"));
        } catch (JSONException error) {
            return new JSONArray();
        }
    }

    private static String regionToken(String hostname) {
        int prefixLength = "obr-".length();
        int actIndex = hostname.indexOf("-act-", prefixLength);
        if (!hostname.startsWith("obr-") || actIndex <= prefixLength
                || !hostname.endsWith(".bounty-rush.com")) return "unknown";
        return hostname.substring(prefixLength, actIndex).toLowerCase(Locale.ROOT);
    }
}
