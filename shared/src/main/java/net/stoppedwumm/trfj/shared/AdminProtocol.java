package net.stoppedwumm.trfj.shared;

import java.io.*;
import java.nio.charset.StandardCharsets;

public final class AdminProtocol {
    private AdminProtocol() {}
    // Reserved on the data port only when management is enabled.
    public static final byte[] MAGIC = {(byte)0xf7, 'T','R','A','F','F','I','C','J','A','M','-','A','D','M',1};
    public static final int MAX_REPLY = 1024 * 1024;

    public static void writeReply(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_REPLY) bytes = "ERROR: response too large".getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    public static String readReply(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_REPLY) throw new IOException("Invalid reply length");
        byte[] bytes = in.readNBytes(length);
        if (bytes.length != length) throw new EOFException("Incomplete reply");
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
