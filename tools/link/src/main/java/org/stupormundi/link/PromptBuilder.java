package org.stupormundi.link;

import java.util.List;

/** Builds the prompt that asks for the sentence groups of one chunk. */
final class PromptBuilder {

    private PromptBuilder() {
    }

    static String build(List<Sentence> ru, List<Sentence> en) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                You align the sentences of a Russian text with the sentences of its English translation.

                The translator may have merged several Russian sentences into one English sentence, split one
                into several, rearranged clauses, or left something out or added something. Group the
                sentences: each group is a run of consecutive Russian sentences and the run of consecutive
                English sentences that say the same thing.

                Output format (JSON ONLY, no extra text, no comments, no code fences):
                {
                  "groups": [
                    { "ru": [1], "en": [1, 2], "confidence": "high" },
                    { "ru": [2, 3], "en": [3], "confidence": "medium" },
                    { "ru": [4], "en": [], "confidence": "low" }
                  ]
                }

                Rules:
                - Sentences are numbered R1, R2, ... (Russian) and E1, E2, ... (English). In the output use the
                  numbers only (1, 2, ...).
                - Across the groups, in order, every Russian number 1..N appears exactly once in increasing
                  order, and every English number 1..M appears exactly once in increasing order.
                - Make groups as small as the text allows. Prefer one Russian sentence with one English
                  sentence. Merge only when the translation really joins or splits sentences.
                - A sentence with no counterpart goes into a group whose other side is an empty list [].
                - "confidence": "high" if the English clearly says what the Russian says; "medium" if it is the
                  same passage but loosely rendered or rearranged; "low" if you are unsure.
                - A sentence marked with a paragraph number (¶) belongs to that paragraph; groups may cross
                  paragraph breaks only when the content really does.
                - The JSON must be syntactically valid. Do not include any explanation outside the JSON object.

                """);
        appendSentences(sb, "R", "Russian sentences:", ru);
        sb.append("\n");
        appendSentences(sb, "E", "English sentences:", en);
        return sb.toString();
    }

    private static void appendSentences(StringBuilder sb, String prefix, String heading, List<Sentence> sentences) {
        sb.append(heading).append("\n");
        String previousParagraph = null;
        int paragraph = 0;
        for (int i = 0; i < sentences.size(); i++) {
            Sentence s = sentences.get(i);
            if (!s.paragraphId().equals(previousParagraph)) {
                paragraph++;
                previousParagraph = s.paragraphId();
            }
            sb.append(prefix).append(i + 1).append(" ¶").append(paragraph).append(": ").append(s.text()).append("\n");
        }
    }
}
