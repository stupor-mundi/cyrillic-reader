package org.stupormundi.link;

import java.util.List;

/** Builds the prompt that asks for the phrase pairs inside a batch of sentence links. */
final class PhrasePromptBuilder {

    private PhrasePromptBuilder() {
    }

    static String build(List<PhraseUnit> units) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                You find matching phrases inside sentences that are already known to translate each other.

                Below are numbered LINKS. Each link has a Russian passage (R) and its English translation (E),
                with every word numbered: 1:word 2:word ... Find pairs of a Russian phrase and the English
                phrase that translates it.

                Output format (JSON ONLY, no extra text, no comments, no code fences):
                {
                  "links": [
                    { "link": 1,
                      "phrases": [
                        { "ru": [1, 2], "en": [1, 2], "ruText": "Отец мой,", "enText": "My father,", "confidence": "high" },
                        { "ru": [3, 6], "en": [8, 11], "ruText": "в молодости своей служил", "enText": "who served in his youth", "confidence": "medium" }
                      ] },
                    { "link": 2, "phrases": [] }
                  ]
                }

                Rules:
                - "ru" and "en" are [first, last] word numbers (inclusive) inside that link. "ruText" and
                  "enText" are the words of those spans copied exactly; they are used to check your numbers.
                  Leave out any quotation marks (" « » „ “ ”) and backslashes from these two texts, so the
                  JSON stays valid.
                - A phrase is a meaningful unit of about 2 to 10 words: a clause, a noun phrase with its
                  modifiers, a verb with its object, a prepositional phrase. At least one side of a pair must
                  have 2 or more words.
                - Word order differs between the languages, so pairs may be in any order. But the phrases of
                  one link must not overlap each other, neither on the Russian nor on the English side.
                - Only pair what you are sure of, and leave the rest out. Where the translator changed,
                  dropped or added something, do not force a pair. Never pair the whole passage.
                - Where you can, cover the passage with consecutive phrases, so that most words belong to
                  a phrase.
                - A phrase stays inside one link. A link may have no phrases: "phrases": [].
                - "confidence": "high" if the English phrase clearly says what the Russian phrase says;
                  "medium" if loosely; "low" if you are unsure.
                - The JSON must be syntactically valid. Do not include any explanation outside the JSON object.

                """);
        for (int i = 0; i < units.size(); i++) {
            PhraseUnit unit = units.get(i);
            sb.append("LINK ").append(i + 1).append("\n");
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
