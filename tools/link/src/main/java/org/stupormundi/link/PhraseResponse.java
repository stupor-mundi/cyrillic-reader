package org.stupormundi.link;

import java.util.List;

/**
 * The model's answer for one batch of sentence links. Numbers are 1-based and relative to the sentence
 * link ("link") and to the words of its Russian or English side, as in the prompt.
 */
record PhraseResponse(List<LinkAnswer> links) {

    /** The phrases found inside sentence link number {@code link}. */
    record LinkAnswer(Integer link, List<RawPhrase> phrases) {
    }

    /**
     * One phrase pair. {@code ru} and {@code en} are [first, last] word numbers; {@code ruText} and
     * {@code enText} are the words of those spans copied out, which the tool uses to check the numbers.
     */
    record RawPhrase(List<Integer> ru, List<Integer> en, String ruText, String enText, String confidence) {
    }
}
