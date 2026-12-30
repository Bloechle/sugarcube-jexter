package sugarcube.jexter.core;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

/**
 * The one XML-parsing authority. Every XML jexter reads — XMP packets inside a PDF, page SVG
 * inside an OCD-EPUB — is attacker-controlled input (see SECURITY.md), so parsing is uniformly
 * hardened here: DOCTYPE declarations are rejected outright, which closes both XXE (internal-subset
 * {@code SYSTEM} entities included) and entity-expansion bombs. jexter's own writers never emit a
 * DOCTYPE, so nothing legitimate is lost.
 */
public final class JxXml {

    private JxXml() {}

    private static final String MAX_ELEMENT_DEPTH = "jdk.xml.maxElementDepth";

    /** A parse error is an exception the caller reports with its context; the default handler also printed
     *  « [Fatal Error] » on stderr, once per refused file. */
    private static final org.xml.sax.ErrorHandler SILENT = new org.xml.sax.ErrorHandler() {
        @Override public void warning(org.xml.sax.SAXParseException e) {}
        @Override public void error(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException { throw e; }
        @Override public void fatalError(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException { throw e; }
    };

    private static final String MATHML = "http://www.w3.org/1998/Math/MathML";
    private static final java.util.Set<String> MATHML_ELEMENTS = java.util.Set.of("math", "semantics", "annotation", "mrow", "mi", "mn", "mo", "mtext", "mspace", "ms",
            "mfrac", "msqrt", "mroot", "mstyle", "merror", "mpadded", "mphantom", "mfenced", "menclose", "msub", "msup", "msubsup", "munder", "mover", "munderover",
            "mmultiscripts", "mprescripts", "none", "mtable", "mtr", "mlabeledtr", "mtd");
    private static final java.util.Set<String> NOT_MATHML_ATTRIBUTES = java.util.Set.of("href", "src", "style", "alttext", "actiontype");

    /** Whether {@code s} is one MathML {@code <math>} element and nothing else — presentation elements, their text, no link, script,
     *  foreign markup, comment or CDATA — so that a writer may put it in a page as it is. */
    public static boolean isMathMl(String s) {
        if (!s.startsWith("<math ")) return false;
        try { return mathMl(secureBuilder().parse(new org.xml.sax.InputSource(new java.io.StringReader(s))).getDocumentElement(), 0); }
        catch (org.xml.sax.SAXException | java.io.IOException e) { return false; }
    }

    private static boolean mathMl(org.w3c.dom.Element e, int depth) {
        if (depth > JxJson.MAX_DEPTH || !MATHML.equals(e.getNamespaceURI()) || e.getPrefix() != null || !MATHML_ELEMENTS.contains(e.getLocalName())) return false;
        var attributes = e.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            String a = attributes.item(i).getNodeName();
            if (a.equals("xmlns")) continue;
            if (!a.matches("[a-z-]+") || a.startsWith("on") || NOT_MATHML_ATTRIBUTES.contains(a)) return false;
        }
        for (var c = e.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof org.w3c.dom.Element k ? !mathMl(k, depth + 1) : c.getNodeType() != org.w3c.dom.Node.TEXT_NODE) return false;
        }
        return true;
    }

    /** A namespace-aware, XXE-hardened builder. Fails fast if the JAXP implementation cannot
     *  honor the hardening — parsing untrusted XML without it is not an option. */
    public static DocumentBuilder secureBuilder() {
        try {
            var dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            dbf.setFeature("http://apache.org/xml/features/dom/defer-node-expansion", false);     // every node is read: built late, each was built twice
            dbf.setExpandEntityReferences(false);
            dbf.setXIncludeAware(false);
            // The nesting a document may reach is OURS to bound (JxJson.MAX_DEPTH, the readers' own check, which
            // says where), not the JDK's: a JDK may set jdk.xml.maxElementDepth (25: 100), so the same
            // file read differently by JDK. Set above our cap, the readers' check speaks first on every JDK.
            dbf.setAttribute(MAX_ELEMENT_DEPTH, String.valueOf(JxJson.MAX_DEPTH + 16));
            DocumentBuilder b = dbf.newDocumentBuilder();
            b.setErrorHandler(SILENT);
            return b;
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("JAXP cannot be hardened against XXE", e);
        }
    }
}
