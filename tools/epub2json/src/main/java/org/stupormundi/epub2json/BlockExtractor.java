package org.stupormundi.epub2json;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;

/**
 * Turns one XHTML document into a flat list of text blocks in document order. A block is the text of the
 * lowest block-level element (p, div, li, h1..., tr/td) plus any stray text between blocks. A line break
 * (br) ends a block too, so a verse line is one block. Footnote markers are removed and counted.
 */
final class BlockExtractor {

    private static final Set<String> BLOCK = Set.of(
            "p", "div", "li", "ul", "ol", "dl", "dt", "dd", "h1", "h2", "h3", "h4", "h5", "h6", "table", "thead",
            "tbody", "tfoot", "tr", "td", "th", "caption", "blockquote", "section", "article", "aside", "nav",
            "header", "footer", "figure", "figcaption", "pre", "address", "main", "center", "body", "html", "hr");

    private static final Set<String> SKIP =
            Set.of("head", "style", "script", "title", "svg", "img", "audio", "video", "object", "canvas");

    private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0\\u2007\\u2009\\u202F]+");
    private static final Pattern NOTE_MARK = Pattern.compile("^[\\[(]?\\d{1,4}[\\])]?$");

    private final boolean dropNoteRefs;
    private final int docIndex;
    private final List<Paragraph> out = new ArrayList<>();
    private final StringBuilder run = new StringBuilder();
    private Element runOwner;
    private int runRefs;
    private final List<Integer> runMarkOffsets = new ArrayList<>();
    private final List<String> runMarkHrefs = new ArrayList<>();
    private final List<String> runAnchors = new ArrayList<>();

    private BlockExtractor(boolean dropNoteRefs, int docIndex) {
        this.dropNoteRefs = dropNoteRefs;
        this.docIndex = docIndex;
    }

    /** Extracts the blocks of one document; {@code docIndex} is stored in each paragraph. */
    static List<Paragraph> extract(String html, int docIndex, boolean dropNoteRefs) {
        Document document = Jsoup.parse(html, "", Parser.xmlParser());
        Element body = document.selectFirst("body");
        if (body == null) {
            // Not well-formed XHTML: let the forgiving HTML parser have a go.
            body = Jsoup.parse(html).body();
        }
        BlockExtractor extractor = new BlockExtractor(dropNoteRefs, docIndex);
        extractor.collect(body, body);
        extractor.flush();
        return extractor.out;
    }

    private void collect(Element parent, Element owner) {
        for (Node node : parent.childNodes()) {
            if (node instanceof TextNode text) {
                append(text.getWholeText(), owner);
            } else if (node instanceof Element child) {
                String name = child.normalName();
                if (SKIP.contains(name)) {
                    continue;
                }
                if (dropNoteRefs && isNoteRef(child)) {
                    if (runOwner == null) {
                        runOwner = owner;
                    }
                    runRefs++;
                    runMarkOffsets.add(run.length());
                    runMarkHrefs.add(noteHref(child));
                } else if (name.equals("br")) {
                    flush();
                } else if (BLOCK.contains(name)) {
                    flush();
                    collect(child, child);
                    flush();
                } else {
                    if (!child.id().isEmpty()) {
                        runAnchors.add(child.id());
                    }
                    collect(child, owner);
                }
            }
        }
    }

    private void append(String text, Element owner) {
        if (run.length() == 0 && text.isBlank()) {
            return;
        }
        if (runOwner == null) {
            runOwner = owner;
        }
        run.append(text);
    }

    private void flush() {
        String text = SPACES.matcher(run).replaceAll(" ").trim();
        if (!text.isEmpty() && runOwner != null) {
            Paragraph p = paragraph(text, runOwner, runRefs);
            p.noteRefs = noteRefs(text);
            p.anchorIds = anchors(runOwner);
            out.add(p);
        }
        run.setLength(0);
        runOwner = null;
        runRefs = 0;
        runMarkOffsets.clear();
        runMarkHrefs.clear();
        runAnchors.clear();
    }

    /** Positions of the removed markers in the final (whitespace-collapsed, trimmed) text. */
    private List<NoteRef> noteRefs(String text) {
        if (runMarkOffsets.isEmpty()) {
            return null;
        }
        List<NoteRef> refs = new ArrayList<>();
        for (int i = 0; i < runMarkOffsets.size(); i++) {
            String prefix = SPACES.matcher(run.substring(0, runMarkOffsets.get(i))).replaceAll(" ");
            if (prefix.startsWith(" ")) {
                prefix = prefix.substring(1);
            }
            refs.add(new NoteRef(Math.min(prefix.length(), text.length()), runMarkHrefs.get(i)));
        }
        return refs;
    }

    private List<String> anchors(Element owner) {
        List<String> ids = new ArrayList<>();
        if (!owner.id().isEmpty()) {
            ids.add(owner.id());
        }
        ids.addAll(runAnchors);
        return ids.isEmpty() ? null : ids;
    }

    /** The link target of a marker: its own href, or that of the link inside it. */
    private static String noteHref(Element marker) {
        Element link = marker.normalName().equals("a") ? marker : marker.selectFirst("a[href]");
        if (link == null || link.attr("href").isEmpty()) {
            return null;
        }
        return link.attr("href");
    }

    private Paragraph paragraph(String text, Element owner, int refs) {
        Paragraph p = new Paragraph();
        p.text = text;
        p.doc = docIndex;
        p.tag = owner.normalName();
        p.cssClass = nullIfEmpty(owner.className());
        p.role = nullIfEmpty(owner.attr("role"));
        p.epubType = nullIfEmpty(owner.attr("epub:type"));
        p.ariaLevel = parseInt(owner.attr("aria-level"));
        if (p.ariaLevel == null && p.tag.matches("h[1-6]")) {
            p.ariaLevel = p.tag.charAt(1) - '0';
        }
        String style = owner.attr("style").toLowerCase(Locale.ROOT);
        boolean centered = (style.contains("text-align") && style.contains("center"))
                || (p.cssClass != null && p.cssClass.toLowerCase(Locale.ROOT).contains("center"));
        p.centered = centered ? Boolean.TRUE : null;
        p.refs = refs > 0 ? refs : null;
        return p;
    }

    /** Footnote markers: superscripts or links that point to a note, in the several ways EPUBs write them. */
    static boolean isNoteRef(Element element) {
        String name = element.normalName();
        String epubType = element.attr("epub:type");
        String css = element.className().toLowerCase(Locale.ROOT);
        if (epubType.contains("noteref")) {
            return true;
        }
        if (name.equals("sup")) {
            if (css.contains("reference") || css.contains("mw-ref") || css.contains("noteref")) {
                return true;
            }
            return element.selectFirst("a[href^=\"#\"]") != null;
        }
        if (name.equals("a") && element.attr("href").startsWith("#")) {
            return css.contains("noteref") || NOTE_MARK.matcher(element.text().trim()).matches();
        }
        return false;
    }

    private static String nullIfEmpty(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    private static Integer parseInt(String s) {
        try {
            return s.isEmpty() ? null : Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
