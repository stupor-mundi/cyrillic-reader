package org.stupormundi.epub2json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConverterTest {

    @TempDir
    Path dir;

    private static Profile profile(String json) throws IOException {
        Path file = Files.createTempFile("profile", ".json");
        Files.writeString(file, json);
        return Profile.load(file);
    }

    private static final String RU_PROFILE = """
        { "levels": ["part", "chapter"],
          "headings": [
            { "level": "part", "pattern": "^ЧАСТЬ\\\\s+(?<n>[^\\\\s.]+)\\\\.?$", "ignoreCase": true },
            { "level": "chapter", "roman": true } ] }
        """;

    /** One big document with a part heading, chapter numbers as bare Roman numerals (the Х is Cyrillic). */
    private Path singleFileBook() throws IOException {
        StringBuilder body = new StringBuilder("<div role=\"heading\" aria-level=\"2\">ЧАСТЬ ПЕРВАЯ.</div>");
        String[] numerals = {"I.", "II.", "III.", "IV.", "V.", "VI.", "VII.", "VIII.", "IX.", "\u0425.", "XI."};
        for (String numeral : numerals) {
            body.append("<div role=\"heading\" aria-level=\"3\">").append(numeral).append("</div>")
                    .append("<p>Текст главы ").append(numeral).append("<sup class=\"mw-ref\"><a href=\"#n\">[1]</a></sup></p>");
        }
        body.append("<div role=\"heading\" aria-level=\"2\">ЧАСТЬ ВТОРАЯ.</div>")
                .append("<div>I.</div><p>Текст.</p>");
        return new EpubFixture().document("book.xhtml", body.toString()).write(dir, "book.epub");
    }

    @Test
    void cyrillicLookalikeNumeralGetsItsNumber() throws IOException {
        BookSource book = Converter.convert(List.of(singleFileBook()), profile(RU_PROFILE), null);
        List<Paragraph> headings = book.paragraphs.stream().filter(p -> p.heading != null).toList();
        assertEquals("part", headings.get(0).heading.level);
        assertEquals(1, headings.get(0).heading.number);
        Paragraph ten = headings.stream().filter(p -> p.text.equals("\u0425.")).findFirst().orElseThrow();
        assertEquals("chapter", ten.heading.level);
        assertEquals(10, ten.heading.number);
        // the "I." of the second part is a plain div, not a marked heading, but the rule still finds it
        Paragraph last = headings.get(headings.size() - 1);
        assertEquals(1, last.heading.number);
        assertEquals("chapter", last.heading.level);
    }

    @Test
    void numbersAreConsecutiveWhenAllHeadingsAreFound() throws IOException {
        Profile profile = profile(RU_PROFILE);
        BookSource book = Converter.convert(List.of(singleFileBook()), profile, null);
        assertEquals(List.of(), SequenceChecker.check(book.paragraphs, profile.effectiveLevels()));
    }

    @Test
    void withoutLookalikeHandlingTheCheckerWouldSeeAGap() {
        // chapters 9 and 11 with nothing between: what a missed Cyrillic Х looks like
        Paragraph nine = heading("chapter", 9);
        Paragraph eleven = heading("chapter", 11);
        List<String> warnings = SequenceChecker.check(List.of(heading("chapter", 8), nine, eleven), List.of("chapter"));
        assertEquals(2, warnings.size()); // the first chapter is 8, not 1; and the gap
        assertTrue(warnings.get(1).contains("9 is followed by 11"));
    }

    @Test
    void checkerRestartsNumbersInsideANewParent() {
        List<Paragraph> ps = List.of(heading("part", 1), heading("chapter", 1), heading("chapter", 2),
                heading("part", 2), heading("chapter", 1));
        assertEquals(List.of(), SequenceChecker.check(ps, List.of("part", "chapter")));
    }

    @Test
    void checkerReportsDuplicates() {
        List<Paragraph> ps = List.of(heading("chapter", 1), heading("chapter", 2), heading("chapter", 2));
        List<String> warnings = SequenceChecker.check(ps, List.of("chapter"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("Duplicate chapter number 2"));
    }

    @Test
    void notesAreCountedAndKept() throws IOException {
        BookSource book = Converter.convert(List.of(singleFileBook()), profile(RU_PROFILE), null);
        Paragraph p = book.paragraphs.stream().filter(q -> q.text.startsWith("Текст главы III.")).findFirst().orElseThrow();
        assertEquals("Текст главы III.", p.text);
        assertEquals(1, p.refs);
    }

    @Test
    void joinsUppercaseTitleBlockToChapterHeading() throws IOException {
        Profile profile = profile("""
            { "headings": [ { "level": "chapter", "pattern": "^CHAPTER\\\\s+(?<n>[IVXLC\\\\d]+)\\\\.?$", "joinNext": true } ] }
            """);
        Path epub = new EpubFixture().language("en")
                .document("c1.xhtml", "<p>CHAPTER I.</p><p>THE GUIDE.</p><p>It was a dark night.</p>")
                .document("c2.xhtml", "<p>CHAPTER II.</p><p>“Well,” said he.</p>")
                .document("c3.xhtml", "<p>CHAPTER III.</p>")
                .write(dir, "en.epub");
        BookSource book = Converter.convert(List.of(epub), profile, null);
        assertEquals(List.of("CHAPTER I. THE GUIDE.", "It was a dark night.", "CHAPTER II.", "“Well,” said he.",
                "CHAPTER III."), book.paragraphs.stream().map(p -> p.text).toList());
        assertEquals(Boolean.TRUE, book.paragraphs.get(0).heading.joined);
        assertNull(book.paragraphs.get(2).heading.joined);
        assertEquals("en", book.language);
        assertEquals(3, book.documents.size());
        assertEquals("Title of c1.xhtml", book.documents.get(0).title);
    }

    @Test
    void doesNotJoinAcrossDocuments() throws IOException {
        Profile profile = profile("""
            { "headings": [ { "level": "chapter", "pattern": "^CHAPTER\\\\s+(?<n>\\\\d+)$", "joinNext": true } ] }
            """);
        Path epub = new EpubFixture()
                .document("a.xhtml", "<p>CHAPTER 1</p>")
                .document("b.xhtml", "<p>THE NEXT FILE</p>")
                .write(dir, "x.epub");
        BookSource book = Converter.convert(List.of(epub), profile, null);
        assertEquals(2, book.paragraphs.size());
    }

    @Test
    void withoutProfileMarkupHeadingsGetTheGenericLevel() throws IOException {
        Path epub = new EpubFixture().document("a.xhtml", "<h2>Title</h2><p>Text.</p>").write(dir, "x.epub");
        BookSource book = Converter.convert(List.of(epub), Profile.empty(), null);
        assertEquals(Heading.GENERIC_LEVEL, book.paragraphs.get(0).heading.level);
        assertNull(book.paragraphs.get(1).heading);
    }

    @Test
    void markersAreLinkedToTheirNotesInTheSameDocument() throws IOException {
        Path book = new EpubFixture().document("a.xhtml",
                "<p>До<sup><a href=\"#n1\" epub:type=\"noteref\">1</a></sup> после.</p>"
                        + "<ol><li id=\"n1\" epub:type=\"footnote\"><a href=\"#r1\">↑</a> Перевод.</li></ol>")
                .write(dir, "n.epub");

        BookSource source = Converter.convert(List.of(book), Profile.empty(), null);

        assertEquals("До после.", source.paragraphs.get(0).text);
        NoteRef ref = source.paragraphs.get(0).noteRefs.get(0);
        assertEquals(2, ref.at);
        assertEquals(1, ref.note);
        assertTrue(source.paragraphs.get(ref.note).text.endsWith("Перевод."));
    }

    @Test
    void markersAreLinkedToNotesInAnotherFileOfTheEpub() throws IOException {
        Path book = new EpubFixture()
                .document("text.xhtml", "<p>Слово<sup><a href=\"notes.xhtml#e5\" epub:type=\"noteref\">5</a></sup></p>")
                .document("notes.xhtml", "<ol><li id=\"e5\">Заметка пять.</li></ol>")
                .write(dir, "two.epub");

        BookSource source = Converter.convert(List.of(book), Profile.empty(), null);

        NoteRef ref = source.paragraphs.get(0).noteRefs.get(0);
        assertEquals(1, ref.note);
        assertEquals("Заметка пять.", source.paragraphs.get(1).text);
    }

    @Test
    void sameNoteIdsInTwoVolumesLinkWithinTheirOwnDocument() throws IOException {
        String body = "<p>Слово<sup><a href=\"#n1\" epub:type=\"noteref\">1</a></sup></p><ol><li id=\"n1\">Заметка %s.</li></ol>";
        Path one = new EpubFixture().document("a.xhtml", body.formatted("один")).write(dir, "one.epub");
        Path two = new EpubFixture().document("a.xhtml", body.formatted("два")).write(dir, "two.epub");

        BookSource source = Converter.convert(List.of(one, two), Profile.empty(), null);

        assertEquals("Заметка один.", source.paragraphs.get(source.paragraphs.get(0).noteRefs.get(0).note).text);
        assertEquals("Заметка два.", source.paragraphs.get(source.paragraphs.get(2).noteRefs.get(0).note).text);
    }

    @Test
    void aMarkerWhoseTargetIsMissingStaysUnlinked() throws IOException {
        Path book = new EpubFixture().document("a.xhtml",
                "<p>Слово<sup><a href=\"#nowhere\" epub:type=\"noteref\">1</a></sup></p>").write(dir, "m.epub");

        BookSource source = Converter.convert(List.of(book), Profile.empty(), null);

        NoteRef ref = source.paragraphs.get(0).noteRefs.get(0);
        assertNull(ref.note);
        assertEquals("#nowhere", ref.to);
    }

    @Test
    void severalEpubsAreJoinedInOrder() throws IOException {
        Path one = new EpubFixture().document("a.xhtml", "<p>one</p>").write(dir, "one.epub");
        Path two = new EpubFixture().document("a.xhtml", "<p>two</p>").write(dir, "two.epub");
        BookSource book = Converter.convert(List.of(one, two), Profile.empty(), null);
        assertEquals(List.of("one", "two"), book.paragraphs.stream().map(p -> p.text).toList());
        assertEquals(List.of("one.epub", "two.epub"), book.sources);
        assertEquals(1, book.documents.get(1).source);
        assertEquals(1, book.paragraphs.get(1).doc);
    }

    @Test
    void cliWritesJsonWithStableShape() throws IOException {
        Path epub = singleFileBook();
        Path profileFile = dir.resolve("profile.json");
        Files.writeString(profileFile, RU_PROFILE);
        Path out = dir.resolve("out/book.json");

        int status = Main.run(new String[] {"--profile", profileFile.toString(), "--out", out.toString(),
                epub.toString()});
        assertEquals(0, status);

        JsonNode root = new ObjectMapper().readTree(out.toFile());
        assertEquals("epub2json/1", root.get("format").asText());
        assertEquals("ru", root.get("language").asText());
        assertEquals("Test book", root.get("title").asText());
        JsonNode first = root.get("paragraphs").get(0);
        assertEquals("ЧАСТЬ ПЕРВАЯ.", first.get("text").asText());
        assertEquals("div", first.get("tag").asText());
        assertEquals("part", first.get("heading").get("level").asText());
        assertNotNull(root.get("documents").get(0).get("path"));
        assertTrue(first.get("class") == null, "absent fields are left out");
    }

    @Test
    void cliFailsOnMissingInputAndBadProfile() throws IOException {
        assertEquals(1, Main.run(new String[] {dir.resolve("nope.epub").toString()}));
        Path bad = dir.resolve("bad.json");
        Files.writeString(bad, "{ \"headings\": [ { \"level\": \"chapter\" } ] }");
        assertEquals(1, Main.run(new String[] {"--profile", bad.toString(), singleFileBook().toString()}));
        assertEquals(1, Main.run(new String[] {"--bogus", singleFileBook().toString()}));
    }

    @Test
    void strictModeFailsOnWarnings() throws IOException {
        Path epub = new EpubFixture().document("a.xhtml", "<p>II.</p><p>x</p><p>IV.</p>").write(dir, "x.epub");
        Path profileFile = dir.resolve("p.json");
        Files.writeString(profileFile, "{ \"headings\": [ { \"level\": \"chapter\", \"roman\": true } ] }");
        assertEquals(0, Main.run(new String[] {"--profile", profileFile.toString(), epub.toString()}));
        assertEquals(2, Main.run(new String[] {"--strict", "--profile", profileFile.toString(), epub.toString()}));
    }

    private static Paragraph heading(String level, int number) {
        Paragraph p = new Paragraph();
        p.text = level + " " + number;
        p.heading = new Heading(level, number);
        return p;
    }
}
