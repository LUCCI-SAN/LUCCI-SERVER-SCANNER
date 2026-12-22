package com.luccisan.serverscanner;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.InetAddress;

/** Low-rate (10 s) device/network timeline; never reads or stores packet payloads. */
public final class DeviceTelemetry {
    private static final String PREFS = "lucci_device_telemetry";
    private static final String SAMPLES = "samples";
    private static final String LAST_ELAPSED = "last_elapsed";
    private static final long INTERVAL_MS = 10_000L;
    private static final int MAX_SAMPLES = 120;

    private DeviceTelemetry() {}

    public static synchronized void beginSession(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .clear().putString(SAMPLES, "[]").putLong(LAST_ELAPSED, 0L).apply();
        recordIfDue(context, true);
    }

    public static synchronized void recordIfDue(Context context) {
        recordIfDue(context, false);
    }

    private static void recordIfDue(Context context, boolean force) {
        if (context == null) return;
        long elapsed = SystemClock.elapsedRealtime();
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long last = prefs.getLong(LAST_ELAPSED, 0L);
        if (!force && last > 0 && elapsed - last < INTERVAL_MS) return;
        JSONObject sample = new JSONObject();
        try {
            sample.put("wallTimeEpochMs", System.currentTimeMillis());
            sample.put("elapsedRealtimeMs", elapsed);
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(memory);
                sample.put("availableMemoryBytes", memory.availMem);
                sample.put("lowMemory", memory.lowMemory);
            }
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                sample.put("batteryLevelPercent", battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1));
                sample.put("batteryTemperatureTenthsC", battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1));
                sample.put("batteryVoltageMv", battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1));
                sample.put("batteryPlugged", battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0));
            }
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                sample.put("powerSaveMode", pm.isPowerSaveMode());
                if (Build.VERSION.SDK_INT >= 29) sample.put("thermalStatus", pm.getCurrentThermalStatus());
            }
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network active = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities caps = active == null || cm == null ? null : cm.getNetworkCapabilities(active);
            LinkProperties link = active == null || cm == null ? null : cm.getLinkProperties(active);
            sample.put("activeNetworkPresent", active != null);
            if (caps != null) {
                sample.put("validated", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
                sample.put("wifi", caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
                sample.put("cellular", caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
                sample.put("downstreamKbps", caps.getLinkDownstreamBandwidthKbps());
                sample.put("upstreamKbps", caps.getLinkUpstreamBandwidthKbps());
                if (Build.VERSION.SDK_INT >= 29) sample.put("signalStrengthDbm", caps.getSignalStrength());
            }
            if (link != null) {
                sample.put("interfaceName", link.getInterfaceName());
                JSONArray dns = new JSONArray();
                for (InetAddress address : link.getDnsServers()) dns.put(address.getHostAddress());
                sample.put("dnsServers", dns);
            }
            JSONArray all;
            try { all = new JSONArray(prefs.getString(SAMPLES, "[]")); }
            catch (JSONException ignored) { all = new JSONArray(); }
            all.put(sample);
            JSONArray limited = new JSONArray();
            int first = Math.max(0, all.length() - MAX_SAMPLES);
            for (int i = first; i < all.length(); i++) limited.put(all.opt(i));
            prefs.edit().putString(SAMPLES, limited.toString())
                    .putLong(LAST_ELAPSED, elapsed).apply();
        } catch (Exception ignored) {
            // A failed optional sample must never affect VPN forwarding.
        }
    }

    public static JSONArray snapshot(Context context) {
        try {
            return new JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(SAMPLES, "[]"));
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }
}
