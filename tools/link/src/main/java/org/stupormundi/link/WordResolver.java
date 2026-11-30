package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the model's word matches into {@link Link}s of level "word", checking each against the real
 * words with {@link SpanLocator} (wrong numbers are repaired from the echoed text where that is unambiguous).
 */
final class WordResolver {

    static final String LEVEL_WORD = "word";

    /** Longest span on the side that is not a single word. */
    static final int MAX_SPAN = 3;

    private WordResolver() {
    }

    /**
     * @param units  the phrase links of the batch, in the order they were numbered in the prompt
     * @param stats  updated with the outcome of every match
     * @throws IllegalArgumentException if the answer has no "phrases" list at all
     */
    static List<Link> resolve(String chunkId, WordResponse response, List<PhraseUnit> units,
                              PhraseResolver.Stats stats) {
        if (response == null || response.phrases() == null) {
            throw new IllegalArgumentException("No \"phrases\" list in the answer.");
        }
        List<Link> result = new ArrayList<>();
        for (WordResponse.PhraseAnswer answer : response.phrases()) {
            if (answer == null || answer.phrase() == null || answer.phrase() < 1 || answer.phrase() > units.size()
                    || answer.words() == null) {
                continue;
            }
            PhraseUnit unit = units.get(answer.phrase() - 1);
            List<int[]> acceptedRu = new ArrayList<>();
            List<int[]> acceptedEn = new ArrayList<>();
            for (List<Object> raw : answer.words()) {
                stats.proposed++;
                Link link = resolveMatch(chunkId, raw, unit, acceptedRu, acceptedEn, stats);
                if (link == null) {
                    stats.dropped++;
                } else {
                    stats.kept++;
                    result.add(link);
                }
            }
        }
        return result;
    }

    private static Link resolveMatch(String chunkId, List<Object> raw, PhraseUnit unit,
                                     List<int[]> acceptedRu, List<int[]> acceptedEn, PhraseResolver.Stats stats) {
        if (raw == null || raw.size() != 7 || !(raw.get(4) instanceof String ruText)
                || !(raw.get(5) instanceof String enText) || !(raw.get(6) instanceof String confidence)
                || !GroupValidator.CONFIDENCES.contains(confidence)) {
            return null;
        }
        SpanLocator.Located ru = SpanLocator.locate(unit.ru(), numbers(raw.get(0), raw.get(1)), ruText);
        SpanLocator.Located en = SpanLocator.locate(unit.en(), numbers(raw.get(2), raw.get(3)), enText);
        if (ru == null || en == null) {
            return null;
        }
        int ruCount = ru.count();
        int enCount = en.count();
        if (ruCount > MAX_SPAN || enCount > MAX_SPAN || Math.min(ruCount, enCount) != 1) {
            return null;
        }
        if (!SpanLocator.sameParagraph(unit.ru(), ru) || !SpanLocator.sameParagraph(unit.en(), en)
                || SpanLocator.overlaps(acceptedRu, ru) || SpanLocator.overlaps(acceptedEn, en)) {
            return null;
        }
        acceptedRu.add(new int[] {ru.first(), ru.last()});
        acceptedEn.add(new int[] {en.first(), en.last()});
        boolean repaired = ru.repaired() || en.repaired();
        if (repaired) {
            stats.repaired++;
        }
        // A word is no more certain than the phrase it is in, nor than the model said.
        double score = Math.min(unit.parent().score(), confidenceValue(confidence))
                * (repaired ? PhraseResolver.REPAIRED_FACTOR : 1.0);
        return new Link(
                chunkId,
                LEVEL_WORD,
                Math.round(score * 1000.0) / 1000.0,
                confidence,
                Math.round((double) enCount / ruCount * 1000.0) / 1000.0,
                List.of(SpanLocator.range(unit.ru(), ru)),
                List.of(SpanLocator.range(unit.en(), en)));
    }

    /**
     * What the model's label is worth for a word. Stricter than for sentences and phrases: read by eye, the
     * "medium" and "low" words were about half wrong, so "medium" is below the reader's default threshold
     * (0.6) and shows only with a lower {@code ?conf=}.
     */
    static double confidenceValue(String confidence) {
        return switch (confidence) {
            case "high" -> 0.9;
            case "medium" -> 0.5;
            default -> 0.3;
        };
    }

    private static List<Integer> numbers(Object first, Object last) {
        if (first instanceof Number a && last instanceof Number b) {
            return List.of(a.intValue(), b.intValue());
        }
        return null;
    }
}
