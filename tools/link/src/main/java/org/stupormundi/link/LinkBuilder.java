package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;

/** Turns the groups of a chunk into {@link Link}s with word ranges. */
final class LinkBuilder {

    static final String LEVEL_SENTENCE = "sentence";

    private LinkBuilder() {
    }

    /** One sentence-level link per group that has sentences on both sides; other groups give no link. */
    static List<Link> build(String chunkId, List<Sentence> ru, List<Sentence> en, List<Group> groups) {
        List<Link> links = new ArrayList<>();
        for (Group g : groups) {
            if (g.ru().isEmpty() || g.en().isEmpty()) {
                continue;
            }
            List<Link.Range> ruRanges = ranges(ru, g.ru());
            List<Link.Range> enRanges = ranges(en, g.en());
            int ruWords = ruRanges.stream().mapToInt(Link.Range::wordCount).sum();
            int enWords = enRanges.stream().mapToInt(Link.Range::wordCount).sum();
            links.add(new Link(
                    chunkId,
                    LEVEL_SENTENCE,
                    round(Scoring.score(g.confidence(), ruWords, enWords)),
                    g.confidence(),
                    round((double) enWords / ruWords),
                    ruRanges,
                    enRanges));
        }
        return links;
    }

    /** The word ranges of consecutive sentences, one range per paragraph (sentences of one paragraph are joined). */
    static List<Link.Range> ranges(List<Sentence> sentences, List<Integer> indices) {
        List<Link.Range> ranges = new ArrayList<>();
        for (int index : indices) {
            Sentence s = sentences.get(index);
            int last = ranges.size() - 1;
            if (last >= 0 && ranges.get(last).paragraphId().equals(s.paragraphId())) {
                ranges.set(last, new Link.Range(s.paragraphId(), ranges.get(last).from(), s.lastWord()));
            } else {
                ranges.add(new Link.Range(s.paragraphId(), s.firstWord(), s.lastWord()));
            }
        }
        return ranges;
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
