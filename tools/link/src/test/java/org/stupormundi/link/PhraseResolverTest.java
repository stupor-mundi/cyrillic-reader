package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PhraseResolverTest {

    private static List<PhraseUnit.Word> words(String paragraph, int firstIndex, String text) {
        List<PhraseUnit.Word> words = new ArrayList<>();
        int i = firstIndex;
        for (String w : text.split(" ")) {
            words.add(new PhraseUnit.Word(paragraph, i++, w));
        }
        return words;
    }

    private static final Link SENTENCE = new Link("c1", "sentence", 0.9, "high", 1.2,
            List.of(new Link.Range("ru-1", 10, 19)), List.of(new Link.Range("en-1", 4, 15)));

    // Russian words 1..10 (indices 10..19), English words 1..12 (indices 4..15).
    private static PhraseUnit unit() {
        return new PhraseUnit(SENTENCE,
                words("ru-1", 10, "Отец мой, Андрей Петрович, в молодости своей служил при графе"),
                words("en-1", 4, "My father, Andrey Petrovitch, who served in his youth under Count Münich,"));
    }

    private static PhraseResponse.RawPhrase p(List<Integer> ru, List<Integer> en, String ruText, String enText, String conf) {
        return new PhraseResponse.RawPhrase(ru, en, ruText, enText, conf);
    }

    private static PhraseResponse resp(PhraseResponse.RawPhrase... phrases) {
        return new PhraseResponse(List.of(new PhraseResponse.LinkAnswer(1, List.of(phrases))));
    }

    private static List<Link> resolve(PhraseResolver.Stats stats, PhraseResponse.RawPhrase... phrases) {
        return PhraseResolver.resolve("c1", resp(phrases), List.of(unit()), stats);
    }

    @Test
    void acceptsAPairWhoseNumbersMatchTheEchoedText() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats, p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high"));
        assertEquals(1, links.size());
        Link l = links.get(0);
        assertEquals("phrase", l.level());
        assertEquals("c1", l.chunk());
        assertEquals(List.of(new Link.Range("ru-1", 10, 11)), l.ru());
        assertEquals(List.of(new Link.Range("en-1", 4, 5)), l.en());
        assertEquals(1, stats.kept);
        assertEquals(0, stats.repaired);
    }

    @Test
    void writesTheScoreAndTheLengthRatioRoundedToThreeDecimals() {
        // 3 Russian words, 5 English words: ratio 5 / 3, and the score of Scoring.score("high", 3, 5).
        Link high = resolve(new PhraseResolver.Stats(),
                p(List.of(1, 3), List.of(1, 5), "Отец мой, Андрей", "My father, Andrey Petrovitch, who", "high")).get(0);
        assertEquals(1.667, high.lengthRatio(), 1e-9);
        assertEquals(0.863, high.score(), 1e-9);
        assertEquals("high", high.confidence());

        Link medium = resolve(new PhraseResolver.Stats(),
                p(List.of(1, 3), List.of(1, 5), "Отец мой, Андрей", "My father, Andrey Petrovitch, who", "medium")).get(0);
        assertEquals(0.575, medium.score(), 1e-9);

        // Equal lengths: ratio exactly 1.
        Link even = resolve(new PhraseResolver.Stats(), p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high")).get(0);
        assertEquals(1.0, even.lengthRatio(), 1e-9);
        assertEquals(0.88, even.score(), 1e-9);
    }

    @Test
    void aRepairedPairScoresAtTheRepairedFactorOfTheUnrepairedScore() {
        Link repaired = resolve(new PhraseResolver.Stats(),
                p(List.of(9, 9), List.of(1, 2), "Отец мой,", "My father,", "high")).get(0);
        assertEquals(0.748, repaired.score(), 1e-9); // 0.88 * 0.85
    }

    @Test
    void countsEveryPairInTheStatsAndAddsStatsTogether() {
        PhraseResolver.Stats one = new PhraseResolver.Stats();
        resolve(one,
                p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high"),
                p(List.of(9, 9), List.of(3, 3), "Андрей Петрович,", "Andrey", "high"), // repaired
                p(List.of(1, 2), List.of(1, 2), "Совсем другой", "My father,", "high")); // dropped
        assertEquals(3, one.proposed);
        assertEquals(2, one.kept);
        assertEquals(1, one.repaired);
        assertEquals(1, one.dropped);

        PhraseResolver.Stats total = new PhraseResolver.Stats();
        total.add(one);
        total.add(one);
        assertEquals(6, total.proposed);
        assertEquals(4, total.kept);
        assertEquals(2, total.repaired);
        assertEquals(2, total.dropped);
    }

    @Test
    void ignoresCaseAndPunctuationWhenChecking() {
        List<Link> links = resolve(new PhraseResolver.Stats(),
                p(List.of(5, 8), List.of(5, 9), "в молодости своей служил", "WHO served in his youth", "medium"));
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-1", 14, 17)), links.get(0).ru());
        assertEquals(List.of(new Link.Range("en-1", 8, 12)), links.get(0).en());
    }

    @Test
    void repairsWrongNumbersWhenTheTextOccursOnce() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        // Numbers are off by one on the Russian side.
        List<Link> links = resolve(stats, p(List.of(7, 10), List.of(1, 2), "в молодости своей служил", "My father,", "high"));
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-1", 14, 17)), links.get(0).ru());
        assertEquals(1, stats.repaired);
        Link exact = resolve(new PhraseResolver.Stats(), p(List.of(5, 8), List.of(1, 2), "в молодости своей служил", "My father,", "high")).get(0);
        assertTrue(links.get(0).score() < exact.score());
    }

    @Test
    void dropsPairsItCannotVerify() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats,
                p(List.of(1, 2), List.of(1, 2), "Совсем другой текст", "My father,", "high"),   // text not found
                p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "certain"),         // bad confidence
                p(List.of(1, 2), List.of(1, 2), "", "My father,", "high"),                     // no echo
                p(List.of(1, 2), List.of(1, 2), "Отец мой,", null, "high"),                    // no echo
                p(null, null, "Отец мой,", "My father,", "high"));                              // no numbers but the text is unique
        assertEquals(1, links.size());
        assertEquals(5, stats.proposed);
        assertEquals(4, stats.dropped);
        assertEquals(1, stats.repaired);
    }

    @Test
    void dropsAmbiguousText() {
        PhraseUnit unit = new PhraseUnit(SENTENCE, words("ru-1", 0, "да нет да нет да"), words("en-1", 0, "yes no yes no yes"));
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = PhraseResolver.resolve("c1", resp(
                p(List.of(9, 9), List.of(9, 9), "да нет", "yes no", "high")), List.of(unit), stats);
        assertEquals(0, links.size());
    }

    @Test
    void dropsOverlapsWholePassagesAndSingleWordPairs() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        List<Link> links = resolve(stats,
                p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high"),
                p(List.of(2, 3), List.of(4, 5), "мой, Андрей", "Petrovitch, who", "high"),              // overlaps on the Russian side
                p(List.of(3, 4), List.of(2, 2), "Андрей Петрович,", "father,", "high"),                  // overlaps on the English side
                p(List.of(1, 11), List.of(1, 12), "Отец мой, Андрей Петрович, в молодости своей служил при графе",
                        "My father, Andrey Petrovitch, who served in his youth under Count Münich,", "high"), // the whole passage
                p(List.of(1, 1), List.of(1, 1), "Отец", "My", "high"));                                   // one word each
        assertEquals(1, links.size());
        assertEquals(4, stats.dropped);
    }

    @Test
    void aPairOfTwoWordsAgainstOneWordIsKeptInEitherDirection() {
        List<Link> links = resolve(new PhraseResolver.Stats(),
                p(List.of(1, 2), List.of(1, 1), "Отец мой,", "My", "high"),
                p(List.of(5, 5), List.of(4, 5), "в", "Petrovitch, who", "high"));
        assertEquals(2, links.size());
        assertEquals(2.0, 1.0 / links.get(0).lengthRatio(), 1e-9);
        assertEquals(2.0, links.get(1).lengthRatio(), 1e-9);
    }

    @Test
    void aPairIsOnlyTheWholePassageWhenBothSidesAreTheWholePassage() {
        String wholeRu = "Отец мой, Андрей Петрович, в молодости своей служил при графе";
        String wholeEn = "My father, Andrey Petrovitch, who served in his youth under Count Münich,";
        // All of the Russian against part of the English, and the other way round: real phrase pairs.
        List<Link> links = resolve(new PhraseResolver.Stats(),
                p(List.of(1, 10), List.of(1, 2), wholeRu, "My father,", "high"));
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-1", 10, 19)), links.get(0).ru());

        links = resolve(new PhraseResolver.Stats(),
                p(List.of(1, 2), List.of(1, 12), "Отец мой,", wholeEn, "high"));
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("en-1", 4, 15)), links.get(0).en());
    }

    @Test
    void phrasesOfOneLinkMayComeInAnyOrder() {
        List<Link> links = resolve(new PhraseResolver.Stats(),
                p(List.of(5, 8), List.of(5, 9), "в молодости своей служил", "who served in his youth", "high"),
                p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high"));
        assertEquals(2, links.size());
    }

    @Test
    void dropsAPhraseThatCrossesAParagraphBreak() {
        List<PhraseUnit.Word> ru = new ArrayList<>(words("ru-1", 8, "один два три"));
        ru.addAll(words("ru-2", 0, "четыре пять шесть"));
        PhraseUnit unit = new PhraseUnit(SENTENCE, ru, words("en-1", 0, "one two three four five six seven"));
        List<Link> links = PhraseResolver.resolve("c1", resp(
                p(List.of(3, 4), List.of(3, 4), "три четыре", "three four", "high"),
                p(List.of(4, 5), List.of(4, 5), "четыре пять", "four five", "high")), List.of(unit), new PhraseResolver.Stats());
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-2", 0, 1)), links.get(0).ru());
    }

    @Test
    void ignoresUnknownLinkNumbersAndRejectsMissingList() {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        PhraseResponse response = new PhraseResponse(List.of(
                new PhraseResponse.LinkAnswer(7, List.of(p(List.of(1, 2), List.of(1, 2), "Отец мой,", "My father,", "high"))),
                new PhraseResponse.LinkAnswer(null, List.of())));
        assertEquals(0, PhraseResolver.resolve("c1", response, List.of(unit()), stats).size());
        assertThrows(IllegalArgumentException.class,
                () -> PhraseResolver.resolve("c1", new PhraseResponse(null), List.of(unit()), stats));
    }

    @Test
    void normalizeKeepsLettersAndDigitsOnly() {
        assertEquals("отец", SpanLocator.normalize("Отец,"));
        assertEquals("17", SpanLocator.normalize("«17»"));
        assertEquals("", SpanLocator.normalize("—"));
    }
}
