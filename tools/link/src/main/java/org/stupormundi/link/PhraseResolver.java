package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the model's phrase pairs into {@link Link}s of level "phrase", checking each pair against the
 * real words. The echoed text is the source of truth: if the numbers do not match it but the text occurs
 * exactly once in the passage, the numbers are repaired; otherwise the pair is dropped.
 */
final class PhraseResolver {

    static final String LEVEL_PHRASE = "phrase";

    /** Factor on the score of a pair whose numbers had to be repaired from the echoed text. */
    static final double REPAIRED_FACTOR = 0.85;

    /** What happened to the pairs of one or more batches. */
    static final class Stats {
        int proposed;
        int kept;
        int repaired;
        int dropped;

        void add(Stats other) {
            proposed += other.proposed;
            kept += other.kept;
            repaired += other.repaired;
            dropped += other.dropped;
        }
    }

    private PhraseResolver() {
    }

    /**
     * @param units  the sentence links of the batch, in the order they were numbered in the prompt
     * @param stats  updated with the outcome of every pair
     * @throws IllegalArgumentException if the answer has no "links" list at all
     */
    static List<Link> resolve(String chunkId, PhraseResponse response, List<PhraseUnit> units, Stats stats) {
        if (response == null || response.links() == null) {
            throw new IllegalArgumentException("No \"links\" list in the answer.");
        }
        List<Link> result = new ArrayList<>();
        for (PhraseResponse.LinkAnswer answer : response.links()) {
            if (answer == null || answer.link() == null || answer.link() < 1 || answer.link() > units.size()
                    || answer.phrases() == null) {
                continue;
            }
            PhraseUnit unit = units.get(answer.link() - 1);
            List<int[]> acceptedRu = new ArrayList<>();
            List<int[]> acceptedEn = new ArrayList<>();
            for (PhraseResponse.RawPhrase raw : answer.phrases()) {
                stats.proposed++;
                Link link = resolvePair(chunkId, raw, unit, acceptedRu, acceptedEn, stats);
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

    private static Link resolvePair(String chunkId, PhraseResponse.RawPhrase raw, PhraseUnit unit,
                                    List<int[]> acceptedRu, List<int[]> acceptedEn, Stats stats) {
        if (raw == null || raw.confidence() == null || !GroupValidator.CONFIDENCES.contains(raw.confidence())) {
            return null;
        }
        SpanLocator.Located ru = SpanLocator.locate(unit.ru(), raw.ru(), raw.ruText());
        SpanLocator.Located en = SpanLocator.locate(unit.en(), raw.en(), raw.enText());
        if (ru == null || en == null) {
            return null;
        }
        int ruCount = ru.count();
        int enCount = en.count();
        if (ruCount < 2 && enCount < 2) {
            return null;
        }
        if (ruCount == unit.ru().size() && enCount == unit.en().size()) {
            return null; // the whole passage: that is the sentence link already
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
        double score = Scoring.score(raw.confidence(), ruCount, enCount) * (repaired ? REPAIRED_FACTOR : 1.0);
        return new Link(
                chunkId,
                LEVEL_PHRASE,
                Math.round(score * 1000.0) / 1000.0,
                raw.confidence(),
                Math.round((double) enCount / ruCount * 1000.0) / 1000.0,
                List.of(SpanLocator.range(unit.ru(), ru)),
                List.of(SpanLocator.range(unit.en(), en)));
    }
}
