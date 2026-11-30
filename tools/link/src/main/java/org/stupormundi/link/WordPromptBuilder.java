package org.stupormundi.link;

import java.util.List;

/** Builds the prompt that asks for the matching words inside a batch of phrase links. */
final class WordPromptBuilder {

    private WordPromptBuilder() {
    }

    static String build(List<PhraseUnit> units) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                You find matching words inside phrases that are already known to translate each other.

                Below are numbered PHRASES. Each has a Russian phrase (R) and its English translation (E), with
                every word numbered: 1:word 2:word ... Find the words of the Russian phrase and the English
                words that translate them.

                Output format (JSON ONLY, no extra text, no comments, no code fences). Each match is an array
                [ruFirst, ruLast, enFirst, enLast, "ruText", "enText", "confidence"]:
                {
                  "phrases": [
                    { "phrase": 1,
                      "words": [
                        [1, 1, 2, 2, "Отец", "father", "high"],
                        [4, 4, 5, 6, "служил", "served in", "medium"]
                      ] },
                    { "phrase": 2, "words": [] }
                  ]
                }

                Rules:
                - Pair content words: nouns, verbs, adjectives, adverbs, numerals and names. Leave out articles,
                  prepositions, conjunctions, particles, auxiliary verbs and pronouns, unless they are the
                  clear counterpart of a word on the other side.
                - One side of a match is exactly one word; the other side is one word or up to 3 consecutive
                  words (a Russian word may be rendered by several English words and the other way round).
                - "ruFirst".."ruLast" and "enFirst".."enLast" are word numbers (inclusive) inside that phrase.
                  "ruText" and "enText" are the words of those spans copied exactly; they are used to check
                  your numbers. Leave out any quotation marks (" « » „ “ ”) and backslashes from these two
                  texts, so the JSON stays valid.
                - Matches of one phrase must not overlap, neither on the Russian nor on the English side.
                  They may be in any order.
                - Only match what you are sure of. Where the translator changed, dropped or added something,
                  do not force a match. A phrase may have no matches: "words": [].
                - "confidence": "high" if the English clearly says what the Russian word says; "medium" if
                  loosely; "low" if you are unsure.
                - The JSON must be syntactically valid. Do not include any explanation outside the JSON object.

                """);
        for (int i = 0; i < units.size(); i++) {
            PhraseUnit unit = units.get(i);
            sb.append("PHRASE ").append(i + 1).append("\n");
            appendWords(sb, "R", unit.ru());
            appendWords(sb, "E", unit.en());
            sb.append("\n");
        }
        return sb.toString();
    }

    private static void appendWords(StringBuilder sb, String prefix, List<PhraseUnit.Word> words) {
        sb.append(prefix).append(": ");
        for (int i = 0; i < words.size(); i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(i + 1).append(':').append(words.get(i).text());
        }
        sb.append("\n");
    }
}
