package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits a paragraph into sentences with a simple rule, the same for Russian and English.
 *
 * <p>A sentence ends after a word that ends with {@code . ! ? …} (optionally followed by closing quotes
 * or brackets) when the next word starts with an upper-case letter or a digit (optionally after opening
 * quotes or brackets). If the next word is a dash, as in Russian dialogue, the word after the dash
 * decides: «Что?» — спросил он (lower case: the author's remark, no boundary) but
 * «Ахти!» — «Молчи!» (a new speaker, boundary). A word that is a single letter plus a dot (an initial,
 * as in "Ю." or "M.") or a known abbreviation does not end a sentence. The rule is deliberately cautious: a missed boundary only
 * makes a sentence longer, and a wrong one is repaired by the model, which may group neighbouring
 * pieces of a sentence together.
 */
final class SentenceSplitter {

    private static final String SPLIT_REGEX = "[\\s\\p{Z}\\uFEFF]+";
    private static final String CLOSING = "»\"”’)]";
    private static final String OPENING = "«\"“‘'(\\[";
    private static final String DASHES = "—–-";
    private static final String TERMINATORS = ".!?…";
    private static final Set<String> ABBREVIATIONS = Set.of(
            "mr.", "mrs.", "ms.", "dr.", "st.", "mme.", "mlle.", "messrs.", "vs.", "etc.", "no.",
            "г.", "гг.", "т.е.", "т.д.", "т.п.", "см.", "ср.", "стр.", "им.");

    private SentenceSplitter() {
    }

    /** The words of {@code text}: its whitespace-separated pieces, as in the web reader. */
    static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        if (text == null) {
            return words;
        }
        for (String piece : text.split(SPLIT_REGEX)) {
            if (!piece.isEmpty()) {
                words.add(piece);
            }
        }
        return words;
    }

    static List<Sentence> split(String paragraphId, String text) {
        List<String> words = words(text);
        List<Sentence> sentences = new ArrayList<>();
        int first = 0;
        for (int i = 0; i < words.size(); i++) {
            boolean last = i == words.size() - 1;
            if (last || endsSentence(words, i)) {
                sentences.add(new Sentence(paragraphId, first, i, String.join(" ", words.subList(first, i + 1))));
                first = i + 1;
            }
        }
        return sentences;
    }

    private static boolean endsSentence(List<String> words, int i) {
        String word = words.get(i);
        String next = words.get(i + 1);
        String core = stripTrailing(word, CLOSING);
        if (core.isEmpty() || TERMINATORS.indexOf(core.charAt(core.length() - 1)) < 0) {
            return false;
        }
        if (isInitialOrAbbreviation(core)) {
            return false;
        }
        String start = stripLeading(next, DASHES);
        if (start.length() < next.length()) {
            // A dash: look at what follows it (the rest of this word, or the next word if it is a lone dash).
            if (start.isEmpty()) {
                if (i + 2 >= words.size()) {
                    return false;
                }
                start = words.get(i + 2);
            }
        }
        return startsSentence(start);
    }

    /** True if {@code word} begins like a new sentence: an upper-case letter or digit, after any opening quotes. */
    private static boolean startsSentence(String word) {
        String start = stripLeading(word, OPENING);
        if (start.isEmpty()) {
            return false;
        }
        int c = start.codePointAt(0);
        return Character.isUpperCase(c) || Character.isDigit(c);
    }

    private static boolean isInitialOrAbbreviation(String core) {
        String lower = core.toLowerCase();
        if (ABBREVIATIONS.contains(lower)) {
            return true;
        }
        // A single upper-case letter followed by a dot: an initial such as "Ю." or "M.".
        return core.length() == 2 && Character.isLetter(core.charAt(0)) && core.charAt(1) == '.'
                && Character.isUpperCase(core.charAt(0));
    }

    private static String stripTrailing(String s, String chars) {
        int end = s.length();
        while (end > 0 && chars.indexOf(s.charAt(end - 1)) >= 0) {
            end--;
        }
        return s.substring(0, end);
    }

    private static String stripLeading(String s, String chars) {
        int start = 0;
        while (start < s.length() && chars.indexOf(s.charAt(start)) >= 0) {
            start++;
        }
        return s.substring(start);
    }
}
