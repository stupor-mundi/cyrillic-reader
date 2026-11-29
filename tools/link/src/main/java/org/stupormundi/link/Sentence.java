package org.stupormundi.link;

/**
 * A sentence of one paragraph. {@code firstWord} and {@code lastWord} are inclusive indices into the
 * paragraph's whitespace-separated words, the same split the web reader uses for its word spans.
 */
record Sentence(String paragraphId, int firstWord, int lastWord, String text) {

    int wordCount() {
        return lastWord - firstWord + 1;
    }
}
