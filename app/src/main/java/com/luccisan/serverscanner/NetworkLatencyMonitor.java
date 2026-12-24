package com.luccisan.serverscanner;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Measures a small HTTPS round-trip to a public connectivity endpoint over the
 * underlying Wi-Fi/cellular network, explicitly bypassing the app VPN when possible.
 * This is general network RTT, not OPBR match-server latency.
 */
final class NetworkLatencyMonitor {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static volatile String display = "Checking…";
    private static volatile long lastAttempt;
    private static volatile long lastSuccess;
    private static volatile long lastMs = -1L;

    private NetworkLatencyMonitor() {}

    static String getDisplayValue() {
        if (lastMs >= 0L && System.currentTimeMillis() - lastSuccess < 30000L) {
            return lastMs + " ms";
        }
        return display;
    }

    static void refreshIfDue(Context context, Handler handler) {
        long now = System.currentTimeMillis();
        if (now - lastAttempt < 10000L) return;
        synchronized (NetworkLatencyMonitor.class) {
            if (now - lastAttempt < 10000L) return;
            lastAttempt = now;
        }
        EXECUTOR.execute(() -> {
            long started = System.nanoTime();
            HttpURLConnection connection = null;
            try {
                ConnectivityManager cm = (ConnectivityManager)
                        context.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network selected = null;
                if (cm != null) {
                    for (Network network : cm.getAllNetworks()) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                                || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) continue;
                        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                            selected = network;
                            break;
                        }
                    }
                }
                URL url = new URL("https://www.google.com/generate_204");
                connection = selected != null
                        ? (HttpURLConnection) selected.openConnection(url)
                        : (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(3000);
                connection.setReadTimeout(3000);
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("GET");
                int code = connection.getResponseCode();
                long elapsed = (System.nanoTime() - started) / 1_000_000L;
                if (code == 204 || (code >= 200 && code < 400)) {
                    lastMs = elapsed;
                    lastSuccess = System.currentTimeMillis();
                    display = elapsed + " ms";
                } else {
                    display = "Unavailable";
                }
            } catch (Exception e) {
                display = "Unavailable";
            } finally {
                if (connection != null) connection.disconnect();
                handler.post(() -> { /* MainActivity refreshes visible values on its next tick. */ });
            }
        });
    }
}
