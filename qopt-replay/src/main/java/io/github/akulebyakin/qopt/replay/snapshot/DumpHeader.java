package io.github.akulebyakin.qopt.replay.snapshot;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the header of a {@code pg_dump} custom-format archive ({@code pg_dump -Fc}) as written by
 * {@code WriteHead} in PostgreSQL's {@code pg_backup_archiver.c}: magic {@code PGDMP}, archive version, integer and
 * offset sizes, format, compression, creation time, database name, then the server and pg_dump versions (archive
 * version 1.10 and later). Returned are the archive version and the server version as {@code major.minor}: qopt-api
 * shows it for a registered copy (SCR-12), and the replay picks the PostgreSQL image by it (ADR 0074).
 */
public final class DumpHeader {

    /** Custom format code in the header ({@code archCustom}). */
    private static final int FORMAT_CUSTOM = 1;
    private static final Pattern VERSION = Pattern.compile("^(\\d+)(?:\\.(\\d+))?");

    private DumpHeader() {
    }

    /** What the header says, or empty when the file is not a custom-format archive (V-12). */
    public record Info(int archiveMajor, int archiveMinor, String serverVersion, int serverMajor) {
    }

    public static Optional<Info> read(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        byte[] magic = new byte[5];
        if (in.read(magic) != 5 || !"PGDMP".equals(new String(magic, StandardCharsets.US_ASCII))) {
            return Optional.empty();
        }
        int vmaj = in.readUnsignedByte();
        int vmin = in.readUnsignedByte();
        in.readUnsignedByte(); // revision
        int intSize = in.readUnsignedByte();
        in.readUnsignedByte(); // offset size
        int format = in.readUnsignedByte();
        if (format != FORMAT_CUSTOM || intSize < 1 || intSize > 8 || vmaj != 1 || vmin < 10) {
            return Optional.empty();
        }
        if (vmin >= 15) {
            in.readUnsignedByte(); // compression algorithm
        } else {
            readInt(in, intSize); // compression level
        }
        for (int i = 0; i < 7; i++) {
            readInt(in, intSize); // creation time: sec, min, hour, mday, mon, year, isdst
        }
        readStr(in, intSize); // database name
        String remote = readStr(in, intSize);
        if (remote == null) {
            return Optional.empty();
        }
        Matcher m = VERSION.matcher(remote.strip());
        if (!m.find()) {
            return Optional.empty();
        }
        int major = Integer.parseInt(m.group(1));
        String version = m.group(2) == null ? m.group(1) : m.group(1) + "." + m.group(2);
        return Optional.of(new Info(vmaj, vmin, version, major));
    }

    /** {@code ReadInt}: a sign byte, then {@code intSize} bytes, least significant first. */
    private static long readInt(DataInputStream in, int intSize) throws IOException {
        int sign = in.readUnsignedByte();
        long value = 0;
        for (int i = 0; i < intSize; i++) {
            value |= ((long) in.readUnsignedByte()) << (8 * i);
        }
        return sign == 0 ? value : -value;
    }

    /** {@code ReadStr}: a length as {@link #readInt}, then that many bytes; a negative length is a null string. */
    private static String readStr(DataInputStream in, int intSize) throws IOException {
        long length = readInt(in, intSize);
        if (length < 0) {
            return null;
        }
        if (length > 1024) {
            throw new IOException("header string too long");
        }
        byte[] bytes = new byte[(int) length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
