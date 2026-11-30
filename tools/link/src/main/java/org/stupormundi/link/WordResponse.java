package org.stupormundi.link;

import java.util.List;

/**
 * The model's answer for one batch of phrase links. Numbers are 1-based and relative to the phrase link
 * ("phrase") and to the words of its Russian or English side, as in the prompt.
 */
record WordResponse(List<PhraseAnswer> phrases) {

    /**
     * The words found inside phrase link number {@code phrase}. Each item of {@code words} is
     * {@code [ruFirst, ruLast, enFirst, enLast, "ruText", "enText", "confidence"]}: the word spans and the
     * words of those spans copied out, which the tool uses to check the numbers. (Compact arrays, because
     * there are many of them and the answer is the main cost.)
     */
    record PhraseAnswer(Integer phrase, List<List<Object>> words) {
    }
}
