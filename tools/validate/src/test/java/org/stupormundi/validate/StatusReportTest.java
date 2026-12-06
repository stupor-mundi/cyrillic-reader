package org.stupormundi.validate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The status view over a book of four one-paragraph chapters (s001 to s004), each with its own audio file and chunk.
 * Each test sets up the files for one situation and reads the line of a chapter.
 */
class StatusReportTest {

    @TempDir
    Path dataDir;

    private Path book;

    @BeforeEach
    void emptyBook() throws IOException {
        book = dataDir.resolve("tiny");
        Files.createDirectories(book);
    }

    private void write(String name, String json) throws IOException {
        Path file = book.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, json, StandardCharsets.UTF_8);
    }

    private static String ids(String prefix, int n) {
        return IntStream.rangeClosed(1, n).mapToObj(i -> String.format("{\"id\":\"%s-%06d\"}", prefix, i))
            .collect(Collectors.joining(","));
    }

    /** ru.json and en.json with four paragraphs. */
    private void texts() throws IOException {
        write("ru.json", "{\"lang\":\"ru\",\"paragraphs\":[" + ids("ru", 4) + "]}");
        write("en.json", "{\"lang\":\"en\",\"paragraphs\":[" + ids("en", 4) + "]}");
    }

    /** audio_index.json with s001..s004, each one paragraph; the mp3 files are not created. */
    private void segments() throws IOException {
        write("audio_index.json", "{\"bookId\":\"tiny\",\"segments\":[" + IntStream.rangeClosed(1, 4).mapToObj(i -> String.format(
            "{\"id\":\"s%03d\",\"title\":\"T\",\"audioFile\":\"audio/s%03d.mp3\",\"startParagraph\":\"ru-%06d\","
                + "\"contentStartParagraph\":\"ru-%06d\",\"endParagraph\":\"ru-%06d\"}", i, i, i, i, i))
            .collect(Collectors.joining(",")) + "]}");
    }

    /** chunks.json with one chunk per paragraph, for the first `n` paragraphs. */
    private void chunks(int n) throws IOException {
        write("chunks.json", "{\"bookId\":\"tiny\",\"chunks\":[" + IntStream.rangeClosed(1, n).mapToObj(i -> String.format(
            "{\"id\":\"c%06d\",\"ru\":[\"ru-%06d\"],\"en\":[\"en-%06d\"]}", i, i, i)).collect(Collectors.joining(",")) + "]}");
    }

    /** links.json with a link of the given level for each of the given chunk numbers. */
    private void links(String level, int... chunkNumbers) throws IOException {
        String existing = Files.isRegularFile(book.resolve("links.json")) ? Files.readString(book.resolve("links.json")) : "";
        String body = IntStream.of(chunkNumbers).mapToObj(i -> String.format("{\"chunk\":\"c%06d\",\"level\":\"%s\"}", i, level))
            .collect(Collectors.joining(","));
        List<String> all = existing.isEmpty() ? List.of(body) : List.of(existing.substring(existing.indexOf('[') + 1,
            existing.lastIndexOf(']')), body);
        write("links.json", "{\"bookId\":\"tiny\",\"links\":[" + String.join(",", all) + "]}");
    }

    private String status() {
        return StatusReport.format(book, "tiny");
    }

    /** The cells of a chapter's line, split at runs of two spaces; `name` is the first one. */
    private static List<String> line(String report, String name) {
        return report.lines().filter(l -> l.startsWith("  " + name + " ")).findFirst()
            .map(l -> List.of(l.strip().split(" {2,}")))
            .orElseThrow(() -> new AssertionError("no line for " + name + " in:\n" + report));
    }

    // columns: name, chunk, words, cues, sentence, phrase, word

    @Test
    void aMissingFolderIsSaid() {
        assertTrue(StatusReport.format(dataDir.resolve("nope"), "nope").contains("does not exist"));
    }

    @Test
    void aBookWithOnlySourceTextsCanRunTextprepAndNothingElse() throws IOException {
        write("ru.txt", "x");
        write("en.txt", "x");
        String report = status();
        assertTrue(report.contains("textprep  todo"), report);
        assertTrue(report.contains("segment   waits: ru.json, audio/*.mp3"), report);
        assertTrue(report.contains("chapmap   waits: ru.json, en.json"), report);
        assertTrue(report.contains("Per chapter: nothing yet, ru.json is missing."), report);
    }

    @Test
    void textprepWaitsForTheSourceTexts() throws IOException {
        write("ru.txt", "x");
        assertTrue(status().contains("textprep  waits: ru.txt and en.txt"), status());
    }

    @Test
    void anEpubTextSourceCountsLikeATextFile() throws IOException {
        write("ru.src.json", "{}");
        write("en.src.json", "{}");
        assertTrue(status().contains("textprep  todo"), status());
    }

    @Test
    void bookStepsAreDoneWhenTheirFilesAreThere() throws IOException {
        texts();
        segments();
        write("en_chapters.json", "{}");
        String report = status();
        assertTrue(report.contains("textprep  done"), report);
        assertTrue(report.contains("segment   done"), report);
        assertTrue(report.contains("chapmap   done"), report);
    }

    @Test
    void segmentAndChapmapCanRunOnceTheirInputsAreThere() throws IOException {
        texts();
        write("audio/a.MP3", "x");
        String report = status();
        assertTrue(report.contains("segment   todo"), report);
        assertTrue(report.contains("chapmap   todo"), report);
    }

    @Test
    void withoutAnAudioIndexTheBookIsOneRowWithoutAudioSteps() throws IOException {
        texts();
        chunks(4);
        List<String> row = line(status(), "book");
        assertEquals(List.of("book", "done", "waits: segment", "waits: segment", "todo", "waits: sentence", "waits: sentence"), row);
    }

    @Test
    void chunkingIsTodoPartOrDoneByTheParagraphsOfTheChapter() throws IOException {
        texts();
        segments();
        write("audio_index.json", Files.readString(book.resolve("audio_index.json"))
            .replace("\"endParagraph\":\"ru-000002\"", "\"endParagraph\":\"ru-000003\""));   // s002 now covers paragraphs 2 and 3
        chunks(2);                                       // chunks for paragraphs 1 and 2 only
        String report = status();
        assertEquals("done", line(report, "s001").get(1));
        assertEquals("1/2 paragraphs part", line(report, "s002").get(1));
        assertEquals("todo", line(report, "s003-s004").get(1));
    }

    @Test
    void chunkingWaitsForTheEnglishText() throws IOException {
        write("ru.json", "{\"lang\":\"ru\",\"paragraphs\":[" + ids("ru", 4) + "]}");
        segments();
        assertEquals("waits: en.json", line(status(), "s001-s004").get(1));
    }

    @Test
    void wordsAreTodoWhenTheAudioIsThereAndWaitForItOtherwise() throws IOException {
        texts();
        segments();
        write("audio/s002.mp3", "x");
        write("audio/s003.mp3", "x");
        write("words/s003.json", "[]");
        String report = status();
        assertEquals("waits: audio file", line(report, "s001").get(2));
        assertEquals("todo", line(report, "s002").get(2));
        assertEquals("done", line(report, "s003").get(2));
        assertEquals("waits: audio file", line(report, "s004").get(2));
    }

    @Test
    void cuesWaitForWordsAreTodoOnceTheyAreThereAndDoneWithTheFile() throws IOException {
        texts();
        segments();
        write("audio/s001.mp3", "x");
        write("audio/s002.mp3", "x");
        write("words/s002.json", "[]");
        write("words/s003.json", "[]");
        write("cues/s003.json", "{}");
        String report = status();
        assertEquals("waits: words", line(report, "s001").get(3));
        assertEquals("todo", line(report, "s002").get(3));
        assertEquals("done", line(report, "s003").get(3));
    }

    @Test
    void sentenceLinksWaitForChunksAreTodoPartOrDone() throws IOException {
        texts();
        segments();
        chunks(3);
        links("sentence", 1);
        String report = status();
        assertEquals("done", line(report, "s001").get(4));
        assertEquals("todo", line(report, "s002-s003").get(4));
        assertEquals("waits: chunk", line(report, "s004").get(4));
    }

    @Test
    void aChunkWithOnlyOneLanguageHasNothingToLink() throws IOException {
        texts();
        segments();
        write("chunks.json", "{\"bookId\":\"tiny\",\"chunks\":[{\"id\":\"c000001\",\"ru\":[\"ru-000001\"],\"en\":[]}]}");
        assertEquals("-", line(status(), "s001").get(4));
    }

    @Test
    void sentenceLinksAreAPartWhenSomeChunksOfTheChapterHaveThem() throws IOException {
        texts();
        write("audio_index.json", "{\"bookId\":\"tiny\",\"segments\":[{\"id\":\"s001\",\"title\":\"T\",\"audioFile\":\"a.mp3\","
            + "\"startParagraph\":\"ru-000001\",\"contentStartParagraph\":\"ru-000001\",\"endParagraph\":\"ru-000004\"}]}");
        chunks(4);
        links("sentence", 1, 2);
        assertEquals("2/4 chunks part", line(status(), "s001").get(4));
    }

    @Test
    void phraseAndWordLinksFollowTheLevelAbove() throws IOException {
        texts();
        segments();
        chunks(4);
        links("sentence", 1, 2, 3);
        links("phrase", 1, 2);
        links("word", 1);
        String report = status();
        assertEquals(List.of("s001", "done", "waits: audio file", "waits: words", "done", "started", "started"), line(report, "s001"));
        assertEquals(List.of("s002", "done", "waits: audio file", "waits: words", "done", "started", "todo"), line(report, "s002"));
        assertEquals(List.of("s003", "done", "waits: audio file", "waits: words", "done", "todo", "waits: phrase"), line(report, "s003"));
        assertEquals(List.of("s004", "done", "waits: audio file", "waits: words", "todo", "waits: sentence", "waits: sentence"), line(report, "s004"));
    }

    @Test
    void neighbouringChaptersThatSayTheSameAreOneLine() throws IOException {
        texts();
        segments();
        chunks(4);
        String report = status();
        assertTrue(report.lines().anyMatch(l -> l.startsWith("  s001-s004 ")), report);
        assertEquals(1, report.lines().filter(l -> l.matches("  s\\d{3}.*")).count(), report);
    }

    @Test
    void whatCanBeRunNowIsListedPerStepWithItsCommand() throws IOException {
        texts();
        segments();
        write("audio/s001.mp3", "x");
        chunks(1);
        String report = status();
        assertTrue(report.contains("Can be run now"), report);
        assertTrue(report.contains("chunk (chunk --chapter N): s002-s004"), report);
        assertTrue(report.contains("words (transcribe): s001"), report);
        assertTrue(report.contains("sentence (link): s001"), report);
    }

    @Test
    void nothingToRunIsSaid() throws IOException {
        texts();
        write("audio_index.json", "{\"bookId\":\"tiny\",\"segments\":[]}");
        write("ru.json", "{\"lang\":\"ru\",\"paragraphs\":[]}");
        assertTrue(status().contains("nothing"), status());
    }

    @Test
    void aFileThatIsNotJsonIsReportedAndTheRestStillWorks() throws IOException {
        texts();
        segments();
        write("chunks.json", "{ not json");
        String report = status();
        assertTrue(report.contains("Check:"), report);
        assertTrue(report.contains("chunks.json: cannot be read as JSON"), report);
        assertEquals("todo", line(report, "s001-s004").get(1));
    }

    @Test
    void aSegmentWhoseParagraphsAreNotInRuJsonIsReported() throws IOException {
        texts();
        write("audio_index.json", "{\"bookId\":\"tiny\",\"segments\":[{\"id\":\"s009\",\"title\":\"T\",\"audioFile\":\"a.mp3\","
            + "\"startParagraph\":\"ru-000099\",\"contentStartParagraph\":\"ru-000099\",\"endParagraph\":\"ru-000099\"}]}");
        assertTrue(status().contains("s009: its paragraphs are not in ru.json in order"), status());
    }

    @Test
    void theStatusChangesNoFile() throws IOException {
        texts();
        segments();
        chunks(2);
        links("sentence", 1);
        List<String> before = listing();
        status();
        assertEquals(before, listing());
    }

    private List<String> listing() throws IOException {
        try (Stream<Path> files = Files.walk(book)) {
            return files.map(f -> f + ":" + f.toFile().length() + ":" + f.toFile().lastModified()).sorted().toList();
        }
    }

    @Test
    void theStatusFlagOfTheCommandPrintsTheStatusAndExitsWithZero() throws IOException {
        texts();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = Main.run(new String[] {dataDir.toString(), "tiny", "--status"}, new PrintStream(out), new PrintStream(out));
        assertEquals(0, code);
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("Book steps"), out.toString());
    }

    @Test
    void anUnknownThirdArgumentIsWrongUsage() {
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(new String[] {dataDir.toString(), "tiny", "--statuss"}, new PrintStream(new ByteArrayOutputStream()), new PrintStream(err));
        assertEquals(2, code);
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("--status"), err.toString());
    }
}
