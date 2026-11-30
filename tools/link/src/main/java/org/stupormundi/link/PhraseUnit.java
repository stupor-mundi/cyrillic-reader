package org.stupormundi.link;

import java.util.List;

/**
 * A link of a coarser level (the parent: a sentence link for phrases, a phrase link for words) with the
 * words of both sides, in order, each knowing its paragraph and index.
 */
record PhraseUnit(Link parent, List<Word> ru, List<Word> en) {

    /** Word number {@code index} (0-based) of {@code paragraphId}. */
    record Word(String paragraphId, int index, String text) {
    }
}
