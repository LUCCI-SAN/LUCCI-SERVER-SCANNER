package com.luccisan.serverscanner;

import android.os.ParcelFileDescriptor;

import java.io.File;

/**
 * Thin bridge to the pinned HevSocks5Tunnel native packet engine.
 * This bridge is deliberately not started until a loopback SOCKS5 router is ready.
 */
final class HevTunnel {
    private HevTunnel() {}

    static boolean start(File configFile, ParcelFileDescriptor tun) {
        if (configFile == null || tun == null || !configFile.isFile()) return false;
        return hev.htproxy.TProxyService.TProxyStartService(
                configFile.getAbsolutePath(), tun.getFd());
    }

    static void stop() {
        hev.htproxy.TProxyService.TProxyStopService();
    }

    static boolean isRunning() {
        return hev.htproxy.TProxyService.TProxyIsRunning();
    }

    static long[] stats() {
        return hev.htproxy.TProxyService.TProxyGetStats();
    }
}
