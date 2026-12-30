package sugarcube.jexter.write;

import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDMeta;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The XMP packet of a written PDF: what its {@code /Info} says, in the form a reader prefers, and what {@code /Info} has no place
 * for — the program that produced the source, first event of its history, before the conversion.
 */
final class PdfXmp {

    private PdfXmp() {}

    /**
     * @param doc      the document
     * @param title    its title, as {@code /Info} says it; blank for none
     * @param language its language; blank for none
     * @param ua       whether the PDF is tagged for PDF/UA-1
     * @return the packet
     */
    static String of(OCDDocument doc, String title, String language, boolean ua) {
        OCDMeta m = doc.meta();
        String now = Instant.ofEpochMilli(JxClock.millis()).truncatedTo(ChronoUnit.SECONDS).toString();
        Instant made = JxClock.instant(m.created());
        String created = made == null ? now : made.toString();
        StringBuilder sb = new StringBuilder("""
                <?xpacket begin="\uFEFF" id="W5M0MpCehiHzreSzNTczkc9d"?>
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                  <rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:pdf="http://ns.adobe.com/pdf/1.3/"\
                 xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmlns:xmpMM="http://ns.adobe.com/xap/1.0/mm/"\
                 xmlns:stEvt="http://ns.adobe.com/xap/1.0/sType/ResourceEvent#" xmlns:pdfuaid="http://www.aiim.org/pdfua/ns/id/">
                """);
        list(sb, "dc:title", "Alt", title.isBlank() ? List.of() : List.of(title));
        list(sb, "dc:creator", "Seq", m.authors());
        list(sb, "dc:description", "Alt", m.subject().isBlank() ? List.of() : List.of(m.subject()));
        list(sb, "dc:subject", "Bag", m.keywords());
        list(sb, "dc:language", "Bag", language.isBlank() ? List.of() : List.of(language));
        for (String k : List.of("publisher", "rights")) {
            String v = m.custom().get(k);
            if (v != null && !v.isBlank()) list(sb, "dc:" + k, k.equals("rights") ? "Alt" : "Bag", List.of(v));
        }
        value(sb, "pdf:Producer", JxOrigin.NAME);
        if (!m.keywords().isEmpty()) value(sb, "pdf:Keywords", String.join(", ", m.keywords()));
        value(sb, "xmp:CreatorTool", creator(m));
        value(sb, "xmp:CreateDate", created);
        value(sb, "xmp:ModifyDate", now);
        sb.append("   <xmpMM:History><rdf:Seq>\n");
        if (!m.producer().isBlank() && !m.producer().equals(JxOrigin.NAME)) event(sb, "created", m.producer(), made == null ? null : created);
        event(sb, "converted", JxOrigin.NAME, now);
        sb.append("   </rdf:Seq></xmpMM:History>\n");
        if (ua) value(sb, "pdfuaid:part", "1");
        return sb.append("""
                  </rdf:Description>
                 </rdf:RDF>
                </x:xmpmeta>
                <?xpacket end="w"?>""").toString();
    }

    /** The program the document was made with: the source's word, else this one. */
    static String creator(OCDMeta m) { return m.creator().isBlank() ? JxOrigin.BY : m.creator(); }

    private static void value(StringBuilder sb, String name, String v) {
        sb.append("   <").append(name).append('>').append(JxText.text(v)).append("</").append(name).append(">\n");
    }

    private static void list(StringBuilder sb, String name, String kind, List<String> values) {
        if (values.isEmpty()) return;
        sb.append("   <").append(name).append("><rdf:").append(kind).append('>');
        for (String v : values) sb.append(kind.equals("Alt") ? "<rdf:li xml:lang=\"x-default\">" : "<rdf:li>").append(JxText.text(v)).append("</rdf:li>");
        sb.append("</rdf:").append(kind).append("></").append(name).append(">\n");
    }

    private static void event(StringBuilder sb, String action, String agent, String when) {
        sb.append("    <rdf:li rdf:parseType=\"Resource\"><stEvt:action>").append(action).append("</stEvt:action><stEvt:softwareAgent>")
          .append(JxText.text(agent)).append("</stEvt:softwareAgent>");
        if (when != null) sb.append("<stEvt:when>").append(when).append("</stEvt:when>");
        sb.append("</rdf:li>\n");
    }
}
