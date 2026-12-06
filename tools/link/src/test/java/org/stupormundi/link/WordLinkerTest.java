package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WordLinkerTest {

    private static final String RU_TEXT = "Отец мой, Андрей Петрович, в молодости своей служил при графе Минихе.";
    private static final String EN_TEXT = "My father, Andrey Petrovitch, who served in his youth under Count Münich, had retired.";

    private static final Map<String, Inputs.RuParagraph> RU = Map.of("ru-1", new Inputs.RuParagraph("ru-1", RU_TEXT));
    private static final Map<String, Inputs.EnParagraph> EN = Map.of("en-1", new Inputs.EnParagraph("en-1", EN_TEXT));

    // "в молодости своей служил при графе": Russian words 5..10 (indices 4..9); "who served in his youth under Count": English 5..11 (indices 4..10).
    private static Link phrase(double score, int ruFrom, int ruTo, int enFrom, int enTo) {
        return new Link("c1", "phrase", score, "high", 1.1,
                List.of(new Link.Range("ru-1", ruFrom, ruTo)), List.of(new Link.Range("en-1", enFrom, enTo)));
    }

    private static final String ANSWER = "{\"phrases\":[{\"phrase\":1,\"words\":["
            + "[4,4,2,2,\"служил\",\"served\",\"high\"],[2,2,5,5,\"молодости\",\"youth\",\"high\"]]}]}";

    @Test
    void onlyConfidentLongEnoughPhraseLinksBecomeUnits() {
        WordLinker linker = new WordLinker(null, RU, EN);
        List<PhraseUnit> units = linker.units(List.of(
                phrase(0.8, 4, 9, 4, 10),   // ok
                phrase(0.5, 4, 9, 4, 10),   // score too low
                phrase(0.8, 4, 5, 4, 10),   // 2 Russian words
                phrase(0.8, 4, 9, 4, 5),    // 2 English words
                new Link("c1", "sentence", 0.9, "high", 1.0,
                        List.of(new Link.Range("ru-1", 0, 10)), List.of(new Link.Range("en-1", 0, 13)))));
        assertEquals(1, units.size());
        assertEquals(6, units.get(0).ru().size());
        assertEquals("в", units.get(0).ru().get(0).text());
        assertEquals(7, units.get(0).en().size());
    }

    @Test
    void aPhraseLinkIsWorthLookingIntoFromScoreSixTenthsAndThreeWordsOnBothSides() {
        WordLinker linker = new WordLinker(null, RU, EN);
        Link parent = phrase(0.8, 4, 9, 4, 10);
        assertTrue(linker.eligible(phrase(0.6, 4, 9, 4, 10), 3, 3));
        assertTrue(!linker.eligible(phrase(0.5999, 4, 9, 4, 10), 3, 3));
        assertTrue(linker.eligible(parent, 3, 3));
        assertTrue(!linker.eligible(parent, 2, 3));
        assertTrue(!linker.eligible(parent, 3, 2));
        assertEquals("word", linker.level());
        assertEquals("phrase", linker.parentLevel());
        assertEquals(120, linker.maxBatchRuWords());
    }

    @Test
    void linksAChunkWithOneModelCall() throws Exception {
        List<String> prompts = new ArrayList<>();
        WordLinker linker = new WordLinker(prompt -> {
            prompts.add(prompt);
            return ANSWER;
        }, RU, EN);
        LevelLinker.Result r = linker.link("c1", List.of(phrase(0.8, 4, 9, 4, 10)));
        assertEquals(1, prompts.size());
        assertTrue(prompts.get(0).contains("PHRASE 1\nR: 1:в 2:молодости 3:своей"));
        assertTrue(prompts.get(0).contains("E: 1:who 2:served"));
        assertEquals(2, r.links().size());
        assertEquals("word", r.links().get(0).level());
        assertEquals(0, r.failedBatches());
    }

    @Test
    void aChunkWithNothingToLookIntoMakesNoCall() throws Exception {
        WordLinker linker = new WordLinker(prompt -> {
            throw new AssertionError("no call expected");
        }, RU, EN);
        LevelLinker.Result r = linker.link("c1", List.of(phrase(0.4, 4, 9, 4, 10)));
        assertEquals(0, r.batches());
    }

    @Test
    void retriesAnUnusableAnswerAndThenGivesUp() throws Exception {
        int[] calls = {0};
        WordLinker linker = new WordLinker(prompt -> calls[0]++ == 0 ? "not json" : ANSWER, RU, EN);
        assertEquals(2, linker.link("c1", List.of(phrase(0.8, 4, 9, 4, 10))).links().size());

        int[] bad = {0};
        WordLinker hopeless = new WordLinker(prompt -> {
            bad[0]++;
            return "{\"nothing\":true}";
        }, RU, EN);
        LevelLinker.Result r = hopeless.link("c1", List.of(phrase(0.8, 4, 9, 4, 10)));
        assertEquals(4, bad[0]);
        assertEquals(1, r.failedBatches());
    }

    @Test
    void batchesHoldAboutAHundredAndTwentyRussianWords() {
        WordLinker linker = new WordLinker(null, RU, EN);
        PhraseUnit unit = linker.units(List.of(phrase(0.8, 4, 9, 4, 10))).get(0);
        List<PhraseUnit> units = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            units.add(unit); // 6 Russian words each
        }
        assertEquals(List.of(20, 20, 10), linker.batchesOf(units).stream().map(List::size).toList());
    }

    @Test
    void wordRunsReplaceOnlyWordLinks(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("links.json");
        List<String> order = List.of("c1");
        Link sentence = new Link("c1", "sentence", 0.9, "high", 1.0,
                List.of(new Link.Range("ru-1", 0, 10)), List.of(new Link.Range("en-1", 0, 13)));
        LinksFile.merge(path, "sentence", "book", order, Set.of("c1"), List.of(sentence));
        LinksFile.merge(path, "phrase", "book", order, Set.of("c1"), List.of(phrase(0.8, 4, 9, 4, 10)));
        Link word = new Link("c1", "word", 0.8, "high", 1.0,
                List.of(new Link.Range("ru-1", 7, 7)), List.of(new Link.Range("en-1", 5, 5)));
        LinksFile.merge(path, "word", "book", order, Set.of("c1"), List.of(word));
        LinksFile.merge(path, "word", "book", order, Set.of("c1"), List.of(word));
        LinksFile read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals(List.of("sentence", "phrase", "word"), read.links().stream().map(Link::level).toList());

        // A phrase re-run drops the (stale) word links.
        LinksFile.merge(path, "phrase", "book", order, Set.of("c1"), List.of(phrase(0.8, 4, 9, 4, 10)));
        read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals(List.of("sentence", "phrase"), read.links().stream().map(Link::level).toList());
    }

    @Test
    void usageIsSummedFromTheResponses() throws Exception {
        assertNull(AnthropicClient.usageSummary());
        AnthropicClient.recordUsage("{\"usage\":{\"input_tokens\":1000,\"output_tokens\":250}}");
        AnthropicClient.recordUsage("{\"content\":[]}");
        String summary = AnthropicClient.usageSummary();
        assertTrue(summary.contains("2 calls"), summary);
        assertTrue(summary.contains("250 output"), summary);
    }
}
