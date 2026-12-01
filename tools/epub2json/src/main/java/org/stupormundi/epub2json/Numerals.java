package org.stupormundi.epub2json;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads the numbers that headings use: digits, Roman numerals (also when typed with Cyrillic look-alike
 * letters, as in a chapter "Х." that is really 10) and number words in Russian and English.
 */
final class Numerals {

    private static final Pattern ROMAN =
            Pattern.compile("^M{0,3}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})$");

    private static final Map<String, Integer> WORDS = buildWords();

    private Numerals() {
    }

    /** Maps Cyrillic letters that look like Latin Roman numeral letters to the Latin letter. */
    static String foldLookalikes(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            sb.append(switch (c) {
                case '\u0406', '\u04C0' -> 'I'; // Cyrillic І, palochka
                case '\u0425' -> 'X'; // Cyrillic Х
                case '\u0421' -> 'C'; // Cyrillic С
                case '\u041C' -> 'M'; // Cyrillic М
                case '\u0474' -> 'V'; // Cyrillic izhitsa
                default -> c;
            });
        }
        return sb.toString();
    }

    /** True if the whole text is a Roman numeral, optionally followed by a dot or bracket. */
    static boolean isRoman(String text) {
        return parseRoman(text) != null;
    }

    /** Value of a Roman numeral written in capitals (optionally with a trailing dot), or null. */
    static Integer parseRoman(String text) {
        String t = stripTrailingPunctuation(foldLookalikes(text.trim()));
        if (t.isEmpty() || !ROMAN.matcher(t).matches()) {
            return null;
        }
        int total = 0;
        int previous = 0;
        for (int i = t.length() - 1; i >= 0; i--) {
            int value = switch (t.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                case 'L' -> 50;
                case 'C' -> 100;
                case 'D' -> 500;
                case 'M' -> 1000;
                default -> 0;
            };
            total += value < previous ? -value : value;
            previous = Math.max(previous, value);
        }
        return total;
    }

    /** Value of digits, a Roman numeral or a number word ("третья", "Fifteen"), or null. */
    static Integer parse(String text) {
        if (text == null) {
            return null;
        }
        String t = stripTrailingPunctuation(text.trim());
        if (t.isEmpty()) {
            return null;
        }
        if (t.chars().allMatch(Character::isDigit) && t.length() <= 4) {
            return Integer.parseInt(t);
        }
        Integer word = WORDS.get(t.toLowerCase(Locale.ROOT).replace('\u0451', '\u0435'));
        if (word != null) {
            return word;
        }
        return parseRoman(t);
    }

    private static String stripTrailingPunctuation(String t) {
        int end = t.length();
        while (end > 0 && ".,:;)]".indexOf(t.charAt(end - 1)) >= 0) {
            end--;
        }
        return t.substring(0, end);
    }

    private static Map<String, Integer> buildWords() {
        Map<String, Integer> words = new HashMap<>();

        String[] russianStems = {"перв", "втор", "трет", "четверт", "пят", "шест", "седьм", "восьм", "девят",
                "десят", "одиннадцат", "двенадцат", "тринадцат", "четырнадцат", "пятнадцат"};
        String[] endings = {"ая", "ый", "ое", "ой", "ья", "ьи", "ий", "ье"};
        for (int i = 0; i < russianStems.length; i++) {
            for (String ending : endings) {
                words.put(russianStems[i] + ending, i + 1);
            }
        }

        String[] cardinals = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
                "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
                "nineteen", "twenty"};
        String[] ordinals = {"first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth",
                "ninth", "tenth", "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth",
                "seventeenth", "eighteenth", "nineteenth", "twentieth"};
        for (int i = 0; i < cardinals.length; i++) {
            words.put(cardinals[i], i + 1);
            words.put(ordinals[i], i + 1);
        }
        return words;
    }
}
