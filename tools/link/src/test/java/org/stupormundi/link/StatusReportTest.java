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

    private static String lineStartingWith(String text, String prefix) {
        return text.lines().filter(l -> l.startsWith(prefix)).findFirst().orElseThrow();
    }
}
