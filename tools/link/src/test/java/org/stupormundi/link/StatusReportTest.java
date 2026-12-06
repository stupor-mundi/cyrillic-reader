package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StatusReportTest {

    private static final String RU_TEXT = "Отец мой, Андрей Петрович, в молодости своей служил при графе Минихе.";
    private static final String EN_TEXT = "My father, Andrey Petrovitch, who served in his youth under Count Münich, had retired.";

    private static Inputs.RuBook ru(int n) {
        List<Inputs.RuParagraph> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(new Inputs.RuParagraph("ru-" + i, RU_TEXT));
        }
        return new Inputs.RuBook(list);
    }

    private static Inputs.EnBook en(int n) {
        List<Inputs.EnParagraph> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(new Inputs.EnParagraph("en-" + i, EN_TEXT));
        }
        return new Inputs.EnBook(list);
    }

    private static Inputs.ChunkEntry chunk(String id, List<String> ru, List<String> en) {
        return new Inputs.ChunkEntry(id, ru, en);
    }

    private static Link link(String chunk, String level, double score) {
        return new Link(chunk, level, score, "high", 1.1,
                List.of(new Link.Range("ru-1", 0, 10)), List.of(new Link.Range("en-1", 0, 13)));
    }

    /** Segments s1 = ru-1..ru-2 (chunks c1, c2), s2 = ru-3..ru-4 (chunks c3, c4). */
    private static final Inputs.AudioIndex INDEX = new Inputs.AudioIndex(List.of(
            new Inputs.SegmentEntry("s1", "ru-1", "ru-2"),
            new Inputs.SegmentEntry("s2", "ru-3", "ru-4")));

    private static Inputs.ChunksFile chunks() {
        return new Inputs.ChunksFile(List.of(
                chunk("c1", List.of("ru-1"), List.of("en-1")),
                chunk("c2", List.of("ru-2"), List.of("en-2")),
                chunk("c3", List.of("ru-3"), List.of("en-3")),
                chunk("c4", List.of("ru-4"), List.of())));
    }

    @Test
    void countsWhatIsDonePerSegmentAndLevel() {
        LinksFile links = new LinksFile("b", List.of(
                link("c1", "sentence", 0.9), link("c1", "phrase", 0.8),
                link("c2", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(4), en(3), chunks(), INDEX, Set.of("s1"), links);

        String s1 = lineStartingWith(text, "s1");
        assertTrue(s1.contains("yes"), s1);
        assertTrue(s1.contains("2/2"), s1);          // sentence level: both chunks
        assertTrue(s1.contains("1/2"), s1);          // phrase level: c1 done, c2 has a long enough sentence link
        String s2 = lineStartingWith(text, "s2");
        assertTrue(s2.contains("no"), s2);
        assertTrue(s2.contains("0/1"), s2);          // c3 could be linked, c4 has no English
        assertTrue(lineStartingWith(text, "all").contains("2/3"), text);
    }

    @Test
    void sayingWhatIsStillToRunPerLevel() {
        LinksFile links = new LinksFile("b", List.of(
                link("c1", "sentence", 0.9), link("c1", "phrase", 0.8),
                link("c2", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(4), en(3), chunks(), INDEX, Set.of("s1"), links);

        // s1: sentences done, phrases partly done (c2 missing), words not run although c1's phrase is long enough? no:
        // the phrase link of c1 is 11 and 14 words long, so words can be run for it.
        assertTrue(text.contains("sentence  to run: s2"), text);
        assertTrue(text.contains("phrase    partly done: s1; waits for sentence: s2"), text);
        assertTrue(text.contains("word      to run: s1; waits for phrase: s2"), text);
    }

    @Test
    void aLevelWithNothingLeftSaysNothing() {
        Inputs.ChunksFile one = new Inputs.ChunksFile(List.of(chunk("c1", List.of("ru-1"), List.of("en-1"))));
        Inputs.AudioIndex index = new Inputs.AudioIndex(List.of(new Inputs.SegmentEntry("s1", "ru-1", "ru-1")));
        LinksFile links = new LinksFile("b", List.of(link("c1", "sentence", 0.9), link("c1", "phrase", 0.9),
                link("c1", "word", 0.9)));
        String text = StatusReport.format("b", ru(1), en(1), one, index, Set.of("s1"), links);

        assertTrue(text.contains("sentence  nothing"), text);
        assertTrue(text.contains("phrase    nothing"), text);
        assertTrue(text.contains("word      nothing"), text);
        assertTrue(lineStartingWith(text, "s1").contains("1/1 done"), text);
    }

    @Test
    void warnsAboutChunksWithoutLinksOnlyWhereTheLevelHasBeenRun() {
        LinksFile links = new LinksFile("b", List.of(link("c1", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(4), en(3), chunks(), INDEX, Set.of(), links);

        assertTrue(text.contains("s1: no sentence links although the chunk has both texts: c2"), text);
        assertTrue(!text.contains("s2: no sentence links"), text);
    }

    @Test
    void findsDuplicatesGapsAndOutOfOrderParagraphs() {
        Inputs.ChunksFile broken = new Inputs.ChunksFile(List.of(
                chunk("c1", List.of("ru-1"), List.of("en-2")),
                chunk("c2", List.of("ru-3"), List.of("en-1")),
                chunk("c3", List.of("ru-3"), List.of("en-2"))));
        String text = String.join("\n", StatusReport.checkParagraphs(broken, ru(4), en(3)));

        assertTrue(text.contains("ru-3 (c2, c3)"), text);
        assertTrue(text.contains("en-2 (c1, c3)"), text);
        assertTrue(text.contains("c2:en-1"), text);
        assertTrue(text.contains("ru-2"), text);
    }

    @Test
    void cleanBookHasNoWarnings() {
        Inputs.ChunksFile ok = new Inputs.ChunksFile(List.of(
                chunk("c1", List.of("ru-1", "ru-2"), List.of("en-1")),
                chunk("c2", List.of("ru-3"), List.of("en-2", "en-3"))));
        assertEquals(List.of(), StatusReport.checkParagraphs(ok, ru(5), en(3)));
    }

    // ---- the table rows and the "still to run" lines

    private static StatusReport.ChunkState state(boolean sentence, int phraseUnits, boolean phrase, int wordUnits, boolean word) {
        return new StatusReport.ChunkState("c", true, sentence, phraseUnits, phrase, wordUnits, word);
    }

    @Test
    void aRowCountsOnlyChunksThatCouldHaveTheLevel() {
        StatusReport.Row row = StatusReport.row("s1", "yes", List.of(
                state(true, 1, true, 1, true),
                state(true, 0, true, 0, true),     // nothing long enough: a stray phrase / word link is not counted
                state(true, 0, false, 0, false)));
        assertEquals("3/3 done", row.cells().get(0).text());
        assertEquals("1/1 done", row.cells().get(1).text());
        assertEquals("1/1 done", row.cells().get(2).text());
        assertEquals(3, row.chunks());
    }

    @Test
    void aLevelIsPartTodoOrWaitingDependingOnTheLevelAbove() {
        StatusReport.Row part = StatusReport.row("s1", "", List.of(state(true, 1, true, 0, false), state(true, 1, false, 0, false)));
        assertEquals("1/2 part", part.cells().get(1).text());
        StatusReport.Row todo = StatusReport.row("s1", "", List.of(state(true, 1, false, 0, false)));
        assertEquals("0/1 todo", todo.cells().get(1).text());
        assertEquals("waits", todo.cells().get(2).text());        // no phrase links yet, so no words to look into
        StatusReport.Row none = StatusReport.row("s1", "", List.of(state(true, 0, false, 0, false)));
        assertEquals("-", none.cells().get(1).text());
    }

    private static StatusReport.Row rowOf(String name, StatusReport.State sentence) {
        StatusReport.Cell none = new StatusReport.Cell(StatusReport.State.NONE, 0, 0);
        return new StatusReport.Row(name, "", 1, List.of(new StatusReport.Cell(sentence, 0, 1), none, none));
    }

    @Test
    void neighbouringSegmentsAreWrittenAsARangeFromThreeOn() {
        StatusReport.State todo = StatusReport.State.TODO;
        StatusReport.State done = StatusReport.State.DONE;
        List<StatusReport.Row> rows = List.of(rowOf("s1", todo), rowOf("s2", todo), rowOf("s3", done),
                rowOf("s4", todo), rowOf("s5", todo), rowOf("s6", todo), rowOf("s7", done), rowOf("s8", todo));
        String text = StatusReport.todo(rows);
        assertTrue(text.contains("  sentence  to run: s1, s2, s4-s6, s8\n"), text);
        assertTrue(text.contains("  phrase    nothing\n"), text);
        assertTrue(text.contains("  word      nothing\n"), text);
    }

    @Test
    void twoSegmentsInARowAreListedNotMadeIntoARange() {
        List<StatusReport.Row> rows = List.of(rowOf("s1", StatusReport.State.TODO), rowOf("s2", StatusReport.State.TODO));
        assertTrue(StatusReport.todo(rows).contains("to run: s1, s2\n"));
        List<StatusReport.Row> apart = List.of(rowOf("s1", StatusReport.State.TODO), rowOf("s2", StatusReport.State.DONE),
                rowOf("s3", StatusReport.State.TODO));
        assertTrue(StatusReport.todo(apart).contains("to run: s1, s3\n"));
    }

    // ---- warnings

    private static Inputs.AudioIndex oneSegment(int lastRu) {
        return new Inputs.AudioIndex(List.of(new Inputs.SegmentEntry("s1", "ru-1", "ru-" + lastRu)));
    }

    private static Inputs.ChunksFile threeChunks() {
        return new Inputs.ChunksFile(List.of(
                chunk("c1", List.of("ru-1"), List.of("en-1")),
                chunk("c2", List.of("ru-2"), List.of("en-2")),
                chunk("c3", List.of("ru-3"), List.of("en-3"))));
    }

    @Test
    void warnsAboutPhraseAndWordLinksThatAreMissingWhereTheLevelHasBeenRun() {
        LinksFile links = new LinksFile("b", List.of(
                link("c1", "sentence", 0.9), link("c1", "phrase", 0.9), link("c1", "word", 0.9),
                link("c2", "sentence", 0.9), link("c2", "phrase", 0.9),
                link("c3", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(3), en(3), threeChunks(), oneSegment(3), Set.of("s1"), links);

        assertTrue(text.contains("  s1: no phrase links although there are long enough sentence links: c3\n"), text);
        assertTrue(text.contains("  s1: no word links although there are phrase links to look into: c2\n"), text);
        assertTrue(!text.contains("no sentence links"), text);
        assertTrue(!text.contains("No problems found"), text);
    }

    @Test
    void doesNotWarnAboutALevelThatHasNotBeenRunInTheSegment() {
        LinksFile links = new LinksFile("b", List.of(
                link("c1", "sentence", 0.9), link("c2", "sentence", 0.9), link("c3", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(3), en(3), threeChunks(), oneSegment(3), Set.of("s1"), links);

        assertTrue(!text.contains("no phrase links"), text);
        assertTrue(!text.contains("no word links"), text);
        assertTrue(text.contains("No problems found."), text);
    }

    @Test
    void withoutAnAudioIndexTheWholeBookIsOneRow() {
        LinksFile links = new LinksFile("b", List.of(link("c1", "sentence", 0.9)));
        String text = StatusReport.format("b", ru(4), en(3), chunks(), null, Set.of(), links);

        assertTrue(text.startsWith("Book b: 4 chunks, 3 with Russian and English text\n"), text);
        assertTrue(lineStartingWith(text, "all").contains("1/3"), text);
        assertTrue(text.contains("sentence  partly done: book\n"), text);
        assertTrue(text.contains("  book: no sentence links although the chunk has both texts: c2, c3\n"), text);
    }

    private static List<String> unknownRussian(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            ids.add("ru-x" + i);
        }
        return ids;
    }

    @Test
    void aWarningListsAtMostEightChunksAndSaysHowManyThereWere() {
        List<String> eight = StatusReport.checkParagraphs(
                new Inputs.ChunksFile(List.of(chunk("c1", unknownRussian(8), List.of()))), ru(1), en(1));
        assertEquals(1, eight.size());
        assertTrue(eight.get(0).endsWith("c1:ru-x7, c1:ru-x8"), eight.get(0));
        assertTrue(!eight.get(0).contains("in all"), eight.get(0));

        List<String> nine = StatusReport.checkParagraphs(
                new Inputs.ChunksFile(List.of(chunk("c1", unknownRussian(9), List.of()))), ru(1), en(1));
        assertEquals(1, nine.size());
        assertTrue(nine.get(0).endsWith("c1:ru-x8 ... (9 in all)"), nine.get(0));
        assertTrue(!nine.get(0).contains("ru-x9"), nine.get(0));
    }

    @Test
    void aSingleUnknownParagraphIsReportedWithItsChunk() {
        List<String> warnings = StatusReport.checkParagraphs(
                new Inputs.ChunksFile(List.of(chunk("c1", List.of("ru-1", "ru-x"), List.of("en-1")))), ru(2), en(1));
        assertEquals(List.of("paragraph ids in chunks.json that are not in ru.json / en.json: c1:ru-x"), warnings);
    }

    private static String lineStartingWith(String text, String prefix) {
        return text.lines().filter(l -> l.startsWith(prefix)).findFirst().orElseThrow();
    }
}
