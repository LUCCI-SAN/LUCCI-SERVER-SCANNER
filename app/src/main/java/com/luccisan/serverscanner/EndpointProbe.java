package com.luccisan.serverscanner;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class EndpointProbe {
    private static final int CONNECT_TIMEOUT_MS = 2500;
    private static final int MAX_ADDRESSES = 8;

    private EndpointProbe() {
    }

    static List<ProbeResult> run(String host, int port) throws IOException {
        String normalizedHost = host == null ? "" : host.trim();
        if (normalizedHost.isEmpty()) {
            throw new IllegalArgumentException("أدخل اسم النطاق أو عنوان IP أولاً.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("رقم المنفذ يجب أن يكون بين 1 و65535.");
        }

        long dnsStart = System.nanoTime();
        InetAddress[] addresses = InetAddress.getAllByName(normalizedHost);
        long dnsMillis = (System.nanoTime() - dnsStart) / 1_000_000L;
        if (addresses == null || addresses.length == 0) return Collections.emptyList();

        List<ProbeResult> results = new ArrayList<>();
        int count = Math.min(addresses.length, MAX_ADDRESSES);
        for (int i = 0; i < count; i++) {
            InetAddress address = addresses[i];
            long connectStart = System.nanoTime();
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MS);
                long connectMillis = Math.max(1L,
                        (System.nanoTime() - connectStart) / 1_000_000L);
                results.add(new ProbeResult(address.getHostAddress(), dnsMillis,
                        connectMillis, true, "تم إنشاء اتصال TCP"));
            } catch (SocketTimeoutException timeout) {
                results.add(new ProbeResult(address.getHostAddress(), dnsMillis,
                        -1L, false, "انتهت مهلة الاتصال"));
            } catch (IOException error) {
                results.add(new ProbeResult(address.getHostAddress(), dnsMillis,
                        -1L, false, "تعذر إنشاء اتصال TCP"));
            }
        }
        return results;
    }
}
