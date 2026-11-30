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
        Located ru = locate(unit.ru(), raw.ru(), raw.ruText());
        Located en = locate(unit.en(), raw.en(), raw.enText());
        if (ru == null || en == null) {
            return null;
        }
        int ruCount = ru.last - ru.first + 1;
        int enCount = en.last - en.first + 1;
        if (ruCount < 2 && enCount < 2) {
            return null;
        }
        if (ruCount == unit.ru().size() && enCount == unit.en().size()) {
            return null; // the whole passage: that is the sentence link already
        }
        if (!sameParagraph(unit.ru(), ru) || !sameParagraph(unit.en(), en)
                || overlaps(acceptedRu, ru) || overlaps(acceptedEn, en)) {
            return null;
        }
        acceptedRu.add(new int[] {ru.first, ru.last});
        acceptedEn.add(new int[] {en.first, en.last});
        boolean repaired = ru.repaired || en.repaired;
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
                List.of(range(unit.ru(), ru)),
                List.of(range(unit.en(), en)));
    }

    /** A span of words, 0-based inclusive positions in the unit's word list. */
    private record Located(int first, int last, boolean repaired) {
    }

    /**
     * Finds the span of {@code echo} in {@code words}: at the given 1-based {@code numbers} if the text
     * matches there, otherwise where the text occurs exactly once; null if neither.
     */
    private static Located locate(List<PhraseUnit.Word> words, List<Integer> numbers, String echo) {
        List<String> wanted = normalizedTokens(echo);
        if (wanted.isEmpty()) {
            return null;
        }
        if (numbers != null && numbers.size() == 2 && numbers.get(0) != null && numbers.get(1) != null) {
            int first = numbers.get(0) - 1;
            int last = numbers.get(1) - 1;
            if (first >= 0 && last >= first && last < words.size()
                    && wanted.equals(normalizedTokens(words.subList(first, last + 1)))) {
                return new Located(first, last, false);
            }
        }
        // Search the echoed text among the words that have letters or digits.
        List<Integer> positions = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            String token = normalize(words.get(i).text());
            if (!token.isEmpty()) {
                positions.add(i);
                tokens.add(token);
            }
        }
        int found = -1;
        for (int start = 0; start + wanted.size() <= tokens.size(); start++) {
            if (tokens.subList(start, start + wanted.size()).equals(wanted)) {
                if (found >= 0) {
                    return null; // ambiguous
                }
                found = start;
            }
        }
        return found < 0 ? null : new Located(positions.get(found), positions.get(found + wanted.size() - 1), true);
    }

    private static boolean sameParagraph(List<PhraseUnit.Word> words, Located span) {
        return words.get(span.first).paragraphId().equals(words.get(span.last).paragraphId());
    }

    private static boolean overlaps(List<int[]> accepted, Located span) {
        for (int[] other : accepted) {
            if (span.first <= other[1] && other[0] <= span.last) {
                return true;
            }
        }
        return false;
    }

    private static Link.Range range(List<PhraseUnit.Word> words, Located span) {
        return new Link.Range(words.get(span.first).paragraphId(), words.get(span.first).index(), words.get(span.last).index());
    }

    /** Lower-case letters and digits of a word, nothing else ("Отец," gives "отец"; a lone dash gives ""). */
    static String normalize(String word) {
        StringBuilder sb = new StringBuilder();
        word.codePoints().filter(Character::isLetterOrDigit).forEach(c -> sb.appendCodePoint(Character.toLowerCase(c)));
        return sb.toString();
    }

    private static List<String> normalizedTokens(List<PhraseUnit.Word> words) {
        List<String> tokens = new ArrayList<>();
        for (PhraseUnit.Word w : words) {
            String token = normalize(w.text());
            if (!token.isEmpty()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static List<String> normalizedTokens(String text) {
        List<String> tokens = new ArrayList<>();
        if (text != null) {
            for (String word : SentenceSplitter.words(text)) {
                String token = normalize(word);
                if (!token.isEmpty()) {
                    tokens.add(token);
                }
            }
        }
        return tokens;
    }
}
