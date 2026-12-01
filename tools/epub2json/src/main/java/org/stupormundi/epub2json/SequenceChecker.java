package org.stupormundi.epub2json;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the numbered headings of each level count 1, 2, 3, ... inside their parent level. A gap
 * usually means a heading the profile did not recognise (for example a "Х." typed with a Cyrillic letter).
 */
final class SequenceChecker {

    private SequenceChecker() {
    }

    static List<String> check(List<Paragraph> paragraphs, List<String> levels) {
        List<String> warnings = new ArrayList<>();
        Integer[] last = new Integer[levels.size()];
        String[] lastText = new String[levels.size()];

        for (int index = 0; index < paragraphs.size(); index++) {
            Paragraph p = paragraphs.get(index);
            if (p.heading == null) {
                continue;
            }
            int k = levels.indexOf(p.heading.level);
            if (k < 0) {
                continue;
            }
            String parent = k > 0 && lastText[k - 1] != null ? " under \"" + lastText[k - 1] + "\"" : "";
            for (int j = k + 1; j < last.length; j++) {
                last[j] = null;
                lastText[j] = null;
            }
            lastText[k] = p.text;

            Integer n = p.heading.number;
            if (n == null) {
                continue;
            }
            String where = " (paragraph " + index + ", \"" + shorten(p.text) + "\")";
            if (last[k] == null) {
                if (n != 1) {
                    warnings.add("First " + p.heading.level + parent + " is number " + n + ", not 1" + where);
                }
            } else if (n.equals(last[k])) {
                warnings.add("Duplicate " + p.heading.level + " number " + n + parent + where);
            } else if (n != last[k] + 1) {
                warnings.add("Gap in " + p.heading.level + " numbers" + parent + ": " + last[k] + " is followed by "
                        + n + where);
            }
            last[k] = n;
        }
        return warnings;
    }

    static String shorten(String text) {
        return text.length() <= 40 ? text : text.substring(0, 37) + "...";
    }
}
