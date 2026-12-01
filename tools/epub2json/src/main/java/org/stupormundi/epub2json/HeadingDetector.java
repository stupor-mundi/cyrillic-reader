package org.stupormundi.epub2json;

import java.util.ArrayList;
import java.util.List;

/** Marks the heading paragraphs of a book with a level and a number, following a {@link Profile}. */
final class HeadingDetector {

    /** Longest title block that is merged into a heading, in characters. */
    private static final int MAX_TITLE_CHARS = 120;

    private HeadingDetector() {
    }

    /**
     * Returns the paragraphs with {@code heading} set where a rule matches or the markup itself says
     * "heading". Blocks merged into a heading (joinNext) are not in the returned list.
     */
    static List<Paragraph> detect(List<Paragraph> paragraphs, Profile profile) {
        List<Paragraph> result = new ArrayList<>(paragraphs.size());
        int i = 0;
        while (i < paragraphs.size()) {
            Paragraph p = paragraphs.get(i);
            result.add(p);
            i++;

            HeadingRule.Match match = HeadingRule.Match.NO;
            HeadingRule rule = null;
            for (HeadingRule candidate : profile.headings) {
                HeadingRule.Match m = candidate.match(p.text);
                if (m.matched()) {
                    match = m;
                    rule = candidate;
                    break;
                }
            }

            if (rule != null) {
                p.heading = new Heading(rule.level, match.number());
                if (rule.joinNext && i < paragraphs.size()) {
                    Paragraph next = paragraphs.get(i);
                    if (canJoin(p, next, rule, profile)) {
                        p.text = p.text + " " + next.text;
                        p.heading.joined = Boolean.TRUE;
                        i++;
                    }
                }
            } else if (p.isStructuralHeading()) {
                p.heading = new Heading(Heading.GENERIC_LEVEL, null);
            }
        }
        return result;
    }

    private static boolean canJoin(Paragraph heading, Paragraph next, HeadingRule rule, Profile profile) {
        if (next.doc != heading.doc || next.text.length() > MAX_TITLE_CHARS || !rule.titleFits(next.text)) {
            return false;
        }
        if (next.isStructuralHeading()) {
            return false;
        }
        for (HeadingRule other : profile.headings) {
            if (other.match(next.text).matched()) {
                return false;
            }
        }
        return true;
    }
}
