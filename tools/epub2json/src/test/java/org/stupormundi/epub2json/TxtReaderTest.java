package org.stupormundi.epub2json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TxtReaderTest {

    @TempDir
    Path dir;

    private static List<String> texts(List<Paragraph> paragraphs) {
        return paragraphs.stream().map(p -> p.text).toList();
    }

    @Test
    void splitsOnEmptyLinesAndJoinsWrappedLines() {
        List<Paragraph> ps = TxtReader.parse("Первая строка\nвторая строка.\n\n\n  \nВторой абзац.\n", 3, Profile.empty());
        assertEquals(List.of("Первая строка вторая строка.", "Второй абзац."), texts(ps));
        assertEquals(3, ps.get(0).doc);
        assertNull(ps.get(0).tag);
    }

    @Test
    void cleansLikeTextprep() {
        String content = "\uFEFFСлово[12] и\u00A0слово\u200B.\r\n\r\n[3]\r\n\r\nКонец";
        List<Paragraph> ps = TxtReader.parse(content, 0, Profile.empty());
        assertEquals(List.of("Слово и слово.", "Конец"), texts(ps));
        assertEquals(1, ps.get(0).refs);
        assertNull(ps.get(1).refs);
    }

    @Test
    void splitModeMakesEveryLineAParagraph() throws IOException {
        Path profile = dir.resolve("p.json");
        Files.writeString(profile, "{ \"txtLines\": \"split\" }");
        List<Paragraph> ps = TxtReader.parse("Строка один,\nстрока два.\n\nПроза.", 0, Profile.load(profile));
        assertEquals(List.of("Строка один,", "строка два.", "Проза."), texts(ps));
    }

    @Test
    void badTxtLinesValueIsRejected() throws IOException {
        Path profile = dir.resolve("p.json");
        Files.writeString(profile, "{ \"txtLines\": \"both\" }");
        assertThrows(IllegalArgumentException.class, () -> Profile.load(profile));
    }

    @Test
    void textFilesGetHeadingsFromTheProfile() throws IOException {
        Path txt = dir.resolve("book.txt");
        Files.writeString(txt, "Глава I. Начало\n\nТекст.\n\nГЛАВА II. КОНЕЦ\n\nЕщё текст.\n");
        Path profileFile = dir.resolve("p.json");
        Files.writeString(profileFile, """
            { "headings": [ { "level": "chapter", "pattern": "^Глава\\\\s+(?<n>[^\\\\s.]+)\\\\.?(\\\\s|$)", "ignoreCase": true } ] }
            """);
        Profile profile = Profile.load(profileFile);

        BookSource book = Converter.convert(List.of(txt), profile, "ru");
        assertEquals("ru", book.language);
        assertEquals("book.txt", book.documents.get(0).path);
        assertEquals(1, book.paragraphs.get(0).heading.number);
        assertEquals(2, book.paragraphs.get(2).heading.number);
        assertEquals(List.of(), SequenceChecker.check(book.paragraphs, profile.effectiveLevels()));
    }

    @Test
    void textAndEpubCanBeMixed() throws IOException {
        Path txt = dir.resolve("a.TXT");
        Files.writeString(txt, "из текста");
        Path epub = new EpubFixture().document("a.xhtml", "<p>из epub</p>").write(dir, "b.epub");
        BookSource book = Converter.convert(List.of(txt, epub), Profile.empty(), null);
        assertEquals(List.of("из текста", "из epub"), texts(book.paragraphs));
        assertEquals(List.of(0, 1), book.documents.stream().map(d -> d.source).toList());
    }
}
