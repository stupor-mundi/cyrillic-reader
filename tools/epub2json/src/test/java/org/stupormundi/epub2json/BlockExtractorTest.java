package org.stupormundi.epub2json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class BlockExtractorTest {

    private static final String HEAD = "<html xmlns=\"http://www.w3.org/1999/xhtml\" "
            + "xmlns:epub=\"http://www.idpf.org/2007/ops\"><head><title>x</title><style>p{}</style></head><body>";

    private static List<Paragraph> extract(String body) {
        return BlockExtractor.extract(HEAD + body + "</body></html>", 7, true);
    }

    private static List<String> texts(List<Paragraph> paragraphs) {
        return paragraphs.stream().map(p -> p.text).toList();
    }

    @Test
    void oneBlockPerLowestBlockElement() {
        List<Paragraph> ps = extract("<div><p>Первый   абзац.</p>\n<p>Второй\nабзац.</p></div><div>Просто текст</div>");
        assertEquals(List.of("Первый абзац.", "Второй абзац.", "Просто текст"), texts(ps));
        assertEquals("p", ps.get(0).tag);
        assertEquals("div", ps.get(2).tag);
        assertEquals(7, ps.get(0).doc);
    }

    @Test
    void strayTextBetweenBlocksIsKept() {
        assertEquals(List.of("до", "внутри", "после"), texts(extract("<div>до<p>внутри</p>после</div>")));
    }

    @Test
    void lineBreakEndsABlock() {
        assertEquals(List.of("строка один", "строка два"), texts(extract("<p>строка один<br/>строка два</p>")));
    }

    @Test
    void inlineMarkupDoesNotSplit() {
        assertEquals(List.of("Он сказал слово громко."),
                texts(extract("<p>Он <i>сказал</i> <span>сло<b>во</b></span> громко.</p>")));
    }

    @Test
    void ignoresHeadStyleAndEmptyBlocks() {
        assertEquals(List.of("a"), texts(extract("<p> </p><style>p{}</style><p>a</p><div/>")));
    }

    @Test
    void normalizesNonBreakingSpaces() {
        assertEquals(List.of("не простясь"), texts(extract("<p>не\u00A0простясь</p>")));
    }

    @Test
    void decodesEntitiesInXhtml() {
        assertEquals(List.of("a b — c"), texts(extract("<p>a&#160;b &#8212; c</p>")));
    }

    @Test
    void removesAndCountsNoteReferences() {
        List<Paragraph> ps = extract(
                "<p>Слово<sup class=\"mw-ref reference\"><a href=\"#cite_note-1\">[1]</a></sup> и ещё"
                        + "<sup><a href=\"#n2\">2</a></sup> слово.</p><p>Без заметок.</p>"
                        + "<p>Степень: x<sup>2</sup></p>");
        assertEquals("Слово и ещё слово.", ps.get(0).text);
        assertEquals(2, ps.get(0).refs);
        assertNull(ps.get(1).refs);
        // a superscript with no link to a note is real text
        assertEquals("Степень: x2", ps.get(2).text);
    }

    @Test
    void keepsBacklinkOfNoteItems() {
        List<Paragraph> ps = extract("<ol><li><a href=\"#cite_ref-1\">↑</a> Текст заметки.</li></ol>");
        assertEquals(List.of("↑ Текст заметки."), texts(ps));
        assertEquals("li", ps.get(0).tag);
    }

    @Test
    void recordsHeadingSignals() {
        List<Paragraph> ps = extract(
                "<div role=\"heading\" aria-level=\"3\" class=\"header3\"><span>II.</span></div>"
                        + "<h2>Заголовок</h2><p style=\"text-align: center;\">—————</p>");
        assertEquals("heading", ps.get(0).role);
        assertEquals(3, ps.get(0).ariaLevel);
        assertEquals("header3", ps.get(0).cssClass);
        assertTrue(ps.get(0).isStructuralHeading());
        assertEquals(2, ps.get(1).ariaLevel);
        assertTrue(ps.get(1).isStructuralHeading());
        assertTrue(ps.get(2).centered);
        assertNull(ps.get(1).centered);
    }

    @Test
    void keepsNoteReferencesWhenAskedTo() {
        List<Paragraph> ps = BlockExtractor.extract(
                HEAD + "<p>Слово<sup><a href=\"#n\">1</a></sup></p></body></html>", 0, false);
        assertEquals("Слово1", ps.get(0).text);
    }

    @Test
    void recordsWhereEachMarkerStoodAndWhereItPointed() {
        List<Paragraph> ps = extract(
                "<p>  Один  <sup><a href=\"#n1\">[1]</a></sup> два<sup><a href=\"#n2\">2</a></sup></p>");
        Paragraph p = ps.get(0);
        assertEquals("Один два", p.text);
        assertEquals(2, p.noteRefs.size());
        assertEquals(5, p.noteRefs.get(0).at);   // after "Один "
        assertEquals("#n1", p.noteRefs.get(0).to);
        assertEquals(8, p.noteRefs.get(1).at);   // at the end
        assertEquals("#n2", p.noteRefs.get(1).to);
        assertNull(p.noteRefs.get(0).note);
    }

    @Test
    void aMarkerAtTheStartOrEndOfAParagraphStaysInsideTheText() {
        Paragraph p = extract("<p><sup><a href=\"#a\">1</a></sup>Слово <sup><a href=\"#b\">2</a></sup></p>").get(0);
        assertEquals("Слово", p.text);
        assertEquals(0, p.noteRefs.get(0).at);
        assertEquals(5, p.noteRefs.get(1).at);
    }

    @Test
    void collectsIdsOfTheBlockAndOfInlineElementsAsLinkTargets() {
        List<Paragraph> ps = extract("<ol><li id=\"cite_note-1\"><a href=\"#r\">↑</a> Текст.</li></ol>"
                + "<p><span id=\"inner\">Слово</span> ещё</p><p>Без.</p>");
        assertEquals(List.of("cite_note-1"), ps.get(0).anchorIds);
        assertEquals(List.of("inner"), ps.get(1).anchorIds);
        assertNull(ps.get(2).anchorIds);
    }
}
