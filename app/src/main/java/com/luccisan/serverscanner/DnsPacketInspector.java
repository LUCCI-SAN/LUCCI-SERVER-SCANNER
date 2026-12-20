package com.luccisan.serverscanner;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/** Small bounded DNS parser used only for observing UDP/53 passing through the local relay. */
final class DnsPacketInspector {
    private DnsPacketInspector() {}

    static int transactionId(byte[] packet) {
        return packet == null || packet.length < 2 ? -1
                : ((packet[0] & 0xFF) << 8) | (packet[1] & 0xFF);
    }

    static boolean isQuery(byte[] packet) {
        return packet != null && packet.length >= 12
                && (readU16(packet, 2) & 0x8000) == 0
                && readU16(packet, 4) > 0;
    }

    static boolean isResponse(byte[] packet) {
        return packet != null && packet.length >= 12
                && (readU16(packet, 2) & 0x8000) != 0;
    }

    static String questionName(byte[] packet) {
        if (!isQuery(packet)) return null;
        Name name = readName(packet, 12);
        return name == null ? null : name.value;
    }

    static List<String> responseAddresses(byte[] packet) {
        List<String> addresses = new ArrayList<>();
        if (!isResponse(packet) || (readU16(packet, 2) & 0x000F) != 0) return addresses;

        int questions = readU16(packet, 4);
        int answers = readU16(packet, 6);
        int offset = 12;

        for (int i = 0; i < questions; i++) {
            Name name = readName(packet, offset);
            if (name == null || name.nextOffset + 4 > packet.length) return addresses;
            offset = name.nextOffset + 4;
        }

        for (int i = 0; i < answers; i++) {
            Name name = readName(packet, offset);
            if (name == null || name.nextOffset + 10 > packet.length) break;
            offset = name.nextOffset;
            int type = readU16(packet, offset);
            int clazz = readU16(packet, offset + 2);
            int dataLength = readU16(packet, offset + 8);
            offset += 10;
            if (dataLength < 0 || offset + dataLength > packet.length) break;

            if (clazz == 1 && ((type == 1 && dataLength == 4)
                    || (type == 28 && dataLength == 16))) {
                try {
                    byte[] raw = new byte[dataLength];
                    System.arraycopy(packet, offset, raw, 0, dataLength);
                    String address = InetAddress.getByAddress(raw).getHostAddress();
                    if (!addresses.contains(address)) addresses.add(address);
                } catch (Exception ignored) {
                }
            }
            offset += dataLength;
        }
        return addresses;
    }

    private static Name readName(byte[] data, int start) {
        if (data == null || start < 0 || start >= data.length) return null;
        StringBuilder value = new StringBuilder();
        int pos = start;
        int next = -1;
        int jumps = 0;
        int consumed = 0;

        while (pos < data.length && consumed <= 255) {
            int length = data[pos] & 0xFF;
            if (length == 0) {
                if (next < 0) next = pos + 1;
                return new Name(value.toString(), next);
            }
            if ((length & 0xC0) == 0xC0) {
                if (pos + 1 >= data.length || ++jumps > 16) return null;
                int pointer = ((length & 0x3F) << 8) | (data[pos + 1] & 0xFF);
                if (pointer >= data.length) return null;
                if (next < 0) next = pos + 2;
                pos = pointer;
                continue;
            }
            if ((length & 0xC0) != 0 || length > 63 || pos + 1 + length > data.length) return null;
            if (value.length() > 0) value.append('.');
            for (int i = 0; i < length; i++) {
                int ch = data[pos + 1 + i] & 0xFF;
                if (ch < 33 || ch > 126) return null;
                value.append((char) ch);
            }
            consumed += length + 1;
            pos += length + 1;
        }
        return null;
    }

    private static int readU16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static final class Name {
        final String value;
        final int nextOffset;
        Name(String value, int nextOffset) {
            this.value = value;
            this.nextOffset = nextOffset;
        }
    }
}
