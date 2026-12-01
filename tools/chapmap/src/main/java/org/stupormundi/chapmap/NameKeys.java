package org.stupormundi.chapmap;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Language-neutral keys for proper names and years, so Russian and English text can be compared without a
 * dictionary. A name is reduced to its first three consonants after a rough transliteration, so "Пьера", "Pierre"
 * and "P'er" all give "pr", and "Болконский" and "Bolkónski" both give "blk".
 */
final class NameKeys {

    private static final Pattern TOKEN = Pattern.compile("\\p{L}[\\p{L}'’\\-]*|\\d{3,}");
    private static final int MAX_CONSONANTS = 3;
    private static final int MIN_CONSONANTS = 2;

    /** English words that are capitalized in mid-sentence but say nothing about the place in the book. */
    private static final Set<String> STOP = Set.of(
            "prince", "princess", "count", "countess", "baron", "general", "colonel", "captain", "madame",
            "monsieur", "mademoiselle", "mister", "lord", "lady", "sir", "god", "emperor", "empress", "tsar",
            "majesty", "highness", "excellency", "russian", "russians", "french", "frenchman", "english",
            "austrian", "austrians", "german", "germans", "chapter", "book", "part", "monday", "tuesday",
            "wednesday", "thursday", "friday", "saturday", "sunday", "january", "february", "march", "april",
            "may", "june", "july", "august", "september", "october", "november", "december");

    private NameKeys() {
    }

    /** The name and year keys of one paragraph with how often each occurs. Sentence-initial words are skipped. */
    static Map<String, Integer> keys(String text) {
        Map<String, Integer> counts = new HashMap<>();
        Matcher m = TOKEN.matcher(text);
        int previousEnd = -1;
        while (m.find()) {
            String token = m.group();
            boolean sentenceInitial = previousEnd < 0 || endsSentence(text, previousEnd, m.start());
            previousEnd = m.end();
            if (Character.isDigit(token.charAt(0))) {
                counts.merge("#" + token, 1, Integer::sum);
                continue;
            }
            if (sentenceInitial || !Character.isUpperCase(token.codePointAt(0)) || token.length() < 2) {
                continue;
            }
            if (STOP.contains(token.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String key = skeleton(token);
            if (key.length() >= MIN_CONSONANTS) {
                counts.merge(key, 1, Integer::sum);
            }
        }
        return counts;
    }

    private static boolean endsSentence(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '…') {
                return true;
            }
        }
        return false;
    }

    /** The first three consonants of the rough transliteration of a word, lower case. */
    static String skeleton(String word) {
        String latin = transliterate(word.toLowerCase(Locale.ROOT));
        latin = Normalizer.normalize(latin, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        latin = latin.replace("ph", "f").replace('w', 'v').replace("x", "ks");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < latin.length() && out.length() < MAX_CONSONANTS; i++) {
            char c = latin.charAt(i);
            if (c < 'a' || c > 'z' || "aeiouyhj".indexOf(c) >= 0) {
                continue;
            }
            if (out.length() > 0 && out.charAt(out.length() - 1) == c) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static String transliterate(String word) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            sb.append(switch (c) {
                case 'а', 'я' -> "a";
                case 'б' -> "b";
                case 'в' -> "v";
                case 'г' -> "g";
                case 'д' -> "d";
                case 'е', 'ё', 'э' -> "e";
                case 'ж', 'з' -> "z";
                case 'и', 'ы' -> "i";
                case 'й' -> "j";
                case 'к', 'х' -> "k";
                case 'л' -> "l";
                case 'м' -> "m";
                case 'н' -> "n";
                case 'о' -> "o";
                case 'п' -> "p";
                case 'р' -> "r";
                case 'с', 'ш' -> "s";
                case 'т' -> "t";
                case 'у', 'ю' -> "u";
                case 'ф' -> "f";
                case 'ц' -> "ts";
                case 'ч' -> "c";
                case 'щ' -> "sc";
                case 'ъ', 'ь' -> "";
                default -> String.valueOf(c);
            });
        }
        return sb.toString();
    }
}
