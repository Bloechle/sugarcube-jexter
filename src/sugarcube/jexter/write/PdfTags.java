package sugarcube.jexter.write;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.COSObjectable;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.common.PDNameTreeNode;
import org.apache.pdfbox.pdmodel.common.PDNumberTreeNode;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkInfo;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkedContentReference;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDObjectReference;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.documentinterchange.taggedpdf.PDLayoutAttributeObject;
import org.apache.pdfbox.pdmodel.documentinterchange.taggedpdf.PDTableAttributeObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.viewerpreferences.PDViewerPreferences;

import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.ocd.model.OCDBreak;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDEcho;
import sugarcube.jexter.ocd.model.OCDText;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The tag tree of a TAGGED PDF (PDF/UA-1, ISO 14289-1): the inverse of
 * {@link sugarcube.jexter.pdfimport.TaggedStructureBuilder}, written beside {@link PdfWriter}'s painting.
 *
 * <p>The document's default structure becomes the {@code StructTreeRoot}; every painted leaf of the model is
 * marked as the content of the structure element that references it (the DEEPEST one: a caption inside a
 * figure keeps its words), or as an artifact — a running head or folio as {@code /Pagination} (Header, Footer),
 * an unowned path (a rule, a border, a background) as {@code /Layout}, anything else as a plain artifact. The
 * writer asks {@link #owner} for each node it paints, and marks each maximal run of consecutive nodes with one
 * owner as one marked-content sequence, OUTSIDE the node's {@code q … Q} — tagging adds operators around the
 * painting and never changes a pixel.
 *
 * <p>Ownership is per model NODE, as the structure references it: a run belongs to one element by construction,
 * so no text object is ever cut between two. A group composited as one ({@link OCDGroup#compositesAsOne}, a
 * transparency-group form) is marked as a whole, by the owner of its first painted leaf when its leaves belong to
 * several elements — the others' content inside it is then read as the first's (a limit, documented).
 *
 * <p>An element's kids are in READING order — the model's content order, which the analysis set — across pages
 * ({@code /Pg} is its first page; an MCID elsewhere is a marked-content reference). Links, form widgets and review
 * markup are tagged by their annotation ({@code Link} inside the element that shows the link's words, {@code
 * Form} and {@code Annot} at the document's end). Then the catalog says what PDF/UA asks: {@code /MarkInfo},
 * {@code /Lang}, {@code /ViewerPreferences /DisplayDocTitle}, a title, and an XMP packet naming {@code
 * pdfuaid:part 1}.
 */
final class PdfTags {

    /** An artifact's kind: what the content is when no element owns it. */
    enum Artifact { HEADER, FOOTER, LAYOUT, PLAIN }

    /** {@link #owner}'s answer for a plain group whose leaves belong to several owners: mark inside it. */
    static final Object MIXED = new Object();

    private final OCDDocument doc;
    private final OCDIndex ix;
    private final Elem root;
    private final Map<OCDNode, Elem> owners = new IdentityHashMap<>();       // leaf → its deepest element
    private final Map<OCDNode, Object> cache = new IdentityHashMap<>();
    private final Map<OCDNode, Long> reading = new IdentityHashMap<>();       // node → (page, place in the content)
    private final List<List<Elem>> mcids = new ArrayList<>();                 // page → its MCIDs' owners
    private final Map<Artifact, PDPropertyList> artifacts = new HashMap<>();
    private Mc open;                                                         // the sequence being written, if an element's

    /** A structure element to write: from the model's tree, or made here for an annotation. */
    private static final class Elem {
        final OCDStructNode src;
        final Elem parent;
        final List<Elem> kids = new ArrayList<>();
        final List<Mc> mcs = new ArrayList<>();
        final List<Annot> annots = new ArrayList<>();
        String type;
        int level;                    // a heading's level as written, 1..6, none skipped
        boolean painted;              // owns a leaf that paints: kept
        boolean grid;                 // a row or a cell of a kept table: kept, empty or not (the grid stays whole)
        PDStructureElement pd, holder;   // the element, and the one that holds its content (an item's LBody)

        Elem(OCDStructNode src, Elem parent) { this.src = src; this.parent = parent; }

        boolean kept() {
            if (painted || grid || !mcs.isEmpty() || !annots.isEmpty()) return true;
            for (Elem k : kids) if (k.kept()) return true;
            return false;
        }

        long key() {
            long k = Long.MAX_VALUE;
            for (Mc m : mcs) k = Math.min(k, m.key);
            for (Annot a : annots) k = Math.min(k, a.key);
            for (Elem e : kids) k = Math.min(k, e.key());
            return k;
        }
    }

    /** One marked-content sequence: its page, its MCID there, and where its content is read. */
    private static final class Mc {
        final int page, mcid;
        long key = Long.MAX_VALUE;
        Mc(int page, int mcid) { this.page = page; this.mcid = mcid; }
    }

    private record Annot(int page, PDAnnotation annotation, long key) {}

    PdfTags(OCDDocument doc) {
        this.doc = doc;
        this.ix = OCDIndex.of(doc);
        for (int p = 0; p < doc.pageCount(); p++) {
            long base = (long) p << 32;
            long[] i = {0};
            doc.page(p).nodes().forEach(n -> reading.put(n, base + i[0]++));
            mcids.add(new ArrayList<>());
        }
        OCDStructNode tree = doc.structure();
        root = new Elem(tree != null ? tree : new OCDStructNode(OCDStructNode.Type.DOCUMENT), null);
        if (tree != null) own(root, 0);
        for (int p = 0; p < doc.pageCount(); p++) for (OCDNode n : doc.page(p).content()) painted(n);
        types(root, false, new ArrayDeque<>());
    }

    // ── ownership ─────────────────────────────────────────────────────────────────

    /** Every leaf a node references is owned by it — walked parent first, so the deepest element wins. A leaf two
     *  unrelated elements reference (a drawing's graphic that engulfs the words of a list item or a caption set
     *  inside it) stays the first's, unless the first is a figure and the leaf is text: words are read where the
     *  text puts them, not hidden behind a figure's alternate text. */
    private void own(Elem e, int depth) {
        for (OCDStructNode.Ref r : e.src.refs()) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n != null) n.stream().filter(PdfTags::isLeaf).forEach(l -> {
                Elem was = owners.get(l);
                if (was == null || below(e, was) || l instanceof OCDText && isFigure(was) && !isFigure(e)) owners.put(l, e);
            });
        }
        if (depth >= 256) return;                                            // the tree's own bound (TaggedStructureBuilder)
        for (OCDStructNode c : e.src.children()) {
            Elem k = new Elem(c, e);
            e.kids.add(k);
            own(k, depth + 1);
        }
    }

    private static boolean below(Elem e, Elem ancestor) {
        for (Elem p = e.parent; p != null; p = p.parent) if (p == ancestor) return true;
        return false;
    }

    private static boolean isFigure(Elem e) { return e.src.type() == OCDStructNode.Type.FIGURE; }

    private void painted(OCDNode n) {
        if (doc.hides(n)) return;
        if (n instanceof OCDGroup g) { for (OCDNode c : g.children()) painted(c); return; }
        Elem e = paints(n) ? owners.get(n) : null;
        if (e != null) e.painted = true;
    }

    private static boolean isLeaf(OCDNode n) { return n instanceof OCDText || n instanceof OCDPath || n instanceof OCDImage; }

    /** Whether a leaf leaves a mark (ink, or invisible text — which is text all the same). */
    private static boolean paints(OCDNode n) {
        return switch (n) {
            case OCDText t  -> !t.glyphs().isEmpty();
            case OCDEcho e  -> true;
            case OCDPath p  -> p.geometry() != null && (p.isFilled() || p.isStroked());
            case OCDImage i -> i.resourceRef() != null;
            default         -> false;
        };
    }

    /** What {@code n} is marked as: its {@link Elem}, an {@link Artifact}, {@link #MIXED} (a plain group to mark
     *  inside), or {@code null} when it paints nothing. */
    Object owner(OCDNode n) {
        Object o = cache.get(n);
        if (o == null && !cache.containsKey(n)) { o = resolve(n); cache.put(n, o); }
        return o;
    }

    private Object resolve(OCDNode n) {
        if (doc.hides(n)) return null;
        if (n instanceof OCDGroup g) {
            Object first = null, all = null;
            for (OCDNode c : OCDNode.inPaintOrder(g.children())) {
                Object o = owner(c);
                if (o == null) continue;
                if (first == null) { first = o instanceof Elem || o instanceof Artifact ? o : firstOf(c); all = o; }
                else if (o != all) all = MIXED;
            }
            if (all == MIXED && g.compositesAsOne()) return first;           // one form, one owner (see the class note)
            return all;
        }
        if (n instanceof OCDBreak || !paints(n)) return null;
        Elem e = owners.get(n);
        if (e != null) return e;
        if (n instanceof OCDText t) {
            if ("page-header".equals(t.role())) return Artifact.HEADER;
            if ("page-footer".equals(t.role())) return Artifact.FOOTER;
            return Artifact.PLAIN;
        }
        return n instanceof OCDPath || n instanceof OCDEcho ? Artifact.LAYOUT : Artifact.PLAIN;
    }

    /** The owner of the first painted leaf under {@code n}. */
    private Object firstOf(OCDNode n) {
        if (n instanceof OCDGroup g) {
            for (OCDNode c : OCDNode.inPaintOrder(g.children())) {
                Object o = owner(c);
                if (o != null) return o instanceof Elem || o instanceof Artifact ? o : firstOf(c);
            }
            return null;
        }
        return owner(n);
    }

    // ── marking ───────────────────────────────────────────────────────────────────

    /** Open the sequence of {@code owner} on page {@code page}: {@code /P <</MCID n>> BDC} for an element (the
     *  MCID inline), {@code /Artifact} with its properties for an artifact. */
    void begin(PDPageContentStream cs, Object owner, int page) throws IOException {
        if (owner instanceof Elem e) {
            List<Elem> list = mcids.get(page);
            open = new Mc(page, list.size());
            list.add(e);
            e.mcs.add(open);
            cs.beginMarkedContent(COSName.getPDFName("LI".equals(e.type) ? "LBody" : e.type), open.mcid);
        } else if (owner == Artifact.PLAIN) {
            cs.beginMarkedContent(COSName.ARTIFACT);
        } else {
            cs.beginMarkedContent(COSName.ARTIFACT, artifacts.computeIfAbsent((Artifact) owner, PdfTags::properties));
        }
    }

    /** {@code n} is painted in the open sequence: the sequence is read where its earliest node is. */
    void note(OCDNode n) {
        if (open == null) return;
        Long k = reading.get(n);
        if (k != null) open.key = Math.min(open.key, k);
    }

    void end(PDPageContentStream cs) throws IOException {
        cs.endMarkedContent();
        open = null;
    }

    private static PDPropertyList properties(Artifact a) {
        COSDictionary d = new COSDictionary();
        d.setItem(COSName.TYPE, COSName.getPDFName(a == Artifact.LAYOUT ? "Layout" : "Pagination"));
        if (a != Artifact.LAYOUT) d.setItem(COSName.SUBTYPE, COSName.getPDFName(a == Artifact.HEADER ? "Header" : "Footer"));
        d.setDirect(true);
        return PDPropertyList.create(d);
    }

    // ── types ─────────────────────────────────────────────────────────────────────

    /** Each kept element's standard type, before any page is painted (the BDC names it). Headings are renumbered
     *  in reading order so the first is H1 and no level is skipped (PDF/UA 7.4.2): a heading's level is one more
     *  than the number of open headings above it. */
    private void types(Elem e, boolean inToc, Deque<Integer> open) {
        if (!e.kept() && e != root) return;
        OCDStructNode s = e.src;
        if (s.type() == OCDStructNode.Type.TABLE) grid(e);
        e.type = switch (s.type()) {
            case DOCUMENT  -> "Document";
            case SECTION   -> "Sect";
            case HEADING   -> {
                int lv = s.headingLevel();
                while (!open.isEmpty() && open.peek() >= lv) open.pop();
                open.push(lv);
                e.level = Math.min(OCDStructNode.MAX_LEVEL, open.size());
                yield "H" + e.level;
            }
            case PARAGRAPH -> "P";
            case LIST      -> "L";
            case ITEM      -> inToc ? "TOCI" : "LI";
            case TABLE     -> "Table";
            case ROW       -> "TR";
            case CELL      -> s.header() != OCDStructNode.HeaderKind.NONE ? "TH" : "TD";
            case FIGURE    -> "Figure";
            case CAPTION   -> "Caption";
            case QUOTE     -> "BlockQuote";
            case CODE      -> "Code";
            case FORMULA   -> "Formula";
            case NOTE      -> "Note";
            case TOC       -> "TOC";
            case SPAN, OTHER -> "Span";
        };
        boolean toc = inToc || s.type() == OCDStructNode.Type.TOC;
        for (Elem k : e.kids) types(k, toc && s.type() != OCDStructNode.Type.ITEM, open);
    }

    /** A kept table keeps every row and cell the model gives it: a cell with nothing painted (its words held by
     *  a neighbour) is an empty cell, never a hole that shifts its row's columns. */
    private static void grid(Elem e) {
        for (Elem k : e.kids)
            if (k.src.type() == OCDStructNode.Type.ROW || k.src.type() == OCDStructNode.Type.CELL) { k.grid = true; grid(k); }
    }

    // ── the tree, once every page is written ──────────────────────────────────────

    /** Write the tag tree, the parent tree, the annotations' elements and the catalog's PDF/UA entries. */
    void finish(PDDocument pdf) throws IOException {
        annotations(pdf);
        PDStructureTreeRoot tree = new PDStructureTreeRoot();
        Map<String, PDStructureElement> ids = new HashMap<>();
        if (root.kept()) build(root, tree, pdf, ids);

        Map<Integer, COSObjectable> parents = new HashMap<>();
        int key = 0;
        for (int p = 0; p < mcids.size(); p++) {
            if (mcids.get(p).isEmpty()) continue;
            COSArray arr = new COSArray();
            for (Elem e : mcids.get(p)) arr.add(e.holder.getCOSObject());
            parents.put(key, new PDParentTreeValue(arr));
            pdf.getPage(p).setStructParents(key++);
        }
        for (Elem e : annotationElems) for (Annot a : e.annots) {
            a.annotation().setStructParent(key);
            parents.put(key++, new PDParentTreeValue(e.holder.getCOSObject()));
        }
        PDNumberTreeNode parentTree = new PDNumberTreeNode(PDParentTreeValue.class);
        parentTree.setNumbers(parents);
        tree.setParentTree(parentTree);
        tree.setParentTreeNextKey(key);
        if (!ids.isEmpty()) {
            PDNameTreeNode<PDStructureElement> idTree = new PDNameTreeNode<>() {
                @Override protected PDStructureElement convertCOSToPD(org.apache.pdfbox.cos.COSBase base) {
                    return new PDStructureElement((COSDictionary) base);
                }
                @Override protected PDNameTreeNode<PDStructureElement> createChildNode(COSDictionary dic) { return null; }
            };
            idTree.setNames(ids);
            tree.setIDTree(idTree);
        }
        var catalog = pdf.getDocumentCatalog();
        catalog.setStructureTreeRoot(tree);
        PDMarkInfo mark = new PDMarkInfo();
        mark.setMarked(true);
        catalog.setMarkInfo(mark);
        catalog.setLanguage(language());
        PDViewerPreferences vp = new PDViewerPreferences(new COSDictionary());
        vp.setDisplayDocTitle(true);
        catalog.setViewerPreferences(vp);
        String title = title();
        pdf.getDocumentInformation().setTitle(title);
        PDMetadata xmp = new PDMetadata(pdf);
        xmp.importXMPMetadata(xmp(title, language()).getBytes(StandardCharsets.UTF_8));
        catalog.setMetadata(xmp);
        pdf.setVersion(1.7f);
    }

    private final List<Elem> annotationElems = new ArrayList<>();

    /** Every annotation becomes the content of an element: a link a {@code Link} in the element whose words it
     *  covers (where it is read), a widget a {@code Form}, other markup an {@code Annot} at the document's end. A
     *  page with annotations takes them in structure order ({@code /Tabs /S}); each says what it is ({@code
     *  /Contents}). A popup belongs to its parent and is not tagged. */
    private void annotations(PDDocument pdf) throws IOException {
        for (int p = 0; p < pdf.getNumberOfPages(); p++) {
            PDPage page = pdf.getPage(p);
            List<PDAnnotation> list = page.getAnnotations();
            if (list.isEmpty()) continue;
            page.getCOSObject().setItem(COSName.getPDFName("Tabs"), COSName.S);
            for (PDAnnotation a : list) {
                if (a instanceof PDAnnotationPopup) continue;
                Elem host = root;
                long key = Long.MAX_VALUE;
                String type = a instanceof PDAnnotationLink ? "Link" : a instanceof PDAnnotationWidget ? "Form" : "Annot";
                if (a instanceof PDAnnotationLink) {
                    OCDText words = wordsUnder(p, a.getRectangle());
                    if (words != null) {
                        Elem e = owners.get(words);
                        if (e != null && e.kept()) host = e;
                        key = reading.getOrDefault(words, Long.MAX_VALUE);
                    }
                    if (a.getContents() == null) a.setContents(linkText(p, a));
                } else if (a.getContents() == null) {
                    a.setContents(a instanceof PDAnnotationWidget ? "Form field" : "Annotation");
                }
                Elem e = new Elem(new OCDStructNode(OCDStructNode.Type.OTHER), host);
                e.type = type;
                e.annots.add(new Annot(p, a, key));
                host.kids.add(e);
                annotationElems.add(e);
            }
        }
    }

    /** The first run (in reading order) that a link's rectangle covers, on page {@code p}. */
    private OCDText wordsUnder(int p, PDRectangle r) {
        if (r == null) return null;
        JxRect box = new JxRect(r.getLowerLeftX(), r.getLowerLeftY(), r.getWidth(), r.getHeight());
        return doc.page(p).texts().filter(t -> !t.text().isBlank() && t.bounds().intersects(box)).findFirst().orElse(null);
    }

    /** What a link says: the words it covers, else where it leads. */
    private String linkText(int p, PDAnnotation a) {
        JxRect box = new JxRect(a.getRectangle().getLowerLeftX(), a.getRectangle().getLowerLeftY(),
                                a.getRectangle().getWidth(), a.getRectangle().getHeight());
        StringBuilder b = new StringBuilder();
        doc.page(p).texts().filter(t -> t.bounds().intersects(box)).forEach(t -> b.append(t.text()));
        String s = OCDIndex.nfkc(b.toString()).strip().replaceAll("\\s+", " ");
        if (!s.isEmpty()) return s;
        if (a instanceof PDAnnotationLink l && l.getAction() instanceof org.apache.pdfbox.pdmodel.interactive.action.PDActionURI u)
            return u.getURI();
        return "Link";
    }

    /** {@code e} and its kept kids under {@code parent}, kids merged in reading order: the model's children keep
     *  their order, and each marked-content sequence goes before the first child read after it. */
    private void build(Elem e, PDStructureNode parent, PDDocument pdf, Map<String, PDStructureElement> ids) {
        PDStructureElement pd = new PDStructureElement(e.type, parent);
        parent.appendKid(pd);
        e.pd = pd;
        OCDStructNode s = e.src;
        if (!s.lang().isBlank()) pd.setLanguage(s.lang());
        int page = firstPage(e);
        if (page >= 0) pd.setPage(pdf.getPage(page));
        switch (e.type) {
            case "Figure"  -> { pd.setAlternateDescription(alt(e)); bbox(pd, e); }
            case "Formula" -> pd.setAlternateDescription(alt(e));
            case "TH", "TD" -> table(pd, s);
            case "Note"    -> { String id = "note-" + (ids.size() + 1); pd.setElementIdentifier(id); ids.put(id, pd); }
            default        -> { }
        }
        PDStructureElement into = pd;
        if ("LI".equals(e.type)) {                                        // an item's content is its body
            into = new PDStructureElement("LBody", pd);
            pd.appendKid(into);
            if (page >= 0) into.setPage(pdf.getPage(page));
        }
        e.holder = into;
        List<Mc> mcs = new ArrayList<>(e.mcs);
        mcs.sort(Comparator.comparingLong(m -> m.key));
        List<Annot> annots = new ArrayList<>(e.annots);
        List<Elem> kids = e.kids.stream().filter(Elem::kept).toList();
        int m = 0;
        for (Elem k : kids) {
            long before = k.key();
            while (m < mcs.size() && mcs.get(m).key < before) content(into, mcs.get(m++), page, pdf);
            build(k, into, pdf, ids);
        }
        while (m < mcs.size()) content(into, mcs.get(m++), page, pdf);
        if ("Table".equals(e.type)) pad(e);
        for (Annot a : annots) {
            PDObjectReference objr = new PDObjectReference();
            objr.setReferencedObject(a.annotation());
            objr.setPage(pdf.getPage(a.page()));
            into.appendKid(objr);
            if (page < 0) pd.setPage(pdf.getPage(a.page()));
        }
    }

    /** Every row of a table as wide as the widest (PDF/UA 7.2, rule 42): a row the model left short — a cell the
     *  detection never saw — is completed with empty cells. A row's width counts its cells' spans and the cells
     *  of rows above that span down into it. */
    private static void pad(Elem table) {
        List<Elem> rows = table.kids.stream().filter(k -> "TR".equals(k.type)).toList();
        int[] width = new int[rows.size()];
        for (int r = 0; r < rows.size(); r++)
            for (Elem c : rows.get(r).kids) {
                if (c.pd == null || !("TD".equals(c.type) || "TH".equals(c.type))) continue;
                for (int d = 0; d < c.src.rowSpan() && r + d < rows.size(); d++) width[r + d] += c.src.colSpan();
            }
        int max = 0;
        for (int w : width) max = Math.max(max, w);
        for (int r = 0; r < rows.size(); r++)
            for (int i = width[r]; i < max; i++) rows.get(r).pd.appendKid(new PDStructureElement("TD", rows.get(r).pd));
    }

    /** An MCID as a kid: a plain integer on the element's own page, a reference naming its page elsewhere. */
    private static void content(PDStructureElement into, Mc m, int page, PDDocument pdf) {
        if (m.page == page) { into.appendKid(m.mcid); return; }
        PDMarkedContentReference r = new PDMarkedContentReference();
        r.setPage(pdf.getPage(m.page));
        r.setMCID(m.mcid);
        into.appendKid(r);
    }

    /** The page of the element's first content in reading order, or -1. */
    private static int firstPage(Elem e) {
        return e.mcs.stream().min(Comparator.comparingLong(m -> m.key)).map(m -> m.page).orElse(-1);
    }

    /** A figure's or a formula's words for a reader: the author's alternate text, else its caption, else the words
     *  it holds; a figure with none of them is called « Figure » — nothing better is known of it. */
    private String alt(Elem e) {
        OCDStructNode s = e.src;
        if (!s.alt().isBlank()) return s.alt();
        for (OCDStructNode c : s.children())
            if (c.type() == OCDStructNode.Type.CAPTION) { String t = ix.text(c); if (!t.isBlank()) return t; }
        String t = ix.text(s);
        if (!t.isBlank()) return t;
        for (OCDStructNode c : s.children()) { String w = ix.text(c); if (!w.isBlank()) return w; }
        return e.type.equals("Formula") ? "Formula" : "Figure";
    }

    /** A figure's box on its page (Layout BBox): the union of what its references paint there. */
    private void bbox(PDStructureElement pd, Elem e) {
        int page = firstPage(e);
        JxRect box = JxRect.EMPTY;
        for (OCDStructNode.Ref r : e.src.refs()) {
            if (r.page() != page) continue;
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n != null) box = box.union(n.ink());
        }
        if (box.isEmpty()) return;
        PDLayoutAttributeObject a = new PDLayoutAttributeObject();
        a.setBBox(new PDRectangle((float) box.minX(), (float) box.minY(), (float) box.width(), (float) box.height()));
        pd.addAttribute(a);
    }

    /** A cell's table attributes: a header's scope, a merged cell's spans. */
    private static void table(PDStructureElement pd, OCDStructNode s) {
        boolean scope = s.header() != OCDStructNode.HeaderKind.NONE;
        if (!scope && s.colSpan() == 1 && s.rowSpan() == 1) return;
        PDTableAttributeObject a = new PDTableAttributeObject();
        if (scope) a.setScope(switch (s.header()) {
            case ROW  -> PDTableAttributeObject.SCOPE_ROW;
            case BOTH -> PDTableAttributeObject.SCOPE_BOTH;
            default   -> PDTableAttributeObject.SCOPE_COLUMN;
        });
        if (s.colSpan() > 1) a.setColSpan(s.colSpan());
        if (s.rowSpan() > 1) a.setRowSpan(s.rowSpan());
        pd.addAttribute(a);
    }

    // ── the catalog's words ───────────────────────────────────────────────────────

    /** The document's language: as declared, else as the analysis detected it ({@code LanguageDetector}); « en »
     *  only when neither said anything, logged — PDF/UA needs one, and it is a guess. */
    private String language() {
        String l = doc.meta().language();
        if (l != null && !l.isBlank()) return l.strip();
        if (!warnedLanguage) { JxLog.warn(PdfTags.class, "no language declared or detected: the tagged PDF says \"en\""); warnedLanguage = true; }
        return "en";
    }
    private boolean warnedLanguage;

    /** The title a reader shows: the document's own, else its first heading, else its first words. */
    private String title() {
        String t = doc.meta().title();
        if (t != null && !t.isBlank()) return t.strip();
        String h = firstHeading(root);
        if (h != null) return h;
        for (int p = 0; p < doc.pageCount(); p++)
            for (OCDText r : doc.page(p).texts().toList())
                if (!r.text().isBlank() && !"page-header".equals(r.role()) && !"page-footer".equals(r.role())) {
                    String w = OCDIndex.nfkc(r.text()).strip();
                    return w.length() > 80 ? w.substring(0, 80) : w;
                }
        return "Untitled document";
    }

    private String firstHeading(Elem e) {
        if (e.src.type() == OCDStructNode.Type.HEADING && e.kept()) {
            String t = ix.text(e.src);
            if (!t.isBlank()) return t;
        }
        for (Elem k : e.kids) { String t = firstHeading(k); if (t != null) return t; }
        return null;
    }

    /** The XMP packet, written by hand: the title (as {@code /Info} says it) and the PDF/UA part. */
    static String xmp(String title, String lang) {
        return "<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n"
             + "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n"
             + " <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n"
             + "  <rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\""
             + " xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\" xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" xmlns:pdfuaid=\"http://www.aiim.org/pdfua/ns/id/\">\n"
             + "   <dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">" + esc(title) + "</rdf:li></rdf:Alt></dc:title>\n"
             + "   <dc:language><rdf:Bag><rdf:li>" + esc(lang) + "</rdf:li></rdf:Bag></dc:language>\n"
             + "   <pdf:Producer>" + sugarcube.jexter.core.JxOrigin.NAME + "</pdf:Producer>\n"
             + "   <xmp:CreatorTool>" + sugarcube.jexter.core.JxOrigin.BY + "</xmp:CreatorTool>\n"
             + "   <pdfuaid:part>1</pdfuaid:part>\n"
             + "  </rdf:Description>\n"
             + " </rdf:RDF>\n"
             + "</x:xmpmeta>\n"
             + "<?xpacket end=\"w\"?>";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
