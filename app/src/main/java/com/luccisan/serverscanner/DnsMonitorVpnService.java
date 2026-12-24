package com.luccisan.serverscanner;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

public class DnsMonitorVpnService extends VpnService {
    public static final String ACTION_START = "com.luccisan.serverscanner.DNS_START";
    public static final String ACTION_STOP = "com.luccisan.serverscanner.DNS_STOP";
    public static final String ACTION_MATCH_START = "com.luccisan.serverscanner.MATCH_START";
    public static final String ACTION_MATCH_END = "com.luccisan.serverscanner.MATCH_END";
    public static final String ACTION_FALLBACK_TEST_ARM = "com.luccisan.serverscanner.FALLBACK_TEST_ARM";
    public static final String ACTION_FALLBACK_TEST_CANCEL = "com.luccisan.serverscanner.FALLBACK_TEST_CANCEL";
    private static final String OPBR_PACKAGE = "com.bandainamcoent.opbrww";
    private static final String CHANNEL_ID = "lucci_dns_monitor";
    private static final int NOTIFICATION_ID = 7314;
    private static final String TUN_IPV4 = "10.74.0.1";

    private volatile boolean running;
    private volatile String lastFailedTcpEndpoint;
    private ParcelFileDescriptor vpnInterface;
    private LocalSocks5Server socksServer;
    private File hevConfig;
    private ConnectivityManager connectivityManager;
    private Network underlyingNetwork;
    private ConnectivityManager.NetworkCallback networkCallback;
    private LocationManager locationManager;
    private LocationListener backgroundLocationListener;
    private final Runnable locationCaptureTimeout = this::stopBackgroundLocationCapture;
    private final Handler watchdogHandler = new Handler(Looper.getMainLooper());
    private final Runnable engineWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            boolean healthy;
            try {
                healthy = HevTunnel.isRunning()
                        && socksServer != null && socksServer.isRunning();
            } catch (Throwable error) {
                healthy = false;
            }
            if (!healthy) {
                fail("توقف أحد مكونات محرك VPN؛ أُغلقت واجهة VPN لإعادة اتصال OPBR إلى مساره الطبيعي.");
                return;
            }
            try {
                ObservedTrafficStore.recordEngineStats(DnsMonitorVpnService.this, HevTunnel.stats());
                MatchServerTracker.tick(DnsMonitorVpnService.this);
                PreMatchUdpProbeTracker.flush(DnsMonitorVpnService.this);
                RelayDiagnostics.flush(DnsMonitorVpnService.this);
                DeviceTelemetry.recordIfDue(DnsMonitorVpnService.this);
            } catch (Throwable ignored) {
            }
            watchdogHandler.postDelayed(this, 500);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopMonitor();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_FALLBACK_TEST_ARM.equals(action)) {
            boolean armed = MatchServerTracker.armFallbackTest(this);
            RelayDiagnostics.event(this, armed
                    ? "تم تجهيز اختبار الانتقال من الإشعار."
                    : "تعذر تجهيز اختبار الانتقال: شغّل المحرك وابدأ الاختبار من الواجهة أثناء LOBBY.");
            if (running) {
                NotificationManager manager = getSystemService(NotificationManager.class);
                if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
            }
            return START_STICKY;
        }
        if (ACTION_FALLBACK_TEST_CANCEL.equals(action)) {
            MatchServerTracker.cancelFallbackTest(this, "طلب الإلغاء من الإشعار");
            if (running) {
                NotificationManager manager = getSystemService(NotificationManager.class);
                if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
            }
            return START_STICKY;
        }
        if (ACTION_MATCH_START.equals(action) || ACTION_MATCH_END.equals(action)) {
            String phase = ACTION_MATCH_START.equals(action) ? "MATCH" : "LOBBY";
            if (ACTION_MATCH_END.equals(action)) MatchServerTracker.forceLobby(this);
            else ObservedTrafficStore.setPhase(this, phase);
            if (running) {
                NotificationManager manager = getSystemService(NotificationManager.class);
                if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
            }
            return START_STICKY;
        }
        if (!running) startMonitor();
        return START_STICKY;
    }

    private void startMonitor() {
        createNotificationChannel();
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        LocalSocks5Server pendingSocks = null;
        try {
            ConnectivityManager connectivity = (ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
            Network underlying = connectivity == null ? null : connectivity.getActiveNetwork();
            LinkProperties linkProperties = underlying == null || connectivity == null
                    ? null : connectivity.getLinkProperties(underlying);

            InetAddress localIpv4 = findLocalIpv4(linkProperties);
            if (localIpv4 == null) {
                throw new IOException("تعذر تحديد عنوان IPv4 المحلي للشبكة الحالية.");
            }

            List<InetAddress> dnsServers = collectIpv4Dns(linkProperties);
            if (dnsServers.isEmpty()) {
                dnsServers.add(InetAddress.getByName("1.1.1.1"));
                dnsServers.add(InetAddress.getByName("8.8.8.8"));
            }

            // Hev runs on the same device. Bind the SOCKS UDP relay on all local
            // interfaces, then advertise loopback to Hev so its relay packets do
            // not get routed back into the VPN's default IPv4 route.
            RelayDiagnostics.beginSession(this);
            DeviceTelemetry.beginSession(this);
            UdpEndpointDiagnostics.beginSession();
            ObservedEndpointStore.beginSession(this);
            ObservedTrafficStore.beginSession(this);
            MatchServerTracker.beginSession(this);
            PreMatchUdpProbeTracker.beginSession(this);
            pendingSocks = new LocalSocks5Server(this, underlying,
                    InetAddress.getByName("0.0.0.0"),
                    new LocalSocks5Server.Observer() {
                @Override
                public void onDestination(String address, int port, String protocol) {
                    ObservedTrafficStore.record(DnsMonitorVpnService.this,
                            address, port, protocol);
                    MatchServerTracker.onObservedTraffic(DnsMonitorVpnService.this,
                            address, port, protocol);
                }

                @Override
                public void onUdpPacket(String address, int port, boolean outbound, byte[] payload) {
                    UdpEndpointDiagnostics.record(address, port, outbound, payload.length,
                            ObservedTrafficStore.getPhase(DnsMonitorVpnService.this));
                    PreMatchUdpProbeTracker.onDatagram(
                            DnsMonitorVpnService.this, address, port, outbound, payload);
                }

                @Override
                public boolean shouldDropUdp(String address, int port) {
                    return MatchServerTracker.shouldDropUdp(address, port);
                }

                @Override
                public void onTcpConnected(String address, int port, long connectMillis) {
                    ObservedTrafficStore.recordTcpConnect(
                            DnsMonitorVpnService.this, address, port, connectMillis);
                    String failed = lastFailedTcpEndpoint;
                    String connected = address + ":" + port;
                    if (failed != null && !failed.equals(connected)) {
                        RelayDiagnostics.event(DnsMonitorVpnService.this,
                                "مرشح انتقال TCP: نجح الاتصال بوجهة مختلفة " + connected
                                + " بعد فشل سابق للوجهة " + failed
                                + ". هذا مؤشر فقط وليس إثبات انتقال خادم المباراة.");
                    }
                    lastFailedTcpEndpoint = null;
                }

                @Override
                public void onTcpConnectFailed(String address, int port, String reason) {
                    lastFailedTcpEndpoint = address + ":" + port;
                    RelayDiagnostics.event(DnsMonitorVpnService.this,
                            "سُجل فشل TCP إلى " + lastFailedTcpEndpoint
                            + " (" + reason + "). نراقب الوجهة التالية دون حجب أي اتصال.");
                }

                @Override
                public void onDnsResolved(String domain, String address) {
                    ObservedEndpointStore.record(DnsMonitorVpnService.this, domain, address);
                    MatchServerTracker.onDnsResolved(DnsMonitorVpnService.this, domain, address);
                    PreMatchUdpProbeTracker.onDnsResolved(domain, address);
                    UdpEndpointDiagnostics.onDnsResolved(domain, address);
                }
            });
            int socksPort = pendingSocks.start();
            File config = writeHevConfig(socksPort);

            Builder builder = new Builder()
                    .setSession("LUCCI OPBR Traffic Engine")
                    .setMtu(1500)
                    .addAddress(TUN_IPV4, 30)
                    .addRoute("0.0.0.0", 0)
                    .addAllowedApplication(OPBR_PACKAGE);
            for (InetAddress dns : dnsServers) {
                builder.addDnsServer(dns);
            }
            if (underlying != null) {
                setUnderlyingNetworks(new Network[]{underlying});
            }

            vpnInterface = builder.establish();
            if (vpnInterface == null) {
                throw new IOException("تعذر إنشاء واجهة VPN. لم يبدأ توجيه حركة اللعبة.");
            }
            connectivityManager = connectivity;
            underlyingNetwork = underlying;
            registerNetworkWatcher(connectivity, underlying);

            if (!HevTunnel.start(config, vpnInterface)) {
                throw new IOException("تعذر تشغيل محرك Hev tun2socks.");
            }

            // JNI starts the native worker asynchronously. Give invalid configs/native
            // startup failures a short opportunity to report themselves before declaring
            // the VPN ready to the UI.
            for (int i = 0; i < 10; i++) {
                if (!HevTunnel.isRunning()) {
                    throw new IOException("محرك Hev توقف أثناء بدء التشغيل.");
                }
                try {
                    Thread.sleep(50);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("تمت مقاطعة بدء محرك VPN.");
                }
            }

            socksServer = pendingSocks;
            hevConfig = config;
            running = true;
            ObservedEndpointStore.setState(this, true,
                    "محرك VPN يعمل: تمرير TCP/UDP لـ OPBR عبر Hev دون حجب الخوادم. IPv4 فقط حالياً.");
            watchdogHandler.postDelayed(engineWatchdog, 500);
            startBackgroundLocationCapture();
        } catch (PackageManager.NameNotFoundException error) {
            if (pendingSocks != null) pendingSocks.close();
            fail("لم يتم العثور على OPBR بهذا المعرّف على الجهاز.");
        } catch (Exception error) {
            if (pendingSocks != null) pendingSocks.close();
            fail("تعذر بدء محرك VPN: "
                    + (error.getMessage() == null ? "خطأ غير معروف" : error.getMessage()));
        }
    }


    private void registerNetworkWatcher(ConnectivityManager manager, Network current) {
        if (manager == null || current == null || networkCallback != null) return;
        try {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                private boolean isVpnNetwork(Network network) {
                    NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                    return capabilities != null
                            && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                }

                @Override
                public void onAvailable(Network network) {
                    // Establishing our own VPN makes it the Android default network.
                    // Ignore that VPN callback; it is not a change to the physical uplink.
                    if (network == null || isVpnNetwork(network)) return;
                    if (underlyingNetwork != null && !network.equals(underlyingNetwork)
                            && (running || vpnInterface != null)) {
                        watchdogHandler.post(() -> fail(
                                "تغيرت الشبكة الأساسية؛ أُغلق النفق لتجنب استخدام عنوان محلي قديم."));
                    }
                }

                @Override
                public void onLost(Network network) {
                    // The VPN interface itself may be reported as lost during teardown.
                    if (network == null || isVpnNetwork(network)) return;
                    if (network.equals(underlyingNetwork)
                            && (running || vpnInterface != null)) {
                        watchdogHandler.post(() -> fail(
                                "فُقد اتصال الإنترنت الأساسي؛ أُغلق النفق لإعادة OPBR إلى المسار الطبيعي."));
                    }
                }
            };
            manager.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception error) {
            networkCallback = null;
        }
    }

    private List<InetAddress> collectIpv4Dns(LinkProperties properties) {
        List<InetAddress> result = new ArrayList<>();
        if (properties == null) return result;
        for (InetAddress dns : properties.getDnsServers()) {
            if (dns instanceof Inet4Address && !result.contains(dns)) result.add(dns);
        }
        return result;
    }

    private InetAddress findLocalIpv4(LinkProperties properties) {
        if (properties != null) {
            for (LinkAddress linkAddress : properties.getLinkAddresses()) {
                InetAddress address = linkAddress.getAddress();
                if (address instanceof Inet4Address && !address.isLoopbackAddress()
                        && !address.isLinkLocalAddress() && !address.isAnyLocalAddress()) {
                    return address;
                }
            }
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) continue;
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress() && !address.isAnyLocalAddress()) {
                        return address;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private File writeHevConfig(int socksPort) throws IOException {
        File directory = new File(getFilesDir(), "hev");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("تعذر إنشاء مجلد إعدادات محرك Hev.");
        }
        File config = new File(directory, "hev-opbr.yml");
        String yaml = "tunnel:\n"
                + "  name: tun0\n"
                + "  mtu: 1500\n"
                + "  multi-queue: false\n"
                + "  ipv4: " + TUN_IPV4 + "\n"
                + "  icmp: 'off'\n"
                + "socks5:\n"
                + "  port: " + socksPort + "\n"
                + "  address: 127.0.0.1\n"
                + "  udp-address: 127.0.0.1\n"
                + "  domain-address-type: unspec\n"
                + "  udp: 'udp'\n"
                + "misc:\n"
                + "  task-stack-size: 49152\n"
                + "  tcp-buffer-size: 8192\n"
                + "  udp-recv-buffer-size: 262144\n"
                + "  udp-copy-buffer-nums: 8\n"
                + "  max-session-count: 256\n"
                + "  connect-timeout: 8000\n"
                + "  tcp-read-write-timeout: 180000\n"
                + "  udp-new-timeout: 10000\n"
                + "  udp-read-write-timeout: 45000\n"
                + "  log-level: warn\n";
        try (FileOutputStream output = new FileOutputStream(config, false)) {
            output.write(yaml.getBytes(StandardCharsets.UTF_8));
            output.flush();
        }
        return config;
    }

    private void fail(String message) {
        RelayDiagnostics.event(this, "VPN_ENGINE_FAILURE: " + message);
        running = false;
        stopBackgroundLocationCapture();
        stopEngineResources();
        ObservedEndpointStore.setState(this, false, message);
        stopForeground(true);
        stopSelf();
    }

    private void stopEngineResources() {
        watchdogHandler.removeCallbacks(engineWatchdog);
        if (connectivityManager != null && networkCallback != null) {
            try { connectivityManager.unregisterNetworkCallback(networkCallback); }
            catch (Exception ignored) {}
        }
        networkCallback = null;
        connectivityManager = null;
        underlyingNetwork = null;
        try { HevTunnel.stop(); } catch (Throwable ignored) {}
        if (socksServer != null) {
            socksServer.close();
            socksServer = null;
        }
        try {
            if (vpnInterface != null) vpnInterface.close();
        } catch (IOException ignored) {
        }
        vpnInterface = null;
    }

    private void stopMonitor() {
        running = false;
        stopBackgroundLocationCapture();
        MatchServerTracker.cancelFallbackTest(this, "تم إيقاف محرك VPN");
        stopEngineResources();
        ObservedEndpointStore.setState(this, false, "المراقبة متوقفة");
        stopForeground(true);
    }

    @Override
    public void onRevoke() {
        RelayDiagnostics.event(this, "VPN_REVOKED_BY_ANDROID: سُحبت صلاحية واجهة VPN.");
        stopMonitor();
        stopSelf();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        RelayDiagnostics.event(this, "TASK_REMOVED: أُزيلت بطاقة LUCCI من التطبيقات الأخيرة؛ خدمة VPN مستمرة ما لم يوقفها النظام.");
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        // A failure has already stored its specific reason. Do not overwrite it
        // with the generic user-stop state during Android service teardown.
        if (running || vpnInterface != null || socksServer != null) {
            stopMonitor();
        } else {
            stopBackgroundLocationCapture();
        }
        super.onDestroy();
    }

    private void startBackgroundLocationCapture() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            RelayDiagnostics.event(this, "LOCATION_UNAVAILABLE: صلاحية الموقع التقريبي غير ممنوحة.");
            return;
        }
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) {
            RelayDiagnostics.event(this, "LOCATION_UNAVAILABLE: خدمة الموقع غير متاحة.");
            return;
        }

        long newestTime = 0L;
        String[] providers = new String[]{
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
        };
        for (String provider : providers) {
            try {
                if (!locationManager.isProviderEnabled(provider)) continue;
                Location last = locationManager.getLastKnownLocation(provider);
                if (last != null && last.getTime() > newestTime) {
                    newestTime = last.getTime();
                    saveBackgroundLocation(last, "last-known");
                }
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }

        backgroundLocationListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (location == null) return;
                saveBackgroundLocation(location, "fresh");
                stopBackgroundLocationCapture();
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, android.os.Bundle extras) { }
        };

        boolean requested = false;
        for (String provider : new String[]{
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER
        }) {
            try {
                if (!locationManager.isProviderEnabled(provider)) continue;
                locationManager.requestLocationUpdates(provider, 0L, 0f,
                        backgroundLocationListener, Looper.getMainLooper());
                requested = true;
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (requested) {
            watchdogHandler.removeCallbacks(locationCaptureTimeout);
            watchdogHandler.postDelayed(locationCaptureTimeout, 25000L);
            RelayDiagnostics.event(this, "LOCATION_CAPTURE_STARTED: طلب موقع تقريبي من Android في الخدمة المستمرة.");
        } else {
            RelayDiagnostics.event(this, "LOCATION_UNAVAILABLE: لا يوجد مزود موقع مفعّل؛ فعّل خدمات الموقع.");
        }
    }

    private void saveBackgroundLocation(Location location, String source) {
        long age = System.currentTimeMillis() - location.getTime();
        if (age < 0L || age > 7L * 24L * 60L * 60L * 1000L) return;
        getSharedPreferences("lucci_local_location", MODE_PRIVATE).edit()
                .putFloat("latitude", (float) location.getLatitude())
                .putFloat("longitude", (float) location.getLongitude())
                .putLong("captured_at", location.getTime())
                .apply();
        RelayDiagnostics.event(this, "LOCATION_CAPTURED: تم حفظ موقع تقريبي محلياً (" + source
                + ")؛ الدقة المعلنة نحو " + Math.round(location.getAccuracy()) + " متر.");
    }

    private void stopBackgroundLocationCapture() {
        watchdogHandler.removeCallbacks(locationCaptureTimeout);
        if (locationManager != null && backgroundLocationListener != null) {
            try { locationManager.removeUpdates(backgroundLocationListener); }
            catch (SecurityException ignored) { }
        }
        backgroundLocationListener = null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "LUCCI OPBR VPN Engine", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("تشغيل LUCCI واكتشاف سيرفرات OPBR في الخلفية.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        int flags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent content = PendingIntent.getActivity(this, 0, open, flags);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle("LUCCI — محرك اللعبة")
                .setContentText("اكتشاف سيرفرات OPBR يعمل في الخلفية.")
                .setContentIntent(content)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }
}
