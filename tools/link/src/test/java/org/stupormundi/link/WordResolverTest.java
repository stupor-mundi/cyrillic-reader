package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WordResolverTest {

    private static List<PhraseUnit.Word> words(String paragraph, int firstIndex, String text) {
        List<PhraseUnit.Word> words = new ArrayList<>();
        int i = firstIndex;
        for (String w : text.split(" ")) {
            words.add(new PhraseUnit.Word(paragraph, i++, w));
        }
        return words;
    }

    private static final Link PHRASE = new Link("c1", "phrase", 0.8, "high", 1.1,
            List.of(new Link.Range("ru-1", 10, 15)), List.of(new Link.Range("en-1", 20, 26)));

    // Russian words 1..6 (indices 10..15), English words 1..7 (indices 20..26).
    private static PhraseUnit unit() {
        return new PhraseUnit(PHRASE,
                words("ru-1", 10, "в молодости своей служил при графе"),
                words("en-1", 20, "who served in his youth under Count"));
    }

    private static List<Object> m(Object ruFrom, Object ruTo, Object enFrom, Object enTo, Object ruText, Object enText, Object conf) {
        List<Object> item = new ArrayList<>();
        item.add(ruFrom);
        item.add(ruTo);
        item.add(enFrom);
        item.add(enTo);
        item.add(ruText);
        item.add(enText);
        item.add(conf);
        return item;
    }

    @SafeVarargs
    private static List<Link> resolve(PhraseResolver.Stats stats, List<Object>... matches) {
        WordResponse response = new WordResponse(List.of(new WordResponse.PhraseAnswer(1, List.of(matches))));
        return WordResolver.resolve("c1", response, List.of(unit()), stats);
    }

    @Test
    void acceptsMatchesWhoseNumbersMatchTheEchoedText() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats,
                m(4, 4, 2, 2, "служил", "served", "high"),
                m(2, 2, 5, 5, "молодости", "youth", "medium"));
        assertEquals(2, links.size());
        Link first = links.get(0);
        assertEquals("word", first.level());
        assertEquals("c1", first.chunk());
        assertEquals(List.of(new Link.Range("ru-1", 13, 13)), first.ru());
        assertEquals(List.of(new Link.Range("en-1", 21, 21)), first.en());
        assertEquals(2, stats.kept);
        assertEquals(0, stats.repaired);
    }

    @Test
    void aWordIsNoMoreCertainThanItsPhraseOrTheModel() {
        List<Link> links = resolve(new PhraseResolver.Stats(),
                m(4, 4, 2, 2, "служил", "served", "high"),      // min(0.8, 0.9)
                m(2, 2, 5, 5, "молодости", "youth", "medium")); // min(0.8, 0.5)
        assertEquals(0.8, links.get(0).score(), 1e-9);
        assertEquals(0.5, links.get(1).score(), 1e-9);
    }

    @Test
    void writesTheLengthRatioOfEnglishToRussianWordsRoundedToThreeDecimals() {
        // Each match is resolved on its own, because matches of one phrase may not overlap.
        assertEquals(1.0, ratioOf(m(4, 4, 2, 2, "служил", "served", "high")), 1e-9);
        assertEquals(2.0, ratioOf(m(4, 4, 2, 3, "служил", "served in", "high")), 1e-9);
        assertEquals(3.0, ratioOf(m(4, 4, 2, 4, "служил", "served in his", "high")), 1e-9);
        assertEquals(0.5, ratioOf(m(5, 6, 7, 7, "при графе", "Count", "high")), 1e-9);
        assertEquals(0.333, ratioOf(m(1, 3, 1, 1, "в молодости своей", "who", "high")), 1e-9);
    }

    private static double ratioOf(List<Object> match) {
        return resolve(new PhraseResolver.Stats(), match).get(0).lengthRatio();
    }

    @Test
    void roundsTheScoreOfAWordToThreeDecimals() {
        Link phrase = new Link("c1", "phrase", 0.8567, "high", 1.1,
                List.of(new Link.Range("ru-1", 10, 15)), List.of(new Link.Range("en-1", 20, 26)));
        PhraseUnit unit = new PhraseUnit(phrase, unit().ru(), unit().en());
        WordResponse response = new WordResponse(List.of(new WordResponse.PhraseAnswer(1, List.of(
                m(4, 4, 2, 2, "служил", "served", "high"),
                m(3, 3, 5, 5, "молодости", "youth", "high")))));   // Russian number off by one: repaired
        List<Link> links = WordResolver.resolve("c1", response, List.of(unit), new PhraseResolver.Stats());
        assertEquals(2, links.size());
        assertEquals(0.857, links.get(0).score(), 1e-9);          // min(0.8567, 0.9), rounded
        assertEquals(0.728, links.get(1).score(), 1e-9);          // 0.8567 * 0.85, rounded
    }

    @Test
    void whatTheModelSaidCapsTheScoreOfAWord() {
        assertEquals(0.9, WordResolver.confidenceValue("high"), 1e-9);
        assertEquals(0.5, WordResolver.confidenceValue("medium"), 1e-9);
        assertEquals(0.3, WordResolver.confidenceValue("low"), 1e-9);
    }

    @Test
    void oneWordCanMatchSeveralConsecutiveWordsOnTheOtherSide() {
        List<Link> links = resolve(new PhraseResolver.Stats(),
                m(4, 4, 2, 3, "служил", "served in", "high"),
                m(5, 6, 7, 7, "при графе", "Count", "medium"));
        assertEquals(2, links.size());
        assertEquals(List.of(new Link.Range("en-1", 21, 22)), links.get(0).en());
        assertEquals(List.of(new Link.Range("ru-1", 14, 15)), links.get(1).ru());
    }

    @Test
    void repairsWrongNumbersWhenTheTextOccursOnce() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats, m(3, 3, 2, 2, "служил", "served", "high")); // Russian number off by one
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-1", 13, 13)), links.get(0).ru());
        assertEquals(1, stats.repaired);
        assertEquals(0.8 * PhraseResolver.REPAIRED_FACTOR, links.get(0).score(), 1e-9);
    }

    @Test
    void dropsWhatItCannotVerifyOrWhatBreaksTheRules() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats,
                m(4, 4, 2, 2, "служил", "served", "high"),                       // ok
                m(1, 1, 3, 3, "совсем", "in", "high"),                           // text not found
                m(5, 5, 4, 4, "при", "his", "certain"),                          // bad confidence
                m(2, 2, 1, 3, "молодости", "who served in", "high"),             // overlaps the English of the first
                m(4, 4, 5, 5, "служил", "youth", "high"),                        // overlaps the Russian of the first
                m(1, 3, 1, 3, "в молодости своей", "who served in", "high"),     // 3 and 3 words: neither side is one word
                m(1, 4, 1, 1, "в молодости своей служил", "who", "high"),        // 4 words: too long
                m(6, 6, 7, 7, null, "Count", "high"),                            // no echo
                m("шесть", 6, 7, 7, "графе", "Count", "high"),                   // numbers not numbers, but the text is unique
                List.of(1, 2, 3));                                                // wrong shape
        assertEquals(2, links.size());
        assertEquals(10, stats.proposed);
        assertEquals(8, stats.dropped);
        assertEquals(1, stats.repaired);
    }

    @Test
    void ignoresUnknownPhraseNumbersAndRejectsMissingList() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        WordResponse response = new WordResponse(List.of(
                new WordResponse.PhraseAnswer(5, List.of(m(4, 4, 2, 2, "служил", "served", "high"))),
                new WordResponse.PhraseAnswer(null, List.of())));
        assertEquals(0, WordResolver.resolve("c1", response, List.of(unit()), stats).size());
        assertThrows(IllegalArgumentException.class,
                () -> WordResolver.resolve("c1", new WordResponse(null), List.of(unit()), stats));
    }

    @Test
    void parsesTheCompactArrayFormFromJson() {
        String json = "{\"phrases\":[{\"phrase\":1,\"words\":[[4,4,2,2,\"служил\",\"served\",\"high\"],[2,2,5,5,\"молодости\",\"youth\",\"low\"]]},"
                + "{\"phrase\":2,\"words\":[]}]}";
        WordResponse response = ResponseParser.parse(json, WordResponse.class);
        List<Link> links = WordResolver.resolve("c1", response, List.of(unit(), unit()), new PhraseResolver.Stats());
        assertEquals(2, links.size());
        assertEquals("low", links.get(1).confidence());
        assertTrue(links.get(1).score() <= 0.3);
    }
}
