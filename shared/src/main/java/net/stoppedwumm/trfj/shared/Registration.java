package net.stoppedwumm.trfj.shared;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Versioned, length-framed agent control protocol; never used on the data listener. */
public record Registration(String id, AddressMode mode, String address, int port) {
    public static final int MAGIC = 0x544A414D; // TJAM
    public static final int VERSION = 1;

    public enum AddressMode {
        LOCAL, PUBLIC;
        public static AddressMode parse(String value) {
            return valueOf(value.toUpperCase(Locale.ROOT));
        }
    }

    public Registration {
        if (!id.matches("[A-Za-z0-9._-]{1,128}")) throw new IllegalArgumentException("Invalid NODE_ID");
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid backend port");
        if (address.length() > 64 || (address.isEmpty() && mode != AddressMode.PUBLIC)) {
            throw new IllegalArgumentException("Invalid node IP");
        }
        if (!address.isEmpty()) literal(address);
    }

    public void write(DataOutputStream out, String token) throws IOException {
        out.writeInt(MAGIC);
        out.writeByte(VERSION);
        out.writeUTF(token);
        out.writeUTF(id);
        out.writeUTF(mode.name());
        out.writeUTF(address);
        out.writeInt(port);
        out.flush();
    }

    public static Registration read(DataInputStream in, String token) throws IOException {
        if (in.readInt() != MAGIC || in.readUnsignedByte() != VERSION) {
            throw new IOException("Unsupported control protocol");
        }
        if (!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                in.readUTF().getBytes(StandardCharsets.UTF_8))) {
            throw new IOException("Invalid agent credentials");
        }
        return new Registration(in.readUTF(), AddressMode.parse(in.readUTF()), in.readUTF(), in.readInt());
    }

    public InetSocketAddress endpoint(InetAddress observedPeer) {
        InetAddress ip = address.isEmpty() ? observedPeer : literal(address);
        if (ip.isAnyLocalAddress() || ip.isMulticastAddress()) {
            throw new IllegalArgumentException("Invalid advertised address");
        }
        return new InetSocketAddress(ip, port);
    }

    private static InetAddress literal(String value) {
        if (!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")
                && !(value.contains(":") && value.matches("[0-9a-fA-F:.]+"))) {
            throw new IllegalArgumentException("NODE_ADDRESS must be an IPv4 or IPv6 literal");
        }
        try {
            return InetAddress.getByName(value);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Invalid IP address", e);
        }
    }
}
