package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxRect;

/**
 * A link annotation on a page: a clickable {@link #rect} (page content space,
 * origin bottom-left) targeting either an external {@link #uri} or an internal
 * destination — a 0-based {@link #pageIndex} with an optional page-space {@link #y}.
 *
 * <p>Internal destinations are resolved at import (named destinations flattened),
 * so a link is self-contained, exactly like {@link OCDOutline}.
 */
public final class OCDLink {

    private JxRect rect;
    private String uri;                    // external target; null/empty = internal
    private int    pageIndex = -1;         // internal target page (0-based); -1 = none
    private double y = Double.NaN;         // optional target y

    public OCDLink() {}
    public OCDLink(JxRect rect) { this.rect = rect; }

    public JxRect  rect()           { return rect; }
    public OCDLink rect(JxRect r)   { this.rect = r; return this; }
    public String  uri()            { return uri; }
    /** The external target — kept only when its scheme is {@code http}, {@code https} or {@code mailto}. A link's
     *  URI comes from the source (a PDF action, a container's anchor) and every projection writes it into an
     *  {@code href}: a {@code javascript:} URI ran in any viewer that showed the page, so anything else is
     *  dropped here, once, and the link keeps only an internal destination if it has one.
     *
     *  <p>Two repairs, also once, here: a bare host with no scheme ({@code www.example.org/path}, what an
     *  office suite writes when the author types an address) is read as {@code https://} — the one rule for an
     *  address without a scheme, a written one found by {@code detectLinks} included; before, a source's was
     *  dropped, or written as a path inside the book; and a character a URL may not
     *  hold (a space or a {@code |} in a {@code #:~:text=} fragment) is percent-encoded, or the href is invalid
     *  and the EPUB fails its check. A string that only looks like a number ({@code 12.3.4}) is no host. */
    public OCDLink uri(String v)    {
        String u = v == null ? null : v.strip();
        if (u != null && !u.isEmpty() && !SCHEME.matcher(u).lookingAt() && HOST.matcher(u).matches()) u = "https://" + u;
        this.uri = u == null || u.isEmpty() ? u : SCHEME.matcher(u).lookingAt() ? encode(u) : null;
        if (uri == null && v != null && !v.isEmpty())
            sugarcube.jexter.core.JxLog.warn(OCDLink.class, "link target dropped: only http, https and mailto are written");
        return this;
    }
    private static final java.util.regex.Pattern SCHEME =
            java.util.regex.Pattern.compile("(?i)(?:https?|mailto):");
    /** A host name with no scheme: dotted labels ending in an alphabetic top-level domain, then a path if any. */
    private static final java.util.regex.Pattern HOST =
            java.util.regex.Pattern.compile("(?i)(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,63}(?::\\d{1,5})?(?:[/?#]\\S*)?");

    /** {@code u} with every character a URI may not hold percent-encoded as UTF-8 (RFC 3986: unreserved, reserved
     *  and {@code %} stay as they are, so an encoded URI comes back unchanged). */
    static String encode(String u) {
        StringBuilder b = null;
        for (int i = 0; i < u.length(); i++) {
            char c = u.charAt(i);
            boolean ok = c < 0x80 && (Character.isLetterOrDigit(c) || "-._~:/?#[]@!$&'()*+,;=%".indexOf(c) >= 0);
            if (ok) { if (b != null) b.append(c); continue; }
            if (b == null) b = new StringBuilder(u.length() + 16).append(u, 0, i);
            int cp = u.codePointAt(i);
            for (byte x : new String(Character.toChars(cp)).getBytes(java.nio.charset.StandardCharsets.UTF_8))
                b.append('%').append(Character.toUpperCase(Character.forDigit((x >> 4) & 15, 16))).append(Character.toUpperCase(Character.forDigit(x & 15, 16)));
            if (Character.charCount(cp) == 2) i++;
        }
        return b == null ? u : b.toString();
    }
    public int     pageIndex()      { return pageIndex; }
    public OCDLink pageIndex(int i) { this.pageIndex = i; return this; }
    public double  y()              { return y; }
    public OCDLink y(double v)      { this.y = v; return this; }

    public boolean isExternal()     { return uri != null && !uri.isEmpty(); }
    public boolean hasDestination() { return pageIndex >= 0; }
    public boolean hasY()           { return !Double.isNaN(y); }
    /** Whether the link leads anywhere: a link with neither target is not a link. */
    public boolean hasTarget()      { return isExternal() || hasDestination(); }

    /** A copy. {@link JxRect} is a record, so the rectangle is shared safely. */
    public OCDLink copy() {
        OCDLink l = new OCDLink(rect);
        l.uri = uri; l.pageIndex = pageIndex; l.y = y;
        return l;
    }

    @Override public String toString() {
        return "OCDLink[" + rect + " → " + (isExternal() ? uri : "p" + pageIndex) + "]";
    }
}
