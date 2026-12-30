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
