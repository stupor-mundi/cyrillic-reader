package org.stupormundi.epub2json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LabelerTest {

    @TempDir
    Path dir;

    private static BookSource.DocumentInfo doc(int index, String path, String landmark) {
        BookSource.DocumentInfo d = new BookSource.DocumentInfo();
        d.index = index;
        d.path = path;
        d.landmark = landmark;
        return d;
    }

    private static Paragraph p(int doc, String text) {
        Paragraph p = new Paragraph();
        p.doc = doc;
        p.text = text;
        return p;
    }

    private static Paragraph named(int doc, String text) {
        Paragraph p = p(doc, text);
        p.heading = new Heading("chapter", 1);
        return p;
    }

    private static Paragraph generic(int doc, String text) {
        Paragraph p = p(doc, text);
        p.heading = new Heading(Heading.GENERIC_LEVEL, null);
        return p;
    }

    private static List<String> kinds(BookSource book) {
        return book.paragraphs.stream().map(q -> q.kind).toList();
    }

    private static BookSource book(List<BookSource.DocumentInfo> docs, Paragraph... paragraphs) {
        BookSource book = new BookSource();
        book.documents = docs;
        book.paragraphs = new ArrayList<>(List.of(paragraphs));
        return book;
    }

    private static Profile profileWithNamedHeadings() {
        Profile profile = new Profile();
        HeadingRule rule = new HeadingRule();
        rule.level = "chapter";
        rule.roman = true;
        profile.headings.add(rule);
        return profile;
    }

    @Test
    void frontNotesBackAndBodyByRules() {
        BookSource book = book(
                List.of(doc(0, "title.xhtml", null), doc(1, "text.xhtml", "bodymatter"),
                        doc(2, "about.xhtml", "copyright-page")),
                generic(0, "Title"), p(0, "Contents"), named(1, "I."), p(1, "Text."), generic(1, "A heading"),
                p(1, "↑ note"), p(2, "Licence"));
        Labeler.label(book, profileWithNamedHeadings(), List.of());
        assertEquals(List.of("front", "front", "heading", "body", "heading", "note", "back"), kinds(book));
    }

    @Test
    void noFrontWhenTheProfileNamesNoHeadings() {
        BookSource book = book(List.of(doc(0, "a.txt", null)), generic(0, "Title"), p(0, "Text"));
        Labeler.label(book, Profile.empty(), List.of());
        assertEquals(List.of("heading", "body"), kinds(book));
    }

    @Test
    void landmarkDocumentsBeforeTheFirstOrdinaryOneAreFront() {
        BookSource book = book(
                List.of(doc(0, "cover.xhtml", "cover"), doc(1, "toc.xhtml", "toc"), doc(2, "c1.xhtml", null),
                        doc(3, "end.xhtml", "backmatter")),
                p(0, "Cover"), p(1, "Contents"), p(2, "Text"), p(3, "End"));
        Labeler.label(book, Profile.empty(), List.of());
        assertEquals(List.of("front", "front", "body", "back"), kinds(book));
    }

    @Test
    void profileDocumentRuleBeatsEverythingButTheLabelsFile() {
        Profile profile = profileWithNamedHeadings();
        DocumentRule rule = new DocumentRule();
        rule.path = "1960";
        rule.kind = "other";
        profile.documents.add(rule);
        BookSource book = book(List.of(doc(0, "ed_1960.xhtml", null), doc(1, "ed_1978.xhtml", null)),
                named(0, "I."), p(0, "Commentary"), named(1, "I."), p(1, "Novel"));
        Labeler.label(book, profile, List.of());
        // the chapter heading inside the 1960 document does not count as "first named heading"
        assertEquals(List.of("other", "other", "heading", "body"), kinds(book));
    }

    @Test
    void labelsFileOverridesAutomaticKinds() {
        BookSource book = book(List.of(doc(0, "a.xhtml", null)), p(0, "a"), p(0, "b"), p(0, "c"), p(0, "d"));
        LabelRange range = new LabelRange();
        range.from = 1;
        range.to = 2;
        range.kind = "other";
        Labeler.label(book, Profile.empty(), List.of(range));
        assertEquals(List.of("body", "other", "other", "body"), kinds(book));
    }

    @Test
    void badRangesAndKindsAreRejected() throws IOException {
        BookSource book = book(List.of(doc(0, "a.xhtml", null)), p(0, "a"));
        LabelRange outside = new LabelRange();
        outside.from = 0;
        outside.to = 5;
        outside.kind = "other";
        assertThrows(IllegalArgumentException.class, () -> Labeler.label(book, Profile.empty(), List.of(outside)));

        Path file = dir.resolve("labels.json");
        Files.writeString(file, "[ { \"from\": 0, \"to\": 0, \"kind\": \"junk\" } ]");
        assertThrows(IllegalArgumentException.class, () -> Labeler.loadRanges(file));
    }

    @Test
    void labelsFileIsReadAndAppliedByTheCli() throws IOException {
        Path epub = new EpubFixture().document("a.xhtml", "<p>one</p><p>two</p><p>three</p>").write(dir, "x.epub");
        Path labels = dir.resolve("labels.json");
        Files.writeString(labels, "[ { \"from\": 2, \"to\": 2, \"kind\": \"back\" } ]");
        Path out = dir.resolve("out.json");
        assertEquals(0, Main.run(new String[] {"--labels", labels.toString(), "--out", out.toString(), epub.toString()}));
        String json = Files.readString(out);
        assertEquals(2, json.split("\"kind\" : \"body\"", -1).length - 1);
        assertEquals(1, json.split("\"kind\" : \"back\"", -1).length - 1);
    }
}
