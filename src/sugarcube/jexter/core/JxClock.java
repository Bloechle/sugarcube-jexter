package sugarcube.jexter.core;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * The one clock authority for every timestamp that reaches <b>output bytes</b> — structure
 * provenance ({@code at}), zip entry times, EPUB {@code dcterms:modified} fallbacks, PDF dates.
 *
 * <p>Honors the reproducible-builds convention: when the {@code SOURCE_DATE_EPOCH} environment
 * variable is set (seconds since the epoch), every such timestamp is pinned to it, and two runs
 * over the same input produce byte-identical artifacts. Unset, this is the wall clock — real
 * provenance is the correct default; reproducibility is opt-in, exactly as in gcc or dpkg.
 *
 * <p>Runtime bookkeeping (elapsed-time measurements, idle timers, log lines) deliberately stays on
 * {@link System#currentTimeMillis()} — pinning it would be wrong, and it never reaches an artifact.
 */
public final class JxClock {

    private JxClock() {}

    private static final Long PINNED = parse(System.getenv("SOURCE_DATE_EPOCH"));

    private static Long parse(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return null; }
    }

    /** Milliseconds for output-facing timestamps: {@code SOURCE_DATE_EPOCH} when set, else now. */
    public static long millis() { return PINNED != null ? PINNED * 1000L : System.currentTimeMillis(); }

    /** The moment an ISO 8601 date names — a day, a month or a year alone is its first instant, a time without a zone is UTC; {@code null} when it is no date. */
    public static Instant instant(String iso) {
        if (iso == null || iso.isBlank()) return null;
        String s = iso.strip();
        if (s.matches("\\d{4}")) s += "-01";
        if (s.matches("\\d{4}-\\d{2}")) s += "-01";
        try {
            if (!s.contains("T")) return LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant();
            return DateTimeFormatter.ISO_DATE_TIME.parseBest(s, OffsetDateTime::from, LocalDateTime::from) instanceof OffsetDateTime at
                    ? at.toInstant() : LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
        } catch (DateTimeException e) { return null; }
    }

}
