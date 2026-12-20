package com.luccisan.serverscanner;

import android.net.VpnService;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal no-auth SOCKS5 relay used as Hev's loopback upstream.
 * TCP CONNECT and UDP ASSOCIATE are supported. No destination is blocked.
 */
final class LocalSocks5Server implements Closeable {
    interface Observer {
        void onDestination(String address, int port, String protocol);
        void onTcpConnected(String address, int port, long connectMillis);
        void onDnsResolved(String domain, String address);
    }

    private static final int SOCKS_VERSION = 5;
    private static final int MAX_DATAGRAM = 65507;
    private final VpnService vpn;
    private final Observer observer;
    private final InetAddress udpBindAddress;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final java.util.Set<Socket> activeTcp = ConcurrentHashMap.newKeySet();
    private final java.util.Set<DatagramSocket> activeUdp = ConcurrentHashMap.newKeySet();

    private ServerSocket listener;
    private ExecutorService workers;
    private Thread acceptThread;
    private int port;

    LocalSocks5Server(VpnService vpn, InetAddress udpBindAddress, Observer observer) {
        this.vpn = vpn;
        this.udpBindAddress = udpBindAddress;
        this.observer = observer;
    }

    synchronized int start() throws IOException {
        if (running.get()) return port;
        if (udpBindAddress == null) {
            throw new IOException("عنوان ربط وسيط UDP غير صالح.");
        }
        listener = new ServerSocket();
        listener.setReuseAddress(true);
        listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 32);
        port = listener.getLocalPort();
        workers = Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "LucciSocksWorker");
            thread.setDaemon(true);
            return thread;
        });
        running.set(true);
        acceptThread = new Thread(this::acceptLoop, "LucciSocksAccept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return port;
    }

    int getPort() {
        return port;
    }

    boolean isRunning() {
        return running.get() && listener != null && !listener.isClosed();
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket client = listener.accept();
                client.setTcpNoDelay(true);
                client.setKeepAlive(true);
                activeTcp.add(client);
                workers.execute(() -> handleClient(client));
            } catch (IOException error) {
                if (running.get()) close();
            } catch (RuntimeException error) {
                if (running.get()) close();
            }
        }
    }

    private void handleClient(Socket client) {
        boolean requestRead = false;
        try (Socket closeClient = client) {
            DataInputStream input = new DataInputStream(client.getInputStream());
            OutputStream output = client.getOutputStream();

            int version = input.readUnsignedByte();
            int methodCount = input.readUnsignedByte();
            if (version != SOCKS_VERSION || methodCount < 1 || methodCount > 32) return;
            byte[] methods = new byte[methodCount];
            input.readFully(methods);
            boolean noAuth = false;
            for (byte method : methods) if ((method & 0xFF) == 0) noAuth = true;
            output.write(noAuth ? new byte[]{5, 0} : new byte[]{5, (byte) 0xFF});
            output.flush();
            if (!noAuth) return;

            int requestVersion = input.readUnsignedByte();
            int command = input.readUnsignedByte();
            int reserved = input.readUnsignedByte();
            int addressType = input.readUnsignedByte();
            if (requestVersion != SOCKS_VERSION || reserved != 0) {
                writeReply(output, 1);
                return;
            }
            Target target = readTarget(input, addressType);
            requestRead = true;

            if (command == 1) {
                handleTcpConnect(client, output, target);
            } else if (command == 3) {
                handleUdpAssociate(client, input, output);
            } else {
                writeReply(output, 7);
            }
        } catch (IOException ignored) {
            if (requestRead) {
                // A failed relay is isolated to this SOCKS session.
            }
        } finally {
            activeTcp.remove(client);
        }
    }

    private void handleTcpConnect(Socket client, OutputStream clientOutput,
                                  Target target) throws IOException {
        Socket remote = new Socket();
        try {
            activeTcp.add(remote);
            if (!vpn.protect(remote)) throw new IOException("تعذرت حماية اتصال TCP من حلقة VPN.");
            InetAddress address = resolveAddress(target.host, false);
            observer.onDestination(address.getHostAddress(), target.port, "TCP");
            remote.setTcpNoDelay(true);
            remote.setKeepAlive(true);
            long connectStarted = System.nanoTime();
            remote.connect(new InetSocketAddress(address, target.port), 8000);
            long connectMillis = Math.max(0L,
                    (System.nanoTime() - connectStarted) / 1_000_000L);
            observer.onTcpConnected(address.getHostAddress(), target.port, connectMillis);
            writeReply(clientOutput, 0);
            relayTcp(client, remote);
        } catch (IOException error) {
            try { writeReply(clientOutput, 5); } catch (IOException ignored) {}
            try { remote.close(); } catch (IOException ignored) {}
        } finally {
            activeTcp.remove(remote);
        }
    }

    private void relayTcp(Socket client, Socket remote) {
        Thread upstream = new Thread(() -> copyHalf(client, remote, true), "LucciTcpUp");
        Thread downstream = new Thread(() -> copyHalf(remote, client, false), "LucciTcpDown");
        upstream.setDaemon(true);
        downstream.setDaemon(true);
        upstream.start();
        downstream.start();
        try {
            upstream.join();
            downstream.join();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } finally {
            try { client.close(); } catch (IOException ignored) {}
            try { remote.close(); } catch (IOException ignored) {}
        }
    }

    private void copyHalf(Socket source, Socket destination, boolean toRemote) {
        try {
            InputStream input = source.getInputStream();
            OutputStream output = destination.getOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                output.flush();
            }
        } catch (IOException ignored) {
        } finally {
            try {
                if (toRemote) destination.shutdownOutput();
                else destination.shutdownOutput();
            } catch (IOException ignored) {}
        }
    }

    private void handleUdpAssociate(Socket control, DataInputStream controlInput,
                                   OutputStream controlOutput) throws IOException {
        DatagramSocket relay = new DatagramSocket(null);
        relay.setReuseAddress(true);
        relay.bind(new InetSocketAddress(udpBindAddress, 0));
        if (!vpn.protect(relay)) {
            relay.close();
            writeReply(controlOutput, 1);
            return;
        }
        relay.setSoTimeout(1000);
        activeUdp.add(relay);
        Map<InetSocketAddress, InetSocketAddress> sessionPeers = new ConcurrentHashMap<>();
        Map<Integer, String> sessionDns = new ConcurrentHashMap<>();
        // Bind on all interfaces, but advertise a reachable loopback address to Hev.
        byte[] addressBytes = InetAddress.getByName("127.0.0.1").getAddress();
        writeUdpAssociateReply(controlOutput, addressBytes, relay.getLocalPort());

        Thread udpThread = new Thread(
                () -> runUdpRelay(relay, sessionPeers, sessionDns), "LucciSocksUdp");
        udpThread.setDaemon(true);
        udpThread.start();

        try {
            control.setSoTimeout(1000);
            while (running.get() && !control.isClosed()) {
                try {
                    if (controlInput.read() == -1) break;
                } catch (SocketTimeoutException ignored) {
                    // Keep the UDP association alive while its TCP control socket remains open.
                }
            }
        } finally {
            relay.close();
            activeUdp.remove(relay);
            sessionPeers.clear();
            sessionDns.clear();
            try { udpThread.join(1200); } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void runUdpRelay(DatagramSocket relay,
                              Map<InetSocketAddress, InetSocketAddress> sessionPeers,
                              Map<Integer, String> sessionDns) {
        byte[] buffer = new byte[MAX_DATAGRAM];
        while (running.get() && !relay.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                relay.receive(packet);
                InetSocketAddress source = new InetSocketAddress(packet.getAddress(), packet.getPort());
                byte[] data = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), packet.getOffset(), data, 0, packet.getLength());

                if (isLocalPeer(packet.getAddress())) {
                    forwardClientDatagram(relay, source, data, sessionPeers, sessionDns);
                } else {
                    forwardRemoteDatagram(relay, source, data, sessionPeers, sessionDns);
                }
            } catch (SocketTimeoutException ignored) {
            } catch (IOException error) {
                if (!relay.isClosed() && running.get()) {
                    // Ignore isolated malformed or transient datagrams.
                }
            }
        }
    }

    private boolean isLocalPeer(InetAddress address) {
        return address.isLoopbackAddress() || address.equals(udpBindAddress);
    }

    private void forwardClientDatagram(DatagramSocket relay, InetSocketAddress client,
                                       byte[] packet,
                                       Map<InetSocketAddress, InetSocketAddress> sessionPeers,
                                       Map<Integer, String> sessionDns) throws IOException {
        if (packet.length < 10 || packet[0] != 0 || packet[1] != 0 || packet[2] != 0) return;
        int type = packet[3] & 0xFF;
        int offset = 4;
        String host;
        if (type == 1) {
            if (packet.length < offset + 4 + 2) return;
            byte[] raw = new byte[4];
            System.arraycopy(packet, offset, raw, 0, 4);
            host = InetAddress.getByAddress(raw).getHostAddress();
            offset += 4;
        } else if (type == 4) {
            if (packet.length < offset + 16 + 2) return;
            byte[] raw = new byte[16];
            System.arraycopy(packet, offset, raw, 0, 16);
            host = InetAddress.getByAddress(raw).getHostAddress();
            offset += 16;
        } else if (type == 3) {
            if (packet.length < offset + 1) return;
            int length = packet[offset++] & 0xFF;
            if (length == 0 || packet.length < offset + length + 2) return;
            host = new String(packet, offset, length, StandardCharsets.UTF_8);
            offset += length;
        } else {
            return;
        }

        int targetPort = ((packet[offset] & 0xFF) << 8) | (packet[offset + 1] & 0xFF);
        offset += 2;
        if (targetPort < 1 || offset >= packet.length) return;
        byte[] payload = new byte[packet.length - offset];
        System.arraycopy(packet, offset, payload, 0, payload.length);

        InetAddress targetAddress;
        try {
            targetAddress = resolveAddress(host, true);
        } catch (UnknownHostException error) {
            return;
        }
        observer.onDestination(targetAddress.getHostAddress(), targetPort, "UDP");
        InetSocketAddress target = new InetSocketAddress(targetAddress, targetPort);
        sessionPeers.put(target, client);

        if (targetPort == 53 && DnsPacketInspector.isQuery(payload)) {
            String domain = DnsPacketInspector.questionName(payload);
            int id = DnsPacketInspector.transactionId(payload);
            if (domain != null && id >= 0) sessionDns.put(id, domain);
        }

        DatagramPacket outbound = new DatagramPacket(payload, payload.length,
                targetAddress, targetPort);
        relay.send(outbound);
    }

    private void forwardRemoteDatagram(DatagramSocket relay, InetSocketAddress source,
                                       byte[] payload,
                                       Map<InetSocketAddress, InetSocketAddress> sessionPeers,
                                       Map<Integer, String> sessionDns) throws IOException {
        InetSocketAddress client = sessionPeers.get(source);
        if (client == null) return;
        observer.onDestination(source.getAddress().getHostAddress(), source.getPort(), "UDP_RX");

        if (source.getPort() == 53 && DnsPacketInspector.isResponse(payload)) {
            int id = DnsPacketInspector.transactionId(payload);
            String domain = sessionDns.remove(id);
            if (domain != null) {
                for (String address : DnsPacketInspector.responseAddresses(payload)) {
                    observer.onDnsResolved(domain, address);
                }
            }
        }

        byte[] address = source.getAddress().getAddress();
        int type = address.length == 4 ? 1 : 4;
        int headerLength = 3 + 1 + address.length + 2;
        byte[] response = new byte[headerLength + payload.length];
        response[0] = 0;
        response[1] = 0;
        response[2] = 0;
        response[3] = (byte) type;
        System.arraycopy(address, 0, response, 4, address.length);
        int portOffset = 4 + address.length;
        response[portOffset] = (byte) ((source.getPort() >> 8) & 0xFF);
        response[portOffset + 1] = (byte) (source.getPort() & 0xFF);
        System.arraycopy(payload, 0, response, headerLength, payload.length);
        relay.send(new DatagramPacket(response, response.length, client));
    }

    private static Target readTarget(DataInputStream input, int addressType) throws IOException {
        String host;
        if (addressType == 1) {
            byte[] raw = new byte[4];
            input.readFully(raw);
            host = InetAddress.getByAddress(raw).getHostAddress();
        } else if (addressType == 4) {
            byte[] raw = new byte[16];
            input.readFully(raw);
            host = InetAddress.getByAddress(raw).getHostAddress();
        } else if (addressType == 3) {
            int length = input.readUnsignedByte();
            if (length < 1 || length > 255) throw new IOException("اسم نطاق SOCKS غير صالح.");
            byte[] raw = new byte[length];
            input.readFully(raw);
            host = new String(raw, StandardCharsets.UTF_8);
        } else {
            throw new IOException("نوع عنوان SOCKS غير مدعوم.");
        }
        return new Target(host, input.readUnsignedShort());
    }

    private static InetAddress resolveAddress(String host, boolean preferIpv4) throws IOException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (addresses.length == 0) throw new UnknownHostException(host);
        if (preferIpv4) {
            for (InetAddress address : addresses) {
                if (address.getAddress().length == 4) return address;
            }
        }
        return addresses[0];
    }

    private static void writeReply(OutputStream output, int status) throws IOException {
        output.write(new byte[]{5, (byte) status, 0, 1, 0, 0, 0, 0, 0, 0});
        output.flush();
    }

    private static void writeUdpAssociateReply(OutputStream output, byte[] address,
                                               int port) throws IOException {
        int type = address.length == 4 ? 1 : 4;
        output.write(5);
        output.write(0);
        output.write(0);
        output.write(type);
        output.write(address);
        output.write((port >> 8) & 0xFF);
        output.write(port & 0xFF);
        output.flush();
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16384];
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
            output.flush();
        }
    }

    @Override
    public synchronized void close() {
        if (!running.getAndSet(false)) return;
        try { if (listener != null) listener.close(); } catch (IOException ignored) {}
        for (Socket socket : activeTcp) {
            try { socket.close(); } catch (IOException ignored) {}
        }
        for (DatagramSocket socket : activeUdp) socket.close();
        activeTcp.clear();
        activeUdp.clear();
        if (workers != null) workers.shutdownNow();
        if (acceptThread != null) acceptThread.interrupt();
    }

    private static final class Target {
        final String host;
        final int port;
        Target(String host, int port) {
            this.host = host;
            this.port = port;
        }
    }
}
