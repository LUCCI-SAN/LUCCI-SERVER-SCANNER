package com.luccisan.serverscanner;

import android.net.TrafficStats;
import android.os.SystemClock;

import java.util.Locale;

/**
 * Samples device-wide network byte counters and reports current receive/send throughput.
 * Values are instantaneous averages over the most recent sampling interval, not a speed test.
 */
final class NetworkSpeedMonitor {
    private static long previousRx = -1L;
    private static long previousTx = -1L;
    private static long previousSampleTime = -1L;

    private static volatile String downloadValue = "0.0 KB/s";
    private static volatile String uploadValue = "0.0 KB/s";

    private NetworkSpeedMonitor() {}

    static synchronized void sample() {
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        long now = SystemClock.elapsedRealtime();

        if (rx == TrafficStats.UNSUPPORTED || tx == TrafficStats.UNSUPPORTED) {
            downloadValue = "Unavailable";
            uploadValue = "Unavailable";
            previousRx = rx;
            previousTx = tx;
            previousSampleTime = now;
            return;
        }

        if (previousSampleTime > 0L && now > previousSampleTime
                && previousRx >= 0L && previousTx >= 0L
                && rx >= previousRx && tx >= previousTx) {
            double seconds = (now - previousSampleTime) / 1000.0;
            double downloadBytesPerSecond = (rx - previousRx) / seconds;
            double uploadBytesPerSecond = (tx - previousTx) / seconds;
            downloadValue = formatRate(downloadBytesPerSecond);
            uploadValue = formatRate(uploadBytesPerSecond);
        } else {
            downloadValue = "0.0 KB/s";
            uploadValue = "0.0 KB/s";
        }

        previousRx = rx;
        previousTx = tx;
        previousSampleTime = now;
    }

    static String getDownloadValue() {
        return downloadValue;
    }

    static String getUploadValue() {
        return uploadValue;
    }

    static String getDisplayValue() {
        return "↓ " + downloadValue + "\n↑ " + uploadValue;
    }

    private static String formatRate(double bytesPerSecond) {
        if (!Double.isFinite(bytesPerSecond) || bytesPerSecond < 0d) {
            return "Unavailable";
        }
        if (bytesPerSecond >= 1_000_000d) {
            return String.format(Locale.US, "%.2f MB/s", bytesPerSecond / 1_000_000d);
        }
        return String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1_000d);
    }
}
