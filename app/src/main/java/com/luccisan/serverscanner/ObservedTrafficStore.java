package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.UUID;

/** Stores destinations seen by the local SOCKS relay, separately from DNS answers. */
public final class ObservedTrafficStore {
    private static final String PREFS = "lucci_observed_traffic";
    private static final String KEY_DESTINATIONS = "destinations";
    private static final int MAX_DESTINATIONS = 250;

    private ObservedTrafficStore() {}

    public static synchronized void beginSession(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("active_session", UUID.randomUUID().toString())
                .putLong("tx_packets", 0)
                .putLong("tx_bytes", 0)
                .putLong("rx_packets", 0)
                .putLong("rx_bytes", 0)
                .putString("phase", "LOBBY")
                .apply();
    }

    public static synchronized void record(Context context, String address,
                                           int port, String protocol) {
        if (context == null || address == null || address.trim().isEmpty()
                || port < 1 || port > 65535 || protocol == null) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old = getDestinations(context);
        JSONArray next = new JSONArray();
        String normalized = address.trim().toLowerCase(java.util.Locale.ROOT);
        String proto = protocol.trim().toUpperCase(java.util.Locale.ROOT);
        String session = prefs.getString("active_session", "unknown");
        long now = System.currentTimeMillis();
        boolean updated = false;

        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            boolean match = normalized.equals(item.optString("address", "").toLowerCase(java.util.Locale.ROOT))
                    && port == item.optInt("port", -1)
                    && proto.equals(item.optString("protocol", ""));
            if (match && !updated) {
                try {
                    int sessions = item.optInt("sessionsSeen", 1);
                    if (!session.equals(item.optString("lastSession", ""))) sessions++;
                    item.put("lastSeen", now);
                    item.put("observations", item.optInt("observations", 0) + 1);
                    String phase = prefs.getString("phase", "LOBBY");
                    String phaseKey = "MATCH".equals(phase) ? "matchObservations" : "lobbyObservations";
                    item.put(phaseKey, item.optInt(phaseKey, 0) + 1);
                    item.put("sessionsSeen", sessions);
                    item.put("lastSession", session);
                } catch (JSONException ignored) {}
                next.put(item);
                updated = true;
            } else if (!match) {
                next.put(item);
            }
        }

        if (!updated) {
            JSONObject item = new JSONObject();
            try {
                item.put("address", normalized);
                item.put("port", port);
                item.put("protocol", proto);
                item.put("firstSeen", now);
                item.put("lastSeen", now);
                item.put("observations", 1);
                String phase = prefs.getString("phase", "LOBBY");
                item.put("MATCH".equals(phase) ? "matchObservations" : "lobbyObservations", 1);
                item.put("sessionsSeen", 1);
                item.put("lastSession", session);
                next.put(item);
            } catch (JSONException ignored) {
                return;
            }
        }

        JSONArray limited = new JSONArray();
        int start = Math.max(0, next.length() - MAX_DESTINATIONS);
        for (int i = start; i < next.length(); i++) limited.put(next.opt(i));
        prefs.edit().putString(KEY_DESTINATIONS, limited.toString())
                .putLong("last_observed", now).apply();
    }


    public static synchronized void recordTcpConnect(Context context, String address,
                                                       int port, long connectMillis) {
        if (connectMillis < 0) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old = getDestinations(context);
        JSONArray next = new JSONArray();
        String normalized = address.trim().toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            if (normalized.equals(item.optString("address", "").toLowerCase(java.util.Locale.ROOT))
                    && port == item.optInt("port", -1)
                    && "TCP".equals(item.optString("protocol", ""))) {
                try {
                    int count = item.optInt("tcpConnectCount", 0);
                    long total = item.optLong("tcpConnectTotalMs", 0);
                    item.put("tcpConnectCount", count + 1);
                    item.put("tcpConnectLastMs", connectMillis);
                    item.put("tcpConnectTotalMs", total + connectMillis);
                    item.put("tcpConnectAverageMs", (total + connectMillis) / (count + 1));
                    long min = item.optLong("tcpConnectMinMs", Long.MAX_VALUE);
                    item.put("tcpConnectMinMs", Math.min(min, connectMillis));
                } catch (JSONException ignored) {
                }
            }
            next.put(item);
        }
        prefs.edit().putString(KEY_DESTINATIONS, next.toString()).apply();
    }

    public static void setPhase(Context context, String phase) {
        if (context == null) return;
        String safe = "MATCH".equals(phase) ? "MATCH" : "LOBBY";
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("phase", safe).apply();
    }

    public static String getPhase(Context context) {
        if (context == null) return "LOBBY";
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("phase", "LOBBY");
    }

    public static void recordEngineStats(Context context, long[] stats) {
        if (context == null || stats == null || stats.length < 4) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong("tx_packets", stats[0])
                .putLong("tx_bytes", stats[1])
                .putLong("rx_packets", stats[2])
                .putLong("rx_bytes", stats[3])
                .apply();
    }

    public static long[] getEngineStats(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new long[]{
                prefs.getLong("tx_packets", 0),
                prefs.getLong("tx_bytes", 0),
                prefs.getLong("rx_packets", 0),
                prefs.getLong("rx_bytes", 0)
        };
    }

    public static JSONArray getDestinations(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_DESTINATIONS, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException error) {
            return new JSONArray();
        }
    }
}
