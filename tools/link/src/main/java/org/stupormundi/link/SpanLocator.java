package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks a span of words that a model named by numbers against the text it echoed. The echoed text is
 * the source of truth: if the numbers match it, the span is as named; if not but the text occurs exactly
 * once among the words, the numbers are repaired; otherwise the span is not trusted.
 */
final class SpanLocator {

    private SpanLocator() {
    }

    /** A span of words, 0-based inclusive positions in a word list. */
    record Located(int first, int last, boolean repaired) {
        int count() {
            return last - first + 1;
        }
    }

    /**
     * Finds the span of {@code echo} in {@code words}: at the given 1-based {@code numbers} ([first, last])
     * if the text matches there, otherwise where the text occurs exactly once; null if neither.
     */
    static Located locate(List<PhraseUnit.Word> words, List<Integer> numbers, String echo) {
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

    static boolean sameParagraph(List<PhraseUnit.Word> words, Located span) {
        return words.get(span.first()).paragraphId().equals(words.get(span.last()).paragraphId());
    }

    static boolean overlaps(List<int[]> accepted, Located span) {
        for (int[] other : accepted) {
            if (span.first() <= other[1] && other[0] <= span.last()) {
                return true;
            }
        }
        return false;
    }

    static Link.Range range(List<PhraseUnit.Word> words, Located span) {
        return new Link.Range(words.get(span.first()).paragraphId(), words.get(span.first()).index(),
                words.get(span.last()).index());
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
