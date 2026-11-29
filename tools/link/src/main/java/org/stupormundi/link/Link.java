package org.stupormundi.link;

import java.util.List;

/**
 * One link between Russian and English text, as written to {@code links.json}.
 *
 * @param chunk       the chunk the link belongs to
 * @param level       granularity: "sentence" (later "phrase", "word")
 * @param score       heuristic 0..1 used to decide whether to show the link; higher is more reliable
 * @param confidence  what the model said: "high", "medium" or "low" (informational)
 * @param lengthRatio English words divided by Russian words in the link (informational)
 * @param ru          the Russian side, one range per paragraph it touches, in reading order
 * @param en          the English side, likewise
 */
record Link(String chunk, String level, double score, String confidence, double lengthRatio,
            List<Range> ru, List<Range> en) {

    /** Words {@code from}..{@code to} (inclusive, 0-based, whitespace-separated) of a paragraph. */
    record Range(String paragraphId, int from, int to) {

        int wordCount() {
            return to - from + 1;
        }
    }
}
