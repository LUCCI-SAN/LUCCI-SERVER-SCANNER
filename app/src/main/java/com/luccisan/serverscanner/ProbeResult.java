package com.luccisan.serverscanner;

final class ProbeResult {
    final String address;
    final long dnsMillis;
    final long connectMillis;
    final boolean connected;
    final String detail;

    ProbeResult(String address, long dnsMillis, long connectMillis,
                boolean connected, String detail) {
        this.address = address;
        this.dnsMillis = dnsMillis;
        this.connectMillis = connectMillis;
        this.connected = connected;
        this.detail = detail;
    }
}
