package sugarcube.jexter.core;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The one ZIP-container writer for all our OPC/EPUB-style formats (.ocd.epub, .epub).
 * Owns the conventions every container shares: a first, STORED {@code mimetype}
 * entry (so the type is sniffable without inflating), then DEFLATED entries — a picture
 * deflate does nothing for is STORED.
 */
public final class JxZip implements Closeable {

    private final ZipOutputStream zip;

    /** How hard to deflate, here and in {@link JxPng}: a step under the usual 6 takes two thirds of its time, for 3 % more bytes. */
    static final int LEVEL = 5;

    public JxZip(OutputStream out) { this.zip = new ZipOutputStream(out); zip.setLevel(LEVEL); }
    public JxZip(File file) throws IOException { this(new BufferedOutputStream(new FileOutputStream(file))); }

    /** Must be the first entry. STORED, uncompressed. */
    public JxZip mimetype(String mime) throws IOException {
        return stored("mimetype", mime.getBytes(StandardCharsets.US_ASCII));
    }

    /** Every entry is stamped by the one clock authority ({@link JxClock}), so a pinned
     *  {@code SOURCE_DATE_EPOCH} makes the whole container byte-reproducible. */
    private static ZipEntry entry(String name) {
        ZipEntry e = new ZipEntry(name);
        e.setTimeLocal(java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(JxClock.millis()), java.time.ZoneOffset.UTC));
        return e;
    }

    public JxZip stored(String name, byte[] data) throws IOException {
        ZipEntry e = entry(name);
        e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);
        e.setCompressedSize(data.length);
        CRC32 crc = new CRC32(); crc.update(data); e.setCrc(crc.getValue());
        zip.putNextEntry(e); zip.write(data); zip.closeEntry();
        return this;
    }

    private static final int PROBE = 1 << 15;

    /** A picture is deflated already: its codec left nothing to gain, and deflating it anew was most of the time a book of
     *  photographs took to write. Only where a piece of it says otherwise (a JPEG with empty stretches) is it tried. */
    private static boolean tight(String name, byte[] data) {
        if (data.length < 2 * PROBE || !name.matches("(?i).*\\.(jpe?g|png|webp|mp[34]|woff2)")) return false;
        var z = new java.util.zip.Deflater(1);
        try {
            z.setInput(data, data.length / 2, PROBE);
            z.finish();
            return z.deflate(new byte[PROBE * 2]) > PROBE * 97 / 100;
        } finally { z.end(); }
    }

    public JxZip deflated(String name, byte[] data) throws IOException {
        if (tight(name, data)) return stored(name, data);
        zip.putNextEntry(entry(name));
        zip.write(data);
        zip.closeEntry();
        return this;
    }

    public JxZip deflated(String name, String text) throws IOException {
        return deflated(name, text.getBytes(StandardCharsets.UTF_8));
    }

    @Override public void close() throws IOException { zip.close(); }
}
