package org.stupormundi.link;

import java.util.List;

/**
 * Sentences that say the same thing in both languages: a run of consecutive Russian sentences and a run
 * of consecutive English sentences (indices are 0-based positions in the chunk's sentence lists). One side
 * may be empty when a sentence has no counterpart.
 */
record Group(List<Integer> ru, List<Integer> en, String confidence) {
}
