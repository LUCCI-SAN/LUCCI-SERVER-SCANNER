package com.luccisan.serverscanner;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.ArrayList;
import java.util.List;

public class DnsMonitorVpnService extends VpnService {
    public static final String ACTION_START = "com.luccisan.serverscanner.DNS_START";
    public static final String ACTION_STOP = "com.luccisan.serverscanner.DNS_STOP";
    private static final String OPBR_PACKAGE = "com.bandainamcoent.opbrww";
    private static final String CHANNEL_ID = "lucci_dns_monitor";
    private static final int NOTIFICATION_ID = 7314;
    private static final String TUN_DNS = "10.74.0.2";
    private volatile boolean running;
    private ParcelFileDescriptor vpnInterface;
    private Thread readerThread;
    private final List<InetAddress> upstreamDnsServers = new ArrayList<>();
    private final ExecutorService probeExecutor = Executors.newSingleThreadExecutor();
    private final Set<String> probedIps = ConcurrentHashMap.newKeySet();

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopMonitor();
            stopSelf();
            return START_NOT_STICKY;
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

        try {
            Network underlying = null;
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                underlying = cm.getActiveNetwork();
                if (underlying != null) {
                    LinkProperties lp = cm.getLinkProperties(underlying);
                    if (lp != null) {
                        for (InetAddress dns : lp.getDnsServers()) {
                            if (!upstreamDnsServers.contains(dns)) upstreamDnsServers.add(dns);
                        }
                    }
                }
            }
            InetAddress cloudflare = InetAddress.getByName("1.1.1.1");
            InetAddress google = InetAddress.getByName("8.8.8.8");
            if (!upstreamDnsServers.contains(cloudflare)) upstreamDnsServers.add(cloudflare);
            if (!upstreamDnsServers.contains(google)) upstreamDnsServers.add(google);

            Builder builder = new Builder()
                    .setSession("LUCCI OPBR DNS Observer")
                    .setMtu(1500)
                    .addAddress("10.74.0.1", 30)
                    .addDnsServer(TUN_DNS)
                    .addRoute(TUN_DNS, 32)
                    .addAllowedApplication(OPBR_PACKAGE);
            if (underlying != null) setUnderlyingNetworks(new Network[]{underlying});

            vpnInterface = builder.establish();
            if (vpnInterface == null) throw new IOException("تعذر إنشاء واجهة VPN.");
            running = true;
            ObservedEndpointStore.beginSession(this);
            ObservedEndpointStore.setState(this, true, "تتم مراقبة استعلامات DNS الخاصة بـ OPBR فقط");
            readerThread = new Thread(this::readPackets, "LucciDnsReader");
            readerThread.start();
        } catch (PackageManager.NameNotFoundException error) {
            fail("لم يتم العثور على OPBR بهذا المعرّف على الجهاز.");
        } catch (Exception error) {
            fail("تعذر بدء مراقبة DNS: " + (error.getMessage() == null ? "خطأ غير معروف" : error.getMessage()));
        }
    }

    private void readPackets() {
        byte[] buffer = new byte[32767];
        try (FileInputStream in = new FileInputStream(vpnInterface.getFileDescriptor());
             FileOutputStream out = new FileOutputStream(vpnInterface.getFileDescriptor())) {
            while (running && !Thread.currentThread().isInterrupted()) {
                int length = in.read(buffer);
                if (length <= 0) continue;
                handlePacket(buffer, length, out);
            }
        } catch (IOException error) {
            if (running) ObservedEndpointStore.setState(this, false, "توقفت قراءة واجهة VPN: " + error.getMessage());
        }
    }

    private void handlePacket(byte[] packet, int length, FileOutputStream out) {
        if (length < 28 || ((packet[0] >> 4) & 0x0F) != 4) return;
        int ipHeaderLength = (packet[0] & 0x0F) * 4;
        if (ipHeaderLength < 20 || length < ipHeaderLength + 8 || (packet[9] & 0xFF) != 17) return;
        int totalLength = readU16(packet, 2);
        if (totalLength > length || totalLength < ipHeaderLength + 8) return;
        int udpOffset = ipHeaderLength;
        int sourcePort = readU16(packet, udpOffset);
        int destPort = readU16(packet, udpOffset + 2);
        int udpLength = readU16(packet, udpOffset + 4);
        if (destPort != 53 || udpLength < 8 || udpOffset + udpLength > totalLength) return;

        byte[] query = new byte[udpLength - 8];
        System.arraycopy(packet, udpOffset + 8, query, 0, query.length);
        String domain = readQuestionName(query);
        if (domain == null || domain.isEmpty() || (readU16(query, 2) & 0x8000) != 0) return;

        byte[] response = forwardDns(query);
        if (response == null) return;
        for (String ip : readARecords(response)) {
            ObservedEndpointStore.record(this, domain, ip);
            probeEndpoint(ip);
        }

        byte[] reply = buildUdpReply(packet, ipHeaderLength, sourcePort, response);
        try { out.write(reply); out.flush(); }
        catch (IOException error) { ObservedEndpointStore.setState(this, false, "تعذرت إعادة استجابة DNS."); }
    }


    // TCP/443 is only a reachability/handshake indicator, not the game's match ping.
    // It is diagnostic metadata and never triggers filtering or DNS blocking.
    private void probeEndpoint(String ip) {
        if (probedIps.size() >= 80 || !probedIps.add(ip)) return;
        probeExecutor.execute(() -> {
            long started = System.nanoTime();
            boolean reachable = false;
            long elapsed = -1;
            try (Socket socket = new Socket()) {
                if (!protect(socket)) throw new IOException("تعذر حماية اتصال الاختبار من VPN.");
                socket.connect(new InetSocketAddress(ip, 443), 1800);
                elapsed = (System.nanoTime() - started) / 1_000_000L;
                reachable = true;
            } catch (Exception ignored) {
                // Closed TCP/443 is not proof that the game endpoint is offline.
            }
            ObservedEndpointStore.recordProbe(this, ip, reachable, elapsed);
        });
    }

    private byte[] forwardDns(byte[] query) {
        byte[] receiveBuffer = new byte[4096];
        for (InetAddress dns : upstreamDnsServers) {
            try (DatagramSocket socket = new DatagramSocket()) {
                if (!protect(socket)) continue;
                socket.setSoTimeout(1200);
                DatagramPacket request = new DatagramPacket(query, query.length,
                        new InetSocketAddress(dns, 53));
                socket.send(request);
                DatagramPacket reply = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                socket.receive(reply);
                byte[] data = new byte[reply.getLength()];
                System.arraycopy(reply.getData(), reply.getOffset(), data, 0, data.length);
                return data;
            } catch (Exception ignored) {
                // Retry the next configured or fallback resolver.
            }
        }
        return null;
    }

    private byte[] buildUdpReply(byte[] request, int ipHeaderLength,
                                 int originalSourcePort, byte[] dns) {
        int udpLength = 8 + dns.length;
        int total = 20 + udpLength;
        byte[] result = new byte[total];
        result[0] = 0x45;
        result[1] = 0;
        writeU16(result, 2, total);
        writeU16(result, 4, 0);
        writeU16(result, 6, 0x4000);
        result[8] = 64;
        result[9] = 17;
        System.arraycopy(request, 16, result, 12, 4);
        System.arraycopy(request, 12, result, 16, 4);
        writeU16(result, 10, checksum(result, 0, 20));
        writeU16(result, 20, 53);
        writeU16(result, 22, originalSourcePort);
        writeU16(result, 24, udpLength);
        writeU16(result, 26, 0);
        System.arraycopy(dns, 0, result, 28, dns.length);
        return result;
    }

    private static String readQuestionName(byte[] dns) {
        if (dns.length < 12 || readU16(dns, 4) < 1) return null;
        Name name = readName(dns, 12);
        return name == null ? null : name.value;
    }

    private static List<String> readARecords(byte[] dns) {
        List<String> ips = new ArrayList<>();
        if (dns == null || dns.length < 12) return ips;
        int qd = readU16(dns, 4), an = readU16(dns, 6), offset = 12;
        for (int i = 0; i < qd; i++) {
            Name n = readName(dns, offset);
            if (n == null || n.nextOffset + 4 > dns.length) return ips;
            offset = n.nextOffset + 4;
        }
        for (int i = 0; i < an; i++) {
            Name n = readName(dns, offset);
            if (n == null || n.nextOffset + 10 > dns.length) break;
            offset = n.nextOffset;
            int type = readU16(dns, offset), clazz = readU16(dns, offset + 2);
            int dataLength = readU16(dns, offset + 8);
            offset += 10;
            if (offset + dataLength > dns.length) break;
            if (type == 1 && clazz == 1 && dataLength == 4) {
                try {
                    byte[] addr = new byte[4];
                    System.arraycopy(dns, offset, addr, 0, 4);
                    ips.add(InetAddress.getByAddress(addr).getHostAddress());
                } catch (Exception ignored) {}
            }
            offset += dataLength;
        }
        return ips;
    }

    private static Name readName(byte[] data, int start) {
        StringBuilder value = new StringBuilder();
        int pos = start, next = -1, jumps = 0;
        while (pos < data.length) {
            int len = data[pos] & 0xFF;
            if (len == 0) {
                if (next < 0) next = pos + 1;
                break;
            }
            if ((len & 0xC0) == 0xC0) {
                if (pos + 1 >= data.length || ++jumps > 16) return null;
                int pointer = ((len & 0x3F) << 8) | (data[pos + 1] & 0xFF);
                if (pointer >= data.length) return null;
                if (next < 0) next = pos + 2;
                pos = pointer;
                continue;
            }
            if ((len & 0xC0) != 0 || pos + 1 + len > data.length) return null;
            if (value.length() > 0) value.append('.');
            for (int i = 0; i < len; i++) value.append((char) (data[pos + 1 + i] & 0xFF));
            pos += len + 1;
        }
        return next < 0 ? null : new Name(value.toString(), next);
    }

    private static int readU16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }
    private static void writeU16(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 8) & 0xFF);
        data[offset + 1] = (byte) (value & 0xFF);
    }
    private static int checksum(byte[] data, int offset, int length) {
        long sum = 0;
        for (int i = offset; i < offset + length; i += 2) {
            sum += ((data[i] & 0xFF) << 8) | (data[i + 1] & 0xFF);
        }
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        return (int) (~sum) & 0xFFFF;
    }

    private void fail(String message) {
        running = false;
        ObservedEndpointStore.setState(this, false, message);
        stopForeground(true);
        stopSelf();
    }

    private void stopMonitor() {
        running = false;
        if (readerThread != null) readerThread.interrupt();
        probeExecutor.shutdownNow();
        try { if (vpnInterface != null) vpnInterface.close(); } catch (IOException ignored) {}
        vpnInterface = null;
        ObservedEndpointStore.setState(this, false, "المراقبة متوقفة");
        stopForeground(true);
    }

    @Override public void onRevoke() {
        stopMonitor();
        stopSelf();
    }
    @Override public void onDestroy() {
        stopMonitor();
        super.onDestroy();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "LUCCI DNS Monitor", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("إشعار دائم لمراقبة أسماء النطاقات التي تطلبها OPBR.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }
    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        int flags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent content = PendingIntent.getActivity(this, 0, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        Intent stop = new Intent(this, DnsMonitorVpnService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(
                this, 7315, stop, flags);
        return b.setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle("LUCCI — مراقبة DNS")
                .setContentText("يرصد طلبات النطاقات الخاصة بـ OPBR فقط. لا يوجد حجب.")
                .setContentIntent(content)
                .addAction(android.R.drawable.ic_media_pause, "إيقاف المراقبة", stopPending)
                .setOngoing(true).build();
    }

    private static final class Name {
        final String value;
        final int nextOffset;
        Name(String value, int nextOffset) { this.value = value; this.nextOffset = nextOffset; }
    }
}
