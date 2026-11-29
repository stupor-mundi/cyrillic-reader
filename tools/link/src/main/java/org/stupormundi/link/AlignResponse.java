package org.stupormundi.link;

import java.util.List;

/** The model's answer for one chunk, as parsed. Sentence numbers are 1-based, as in the prompt. */
record AlignResponse(List<RawGroup> groups) {

    /** One group of the answer; {@code confidence} is "high", "medium" or "low". */
    record RawGroup(List<Integer> ru, List<Integer> en, String confidence) {
    }
}
