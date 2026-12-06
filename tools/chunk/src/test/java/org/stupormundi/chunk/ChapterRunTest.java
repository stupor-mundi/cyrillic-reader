package org.stupormundi.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.stupormundi.chunk.TestData.chunk;
import static org.stupormundi.chunk.TestData.enId;
import static org.stupormundi.chunk.TestData.response;
import static org.stupormundi.chunk.TestData.ruId;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Chunking one chapter of a book: chapter selection, the ranged aligner run, and the merge. */
class ChapterRunTest {

    /** Three chapters: ru 1..10, 11..20, 21..30; English starts at 1, 13 and 25 of 40. */
    private static JsonNode chaptersFile(String second) throws Exception {
        return Json.MAPPER.readTree("""
                { "bookId": "b", "chapters": [
                  { "ruStart": "ru-000001", "enStart": "en-000001" },
                  { "ruStart": "ru-000011", "enStart": %s },
                  { "ruStart": "ru-000021", "enStart": "en-000025" } ] }
                """.formatted(second));
    }

    private static JsonNode chaptersFile() throws Exception {
        return chaptersFile("\"en-000013\"");
    }

    @Test
    void parsesChapterNumbers() {
        assertEquals(3, ChapterSelection.parseChapterNumber("3"));
        assertEquals(12, ChapterSelection.parseChapterNumber("s012"));
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.parseChapterNumber("0"));
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.parseChapterNumber("x"));
    }

    @Test
    void aMiddleChapterRunsFromItsStartToTheNextChaptersStart() throws Exception {
        ChunkRange r = ChapterSelection.select(2, TestData.ruBook(30), TestData.enBook(100), chaptersFile(), List.of());

        assertEquals(10, r.ruFrom());   // index of ru-000011
        assertEquals(19, r.ruTo());     // the paragraph before ru-000021
        assertEquals(12, r.enFrom());   // index of en-000013
        assertEquals(24 + ChunkSettings.EN_CHAPTER_END_MARGIN, r.enLimit());
        assertEquals(11, r.firstChunkNumber());
    }

    @Test
    void theFirstChapterAlsoTakesWhatComesBeforeItAndTheLastOneTakesTheRest() throws Exception {
        RuBook ru = TestData.ruBook(30);
        JsonNode file = Json.MAPPER.readTree("""
                { "chapters": [
                  { "ruStart": "ru-000004", "enStart": "en-000002" },
                  { "ruStart": "ru-000021", "enStart": "en-000025" } ] }
                """);

        ChunkRange first = ChapterSelection.select(1, ru, TestData.enBook(40), file, List.of());
        assertEquals(0, first.ruFrom());
        assertEquals(19, first.ruTo());

        ChunkRange last = ChapterSelection.select(2, ru, TestData.enBook(40), file, List.of());
        assertEquals(20, last.ruFrom());
        assertEquals(29, last.ruTo());
        assertEquals(40, last.enLimit());
    }

    @Test
    void englishEndsAtTheNextChapterThatWasFound() throws Exception {
        ChunkRange r = ChapterSelection.select(1, TestData.ruBook(30), TestData.enBook(100),
                chaptersFile("null"), List.of());

        assertEquals(24 + ChunkSettings.EN_CHAPTER_END_MARGIN, r.enLimit());
    }

    @Test
    void aChapterWithoutEnglishOrOutOfRangeIsRejected() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.select(
                2, TestData.ruBook(30), TestData.enBook(40), chaptersFile("null"), List.of()));
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.select(
                4, TestData.ruBook(30), TestData.enBook(40), chaptersFile(), List.of()));
    }

    @Test
    void englishUsedByOtherChaptersIsExcluded() throws Exception {
        List<Chunk> existing = List.of(
                chunk("c000001", List.of(ruId(1)), List.of(enId(1), enId(2))),
                chunk("c000011", List.of(ruId(11)), List.of(enId(13))),      // inside chapter 2: replaced
                chunk("c000021", List.of(ruId(21)), List.of(enId(25))));

        ChunkRange r = ChapterSelection.select(
                2, TestData.ruBook(30), TestData.enBook(40), chaptersFile(), existing);

        assertEquals(Set.of(enId(1), enId(2), enId(25)), r.enExcluded());
    }

    /** Replies with one queued answer and records the prompt. */
    private static final class FakeLlm implements LlmClient {
        final Deque<String> replies = new ArrayDeque<>();
        final java.util.ArrayList<String> prompts = new java.util.ArrayList<>();

        @Override
        public String complete(String prompt) {
            prompts.add(prompt);
            return replies.poll();
        }
    }

    @Test
    void aRangedRunOnlyOffersTheChaptersParagraphsAndNumbersFromItsFirstParagraph() throws Exception {
        RuBook ru = TestData.ruBook(30);
        EnBook en = TestData.enBook(100);
        ChunkRange range = ChapterSelection.select(2, ru, en, chaptersFile(),
                List.of(chunk("c000001", List.of(ruId(1)), List.of(enId(12), enId(13)))));
        FakeLlm llm = new FakeLlm();
        llm.replies.add(Json.MAPPER.writeValueAsString(response(ruId(20), enId(24),
                chunk("c000011", List.of(ruId(11), ruId(12)), List.of(enId(14))),
                chunk("c000012", List.of(ruId(13), ruId(14), ruId(15), ruId(16), ruId(17), ruId(18), ruId(19),
                        ruId(20)), List.of(enId(24))))));

        List<Chunk> chunks = new ChunkAligner(llm).align(ru, en, range);

        assertEquals(1, llm.prompts.size());
        String prompt = llm.prompts.get(0);
        assertTrue(prompt.contains("Starting chunk ID:\nc000011\n"));
        assertTrue(prompt.contains("ru-000011: "));
        assertTrue(prompt.contains("ru-000020: "));
        assertFalse(prompt.contains("ru-000021: "));
        // English: the used paragraphs 12 and 13 are hidden, and nothing beyond the margin appears.
        assertFalse(prompt.contains("en-000013: "));
        assertTrue(prompt.contains("en-000014: "));
        assertTrue(prompt.contains("en-000044: "));
        assertFalse(prompt.contains("en-000045: "));
        assertEquals(List.of("c000011", "c000012"), chunks.stream().map(c -> c.id).toList());
    }

    @Test
    void mergingReplacesTheChaptersChunksAndKeepsTheOthersInOrder() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        List<Chunk> existing = List.of(
                chunk("c000001", List.of(ruId(1), ruId(2)), List.of(enId(1))),
                chunk("c000011", List.of(ruId(11)), List.of(enId(13))),
                chunk("c000012", List.of(ruId(12), ruId(13)), List.of()),
                chunk("c000021", List.of(ruId(21)), List.of(enId(25))));
        List<Chunk> added = List.of(
                chunk("c000011", List.of(ruId(11), ruId(12), ruId(13)), List.of(enId(13))),
                chunk("c000014", List.of(ruId(14), ruId(15), ruId(16), ruId(17), ruId(18), ruId(19)),
                        List.of(enId(14))));

        List<Chunk> merged = ChunkMerge.merge(existing, added, ru, range);

        assertEquals(List.of("c000001", "c000011", "c000014", "c000021"), merged.stream().map(c -> c.id).toList());
    }

    @Test
    void chapterOneIsAValidChapterNumber() {
        assertEquals(1, ChapterSelection.parseChapterNumber("1"));
        assertEquals(1, ChapterSelection.parseChapterNumber("s001"));
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.parseChapterNumber("-1"));
        assertThrows(IllegalArgumentException.class, () -> ChapterSelection.parseChapterNumber("s"));
    }

    @Test
    void aChapterWhoseEnglishRangeIsEmptyIsRejectedButOneParagraphIsEnough() throws Exception {
        // Chapter 2 starts in English where chapter 1 starts: chapter 1 has no English at all.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ChapterSelection.select(
                1, TestData.ruBook(30), TestData.enBook(40), chaptersFile("\"en-000001\""), List.of()));
        assertEquals("Chapter 1 has an empty English range.", e.getMessage());

        ChunkRange oneParagraph = ChapterSelection.select(
                1, TestData.ruBook(30), TestData.enBook(40), chaptersFile("\"en-000002\""), List.of());
        assertEquals(0, oneParagraph.enFrom());
        assertEquals(1 + ChunkSettings.EN_CHAPTER_END_MARGIN, oneParagraph.enLimit());
    }

    @Test
    void aNextChapterThatIsNotInTheBookIsReportedByItsOwnNumber() throws Exception {
        JsonNode badRussianStart = Json.MAPPER.readTree("""
                { "chapters": [
                  { "ruStart": "ru-000001", "enStart": "en-000001" },
                  { "ruStart": "ru-000011", "enStart": "en-000013" },
                  { "ruStart": "ru-999999", "enStart": "en-000025" } ] }
                """);
        assertEquals("Chapter 3: ruStart 'ru-999999' is not a paragraph of the book.",
                assertThrows(IllegalArgumentException.class, () -> ChapterSelection.select(
                        2, TestData.ruBook(30), TestData.enBook(40), badRussianStart, List.of())).getMessage());

        // Chapter 2 has no English start, so chapter 1 ends where chapter 3 starts, and that is not a paragraph.
        JsonNode badEnglishStart = Json.MAPPER.readTree("""
                { "chapters": [
                  { "ruStart": "ru-000001", "enStart": "en-000001" },
                  { "ruStart": "ru-000011", "enStart": null },
                  { "ruStart": "ru-000021", "enStart": "en-999999" } ] }
                """);
        assertEquals("Chapter 3: enStart 'en-999999' is not a paragraph of the book.",
                assertThrows(IllegalArgumentException.class, () -> ChapterSelection.select(
                        1, TestData.ruBook(30), TestData.enBook(40), badEnglishStart, List.of())).getMessage());
    }

    @Test
    void aChunkIsInTheRangeWhenItsFirstRussianParagraphIs() {
        Map<String, Integer> ruIndex = new HashMap<>();
        for (int n = 1; n <= 30; n++) {
            ruIndex.put(ruId(n), n - 1);
        }
        // The range is ru-000011 .. ru-000020 (indexes 10..19).
        assertTrue(ChapterSelection.inRange(chunk("c", List.of(ruId(11)), List.of()), ruIndex, 10, 19));
        assertTrue(ChapterSelection.inRange(chunk("c", List.of(ruId(20)), List.of()), ruIndex, 10, 19));
        assertFalse(ChapterSelection.inRange(chunk("c", List.of(ruId(10)), List.of()), ruIndex, 10, 19));
        assertFalse(ChapterSelection.inRange(chunk("c", List.of(ruId(21)), List.of()), ruIndex, 10, 19));
        // Only the first paragraph counts.
        assertFalse(ChapterSelection.inRange(chunk("c", List.of(ruId(10), ruId(11)), List.of()), ruIndex, 10, 19));
        // Unknown paragraph, and chunks without Russian, are never in.
        assertFalse(ChapterSelection.inRange(chunk("c", List.of("ru-999999"), List.of()), ruIndex, 10, 19));
        assertFalse(ChapterSelection.inRange(chunk("c", List.of(), List.of()), ruIndex, 0, 29));
        assertFalse(ChapterSelection.inRange(chunk("c", null, List.of()), ruIndex, 0, 29));
    }

    @Test
    void englishOfChunksAtTheEdgesOfTheChapterIsNotExcludedButJustOutsideIs() throws Exception {
        List<Chunk> existing = List.of(
                chunk("c000010", List.of(ruId(10)), List.of(enId(5))),       // just before: excluded
                chunk("c000011", List.of(ruId(11)), List.of(enId(13))),      // first of the chapter
                chunk("c000020", List.of(ruId(20)), List.of(enId(20))),      // last of the chapter
                chunk("c000021", List.of(ruId(21)), List.of(enId(25))));     // just after: excluded

        ChunkRange r = ChapterSelection.select(
                2, TestData.ruBook(30), TestData.enBook(40), chaptersFile(), existing);

        assertEquals(Set.of(enId(5), enId(25)), r.enExcluded());
    }

    @Test
    void mergingReplacesChunksThatStartAtEitherEdgeOfTheRange() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        Chunk atStart = chunk("c000011", List.of(ruId(11)), List.of());
        Chunk atEnd = chunk("c000020", List.of(ruId(20)), List.of());
        Chunk replacementStart = chunk("c000011", List.of(ruId(11), ruId(12)), List.of());
        Chunk replacementEnd = chunk("c000020", List.of(ruId(20)), List.of(enId(30)));

        List<Chunk> merged = ChunkMerge.merge(List.of(atStart, atEnd), List.of(replacementStart, replacementEnd), ru, range);

        assertEquals(List.of(replacementStart, replacementEnd), merged);
    }

    @Test
    void mergingKeepsChunksWithoutRussianBesideTheChunkBeforeThem() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        Chunk first = chunk("c000001", List.of(ruId(1)), List.of());
        Chunk emptyRu = chunk("c000900", List.of(), List.of(enId(2)));
        Chunk nullRu = chunk("c000901", null, List.of(enId(3)));
        Chunk after = chunk("c000021", List.of(ruId(21)), List.of());
        Chunk emptyAfter = chunk("c000902", List.of(), List.of(enId(30)));
        Chunk added = chunk("c000011", List.of(ruId(11)), List.of());

        List<Chunk> merged = ChunkMerge.merge(List.of(first, emptyRu, nullRu, after, emptyAfter), List.of(added), ru, range);

        assertEquals(List.of(first, emptyRu, nullRu, added, after, emptyAfter), merged);
    }

    @Test
    void mergingRefusesADuplicateChunkId() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        List<Chunk> existing = List.of(chunk("c000011", List.of(ruId(21)), List.of()));
        List<Chunk> added = List.of(chunk("c000011", List.of(ruId(11)), List.of()));

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ChunkMerge.merge(existing, added, ru, range));
        assertEquals("Duplicate chunk id after merge: c000011", e.getMessage());
    }

    @Test
    void mergingIntoNothingJustReturnsTheNewChunks() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        List<Chunk> added = List.of(chunk("c000011", List.of(ruId(11)), List.of()));

        assertEquals(added, ChunkMerge.merge(List.of(), added, ru, range));
    }

    @Test
    void mergingRefusesADuplicateRussianParagraph() {
        RuBook ru = TestData.ruBook(30);
        ChunkRange range = new ChunkRange(10, 19, 12, 40, 11, Set.of());
        List<Chunk> existing = List.of(chunk("c000021", List.of(ruId(21)), List.of()));
        List<Chunk> added = List.of(chunk("c000011", List.of(ruId(11), ruId(21)), List.of()));

        assertThrows(IllegalStateException.class, () -> ChunkMerge.merge(existing, added, ru, range));
    }
}
