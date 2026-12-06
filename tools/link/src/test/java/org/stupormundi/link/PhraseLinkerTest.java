package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PhraseLinkerTest {

    private static final String RU_TEXT = "Отец мой, Андрей Петрович, в молодости своей служил при графе Минихе.";
    private static final String EN_TEXT = "My father, Andrey Petrovitch, who served in his youth under Count Münich, had retired.";

    private static final Map<String, Inputs.RuParagraph> RU = Map.of("ru-1", new Inputs.RuParagraph("ru-1", RU_TEXT));
    private static final Map<String, Inputs.EnParagraph> EN = Map.of("en-1", new Inputs.EnParagraph("en-1", EN_TEXT));

    private static Link sentenceLink(String chunk, int ruTo, int enTo, double score) {
        return new Link(chunk, "sentence", score, "high", 1.0,
                List.of(new Link.Range("ru-1", 0, ruTo)), List.of(new Link.Range("en-1", 0, enTo)));
    }

    private static final String ANSWER = "{\"links\":[{\"link\":1,\"phrases\":["
            + "{\"ru\":[1,2],\"en\":[1,2],\"ruText\":\"Отец мой,\",\"enText\":\"My father,\",\"confidence\":\"high\"}]}]}";

    @Test
    void onlyLongSentenceLinksBecomeUnits() {
        PhraseLinker linker = new PhraseLinker(null, RU, EN);
        List<PhraseUnit> units = linker.units(List.of(sentenceLink("c1", 10, 13, 0.9), sentenceLink("c1", 4, 13, 0.9),
                sentenceLink("c1", 10, 5, 0.9)));
        assertEquals(1, units.size());
        assertEquals(11, units.get(0).ru().size());
        assertEquals("Отец", units.get(0).ru().get(0).text());
        assertEquals(14, units.get(0).en().size());
    }

    @Test
    void aSentenceLinkIsLongEnoughFromEightWordsOnBothSides() {
        PhraseLinker linker = new PhraseLinker(null, RU, EN);
        Link parent = sentenceLink("c1", 10, 13, 0.9);
        assertTrue(linker.eligible(parent, 8, 8));
        assertTrue(linker.eligible(parent, 9, 30));
        assertTrue(!linker.eligible(parent, 7, 8));
        assertTrue(!linker.eligible(parent, 8, 7));
        assertEquals("phrase", linker.level());
        assertEquals("sentence", linker.parentLevel());
        assertEquals(220, linker.maxBatchRuWords());
    }

    @Test
    void theResultCountsTheUnitsAndTheirRussianWords() throws Exception {
        PhraseLinker linker = new PhraseLinker(prompt -> ANSWER, RU, EN);
        PhraseLinker.Result r = linker.link("c1", List.of(sentenceLink("c1", 10, 13, 0.9)));
        assertEquals("c1", r.chunkId());
        assertEquals(1, r.units());
        assertEquals(11, r.unitRuWords());
        assertEquals(1, r.batches());
    }

    @Test
    void phraseLinksAreIgnoredAsInput() {
        PhraseLinker linker = new PhraseLinker(null, RU, EN);
        Link phrase = new Link("c1", "phrase", 0.9, "high", 1.0,
                List.of(new Link.Range("ru-1", 0, 10)), List.of(new Link.Range("en-1", 0, 13)));
        assertEquals(0, linker.units(List.of(phrase)).size());
    }

    @Test
    void batchesAreSplitByRussianWordCount() {
        List<PhraseUnit> units = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            List<PhraseUnit.Word> ru = new ArrayList<>();
            for (int w = 0; w < 100; w++) {
                ru.add(new PhraseUnit.Word("ru-1", w, "слово"));
            }
            units.add(new PhraseUnit(sentenceLink("c1", 99, 99, 0.9), ru, ru));
        }
        List<List<PhraseUnit>> batches = PhraseLinker.batches(units);
        assertEquals(List.of(2, 2, 1), batches.stream().map(List::size).toList());
        assertEquals(0, PhraseLinker.batches(List.of()).size());
    }

    @Test
    void linksAChunkWithOneModelCall() throws Exception {
        List<String> prompts = new ArrayList<>();
        PhraseLinker linker = new PhraseLinker(prompt -> {
            prompts.add(prompt);
            return ANSWER;
        }, RU, EN);
        PhraseLinker.Result r = linker.link("c1", List.of(sentenceLink("c1", 10, 13, 0.9)));
        assertEquals(1, prompts.size());
        assertTrue(prompts.get(0).contains("1:Отец 2:мой, 3:Андрей"));
        assertTrue(prompts.get(0).contains("1:My 2:father,"));
        assertEquals(1, r.links().size());
        assertEquals(0, r.failedBatches());
        assertEquals(1, r.stats().kept);
    }

    @Test
    void aChunkWithNothingLongEnoughMakesNoCall() throws Exception {
        PhraseLinker linker = new PhraseLinker(prompt -> {
            throw new AssertionError("no call expected");
        }, RU, EN);
        PhraseLinker.Result r = linker.link("c1", List.of(sentenceLink("c1", 3, 3, 0.9)));
        assertEquals(0, r.batches());
        assertTrue(r.links().isEmpty());
    }

    @Test
    void retriesAnUnusableAnswerAndThenGivesUp() throws Exception {
        int[] calls = {0};
        PhraseLinker linker = new PhraseLinker(prompt -> calls[0]++ == 0 ? "not json" : ANSWER, RU, EN);
        assertEquals(1, linker.link("c1", List.of(sentenceLink("c1", 10, 13, 0.9))).links().size());
        assertEquals(2, calls[0]);

        int[] bad = {0};
        PhraseLinker hopeless = new PhraseLinker(prompt -> {
            bad[0]++;
            return "{\"nothing\":true}";
        }, RU, EN);
        PhraseLinker.Result r = hopeless.link("c1", List.of(sentenceLink("c1", 10, 13, 0.9)));
        assertEquals(4, bad[0]);
        assertEquals(1, r.failedBatches());
        assertTrue(r.links().isEmpty());
    }

    @Test
    void promptNumbersTheLinksAndWords() {
        PhraseUnit unit = new PhraseLinker(null, RU, EN).units(List.of(sentenceLink("c1", 10, 13, 0.9))).get(0);
        String prompt = PhrasePromptBuilder.build(List.of(unit, unit));
        assertTrue(prompt.contains("LINK 1\nR: 1:Отец"));
        assertTrue(prompt.contains("LINK 2\nR: 1:Отец"));
        assertTrue(prompt.contains("11:Минихе."));
    }
}
