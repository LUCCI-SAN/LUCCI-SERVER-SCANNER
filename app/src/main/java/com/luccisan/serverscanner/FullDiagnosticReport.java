package com.luccisan.serverscanner;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetAddress;
import java.util.TimeZone;

/** Builds one privacy-conscious, passive snapshot of all diagnostic data available to the app. */
public final class FullDiagnosticReport {
    private FullDiagnosticReport() {}

    public static JSONObject build(Context context) throws Exception {
        PreMatchUdpProbeTracker.flush(context);
        RelayDiagnostics.flush(context);
        JSONObject root = new JSONObject();
        long now = System.currentTimeMillis();
        root.put("schema", "lucci.full-diagnostic.v2");
        root.put("generatedAtEpochMs", now);
        java.text.SimpleDateFormat utcFormat = new java.text.SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        root.put("generatedAtUtc", utcFormat.format(new java.util.Date(now)));
        root.put("phase", ObservedTrafficStore.getPhase(context));
        root.put("engineStatus", ObservedEndpointStore.getStatus(context));
        root.put("engineRunning", ObservedEndpointStore.isRunning(context));
        root.put("deviceUptimeMs", SystemClock.elapsedRealtime());

        JSONObject app = new JSONObject();
        PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        app.put("package", context.getPackageName());
        app.put("versionName", pi.versionName == null ? "unknown" : pi.versionName);
        app.put("versionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        root.put("app", app);

        JSONObject device = new JSONObject();
        device.put("manufacturer", Build.MANUFACTURER);
        device.put("model", Build.MODEL);
        device.put("device", Build.DEVICE);
        device.put("androidRelease", Build.VERSION.RELEASE);
        device.put("sdkInt", Build.VERSION.SDK_INT);
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            device.put("availableMemoryBytes", mi.availMem);
            device.put("totalMemoryBytes", mi.totalMem);
            device.put("lowMemory", mi.lowMemory);
            device.put("memoryThresholdBytes", mi.threshold);
        }
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            device.put("batteryLevelPercent", battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1));
            device.put("batteryScale", battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1));
            device.put("batteryStatus", battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1));
            device.put("batteryPlugged", battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0));
            device.put("batteryTemperatureTenthsC", battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1));
            device.put("batteryVoltageMv", battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1));
        }
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            device.put("powerSaveMode", pm.isPowerSaveMode());
            if (Build.VERSION.SDK_INT >= 29) device.put("thermalStatus", pm.getCurrentThermalStatus());
        }
        root.put("device", device);

        JSONObject network = new JSONObject();
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network active = cm == null ? null : cm.getActiveNetwork();
        NetworkCapabilities caps = active == null || cm == null ? null : cm.getNetworkCapabilities(active);
        LinkProperties lp = active == null || cm == null ? null : cm.getLinkProperties(active);
        network.put("activeNetworkPresent", active != null);
        if (caps != null) {
            network.put("validated", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
            network.put("internetCapability", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
            network.put("wifi", caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
            network.put("cellular", caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
            network.put("ethernet", caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
            network.put("downstreamKbps", caps.getLinkDownstreamBandwidthKbps());
            network.put("upstreamKbps", caps.getLinkUpstreamBandwidthKbps());
            if (Build.VERSION.SDK_INT >= 29) network.put("signalStrengthDbm", caps.getSignalStrength());
        }
        if (lp != null) {
            network.put("interfaceName", lp.getInterfaceName());
            JSONArray dns = new JSONArray();
            for (InetAddress address : lp.getDnsServers()) dns.put(address.getHostAddress());
            network.put("dnsServers", dns);
            network.put("linkAddresses", lp.getLinkAddresses().toString());
        }
        root.put("network", network);

        JSONObject engine = new JSONObject();
        long[] hs;
        try { hs = HevTunnel.stats(); } catch (Throwable error) { hs = null; }
        engine.put("hevRunning", safeHevRunning());
        if (hs != null) {
            JSONArray values = new JSONArray();
            for (long value : hs) values.put(value);
            engine.put("hevNativeStatsRaw", values);
        } else engine.put("hevNativeStatsAvailable", false);
        long[] es = ObservedTrafficStore.getEngineStats(context);
        JSONObject engineStats = new JSONObject();
        engineStats.put("txPackets", es.length > 0 ? es[0] : 0);
        engineStats.put("txBytes", es.length > 1 ? es[1] : 0);
        engineStats.put("rxPackets", es.length > 2 ? es[2] : 0);
        engineStats.put("rxBytes", es.length > 3 ? es[3] : 0);
        engine.put("persistedTunnelStats", engineStats);
        root.put("engine", engine);

        JSONObject relay = new JSONObject();
        long[] counters = RelayDiagnostics.snapshot(context);
        String[] names = {
            "socksAccepts","socksGreetings","socksRequests","socksBadHandshakes",
            "socksUnsupportedCommands","tcpAttempts","tcpSuccess","tcpFailures",
            "tcpGameToServerBytes","tcpServerToGameBytes","tcpCopyErrors",
            "udpAssociationAttempts","udpAssociationSuccess","udpGameToServerPackets",
            "udpGameToServerBytes","udpServerToGamePackets","udpServerToGameBytes",
            "udpUnmatchedResponses","udpSendFailures","udpReplyFailures","udpMalformed",
            "udpResolveFailures","udpDnsQueries","udpRepliesForwarded","udpAssociationFailures"
        };
        for (int i = 0; i < names.length; i++) relay.put(names[i], i < counters.length ? counters[i] : 0);
        root.put("relayCounters", relay);

        root.put("matchDetection", MatchServerTracker.snapshot(context));
        root.put("passiveRttFeasibility", PreMatchUdpProbeTracker.matchRttFeasibilitySnapshot());
        root.put("passiveUdpAnalysis", PreMatchUdpProbeTracker.snapshot(context));
        root.put("udpEndpointDiagnostics", UdpEndpointDiagnostics.snapshot());
        root.put("observedDestinations", ObservedTrafficStore.getDestinations(context));
        root.put("dnsAssociations", ObservedEndpointStore.getEndpoints(context));
        root.put("dnsAssociationsCurrentSession", ObservedEndpointStore.getCurrentSessionEndpoints(context));
        JSONObject coverage = new JSONObject();
        coverage.put("udpAllPortsObservedAtRelay", true);
        coverage.put("udpPayloadContentsStored", false);
        coverage.put("dnsMappingUsedForMatchDetectionIsCurrentSessionOnly", true);
        coverage.put("activeTcp443EndpointChecksEnabled", false);
        coverage.put("legacyUdp6001DropTestEnabled", false);
        coverage.put("forwardedUdpPacketModificationEnabled", false);
        coverage.put("ipv4TunnelOnly", true);
        coverage.put("udpGapSamplesAreRtt", false);
        coverage.put("bidirectionalUdpAloneProvesMatchServer", false);
        coverage.put("payloadReturnCorrelationUsesCrc32AndLengthFingerprint", true);
        coverage.put("payloadFingerprintReturnSamplesAreValidatedRtt", false);
        root.put("diagnosticCoverage", coverage);
        root.put("relayEvents", RelayDiagnostics.getEvents(context));
        root.put("deviceNetworkTimeline", DeviceTelemetry.snapshot(context));
        JSONObject limits = new JSONObject();
        limits.put("payloadBytesStored", false);
        limits.put("payloadBytesPersisted", false);
        limits.put("tokenValuesPersisted", false);
        limits.put("transientTokenValuesHeldInMemoryForCorrelation", true);
        limits.put("activeProbesSent", false);
        limits.put("activeTcpConnectChecksEnabled", false);
        limits.put("automaticBlockingEnabled", false);
        limits.put("legacyFaultInjectionEnabled", false);
        limits.put("forwardedUdpPacketModificationEnabled", false);
        limits.put("packetDelayOrDropByDiagnosticCapture", false);
        limits.put("ipv4TunnelOnly", true);
        limits.put("matchPhaseIsNetworkHeuristic", true);
        limits.put("packetGapIsNotRtt", true);
        limits.put("packetCountsDoNotProveLoss", true);
        limits.put("tcpConnectTimeIsNotGameRtt", true);
        root.put("interpretationLimits", limits);
        return root;
    }

    private static boolean safeHevRunning() {
        try { return HevTunnel.isRunning(); } catch (Throwable ignored) { return false; }
    }
}
