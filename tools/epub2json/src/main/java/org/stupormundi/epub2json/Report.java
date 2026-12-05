package org.stupormundi.epub2json;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Human-readable reports: a short summary of what was found, and a longer census for choosing a profile. */
final class Report {

    private static final Pattern ROMAN_LOOKING = Pattern.compile("^[IVXLCDMivxlcdm\u0406\u0425\u0421\u041C\u0474]+[.)]?$");
    private static final Pattern SEPARATOR = Pattern.compile("^[-\u2014\u2013_*\u00B7.\\s]{3,}$");
    private static final int LIST_LIMIT = 12;

    private Report() {
    }

    /** Counts, the outline of the numbered headings, and the number warnings. */
    static void summary(BookSource book, Profile profile, List<String> warnings, PrintStream out) {
        long chars = book.paragraphs.stream().mapToLong(p -> p.text.length()).sum();
        out.println("Title:      " + (book.title != null ? book.title : "-") + (book.creator != null ? " (" + book.creator + ")" : ""));
        out.println("Language:   " + (book.language != null ? book.language : "-"));
        out.println("Sources:    " + String.join(", ", book.sources));
        out.println("Documents:  " + book.documents.size());
        out.println("Paragraphs: " + book.paragraphs.size() + " (" + chars + " characters)");
        out.println("Labels:     " + labelCounts(book));
        long refs = book.paragraphs.stream().filter(p -> p.refs != null).mapToLong(p -> p.refs).sum();
        out.println("Note references removed from the text: " + refs);
        long linked = book.paragraphs.stream().filter(p -> p.noteRefs != null)
                .flatMap(p -> p.noteRefs.stream()).filter(r -> r.note != null).count();
        long toNotes = book.paragraphs.stream().filter(p -> p.noteRefs != null).flatMap(p -> p.noteRefs.stream())
                .filter(r -> r.note != null && Kinds.NOTE.equals(book.paragraphs.get(r.note).kind)).count();
        long noteParagraphs = book.paragraphs.stream().filter(p -> Kinds.NOTE.equals(p.kind)).count();
        out.println("  linked to a paragraph: " + linked + " (to a paragraph labelled note: " + toNotes + "); "
                + "paragraphs labelled note: " + noteParagraphs);

        out.println();
        out.println("Outline:");
        outline(book.paragraphs, profile.effectiveLevels(), out);

        long generic = book.paragraphs.stream()
                .filter(p -> p.heading != null && Heading.GENERIC_LEVEL.equals(p.heading.level)).count();
        if (generic > 0) {
            out.println("  (" + generic + " more headings marked by the markup but not named by the profile)");
        }

        out.println();
        if (warnings.isEmpty()) {
            out.println("Checks: heading numbers are consecutive.");
        } else {
            out.println("Warnings (" + warnings.size() + "):");
            warnings.forEach(w -> out.println("  " + w));
        }
    }

    private static String labelCounts(BookSource book) {
        StringBuilder sb = new StringBuilder();
        for (String kind : Kinds.ALL) {
            long n = book.paragraphs.stream().filter(p -> kind.equals(p.kind)).count();
            if (n > 0) {
                sb.append(sb.length() > 0 ? ", " : "").append(kind).append(' ').append(n);
            }
        }
        return sb.toString();
    }

    private static void outline(List<Paragraph> paragraphs, List<String> levels, PrintStream out) {
        if (levels.isEmpty()) {
            out.println("  (the profile names no heading levels)");
            return;
        }
        String innermost = levels.get(levels.size() - 1);
        int count = 0;
        Integer first = null;
        Integer last = null;
        for (Paragraph p : paragraphs) {
            if (p.heading == null || !levels.contains(p.heading.level)) {
                continue;
            }
            if (p.heading.level.equals(innermost)) {
                count++;
                if (p.heading.number != null) {
                    first = first == null ? p.heading.number : first;
                    last = p.heading.number;
                }
                continue;
            }
            count = flushRun(innermost, count, first, last, out);
            first = null;
            last = null;
            String indent = "  ".repeat(1 + levels.indexOf(p.heading.level));
            out.println(indent + p.heading.level + ": " + SequenceChecker.shorten(p.text));
        }
        flushRun(innermost, count, first, last, out);
    }

    private static int flushRun(String level, int count, Integer first, Integer last, PrintStream out) {
        if (count > 0) {
            String range = first != null ? " numbered " + first + ".." + last : "";
            out.println("      " + count + " x " + level + range);
        }
        return 0;
    }

    /** Everything needed to write a profile: sizes, markup signals, heading candidates, notes, leftovers. */
    static void census(BookSource book, PrintStream out) {
        out.println();
        out.println("== Documents ==");
        long[] blocks = new long[book.documents.size()];
        long[] chars = new long[book.documents.size()];
        for (Paragraph p : book.paragraphs) {
            blocks[p.doc]++;
            chars[p.doc] += p.text.length();
        }
        for (BookSource.DocumentInfo d : book.documents) {
            out.printf("%3d %-45s %6d blocks %8d chars  %s%s%n", d.index, d.path, blocks[d.index], chars[d.index],
                    d.landmark != null ? "[" + d.landmark + "] " : "", d.title != null ? d.title : "");
        }

        out.println();
        out.println("== Markup signals (tag | class | role) ==");
        Map<String, Integer> signals = new LinkedHashMap<>();
        Map<String, String> samples = new LinkedHashMap<>();
        for (Paragraph p : book.paragraphs) {
            String key = (p.tag != null ? p.tag : "-") + " | " + (p.cssClass != null ? p.cssClass : "-") + " | " + (p.role != null ? p.role : "-");
            signals.merge(key, 1, Integer::sum);
            samples.putIfAbsent(key, SequenceChecker.shorten(p.text));
        }
        signals.entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .limit(LIST_LIMIT)
                .forEach(e -> out.printf("%6d  %-50s e.g. \"%s\"%n", e.getValue(), e.getKey(), samples.get(e.getKey())));

        out.println();
        out.println("== Headings found ==");
        List<Integer> headingIndexes = new ArrayList<>();
        for (int i = 0; i < book.paragraphs.size(); i++) {
            if (book.paragraphs.get(i).heading != null) {
                headingIndexes.add(i);
            }
        }
        out.println(headingIndexes.size() + " headings");
        for (int i = 0; i < Math.min(headingIndexes.size(), 40); i++) {
            int index = headingIndexes.get(i);
            Paragraph p = book.paragraphs.get(index);
            out.printf("%6d  %-8s %-4s %s%s%n", index, p.heading.level,
                    p.heading.number != null ? p.heading.number : "", SequenceChecker.shorten(p.text),
                    Boolean.TRUE.equals(p.heading.joined) ? "  (joined)" : "");
        }
        if (headingIndexes.size() > 40) {
            out.println("        ... " + (headingIndexes.size() - 40) + " more");
        }

        out.println();
        out.println("== Short Roman-looking blocks that are not headings (a missed chapter heading?) ==");
        List<String> missed = new ArrayList<>();
        for (int i = 0; i < book.paragraphs.size(); i++) {
            Paragraph p = book.paragraphs.get(i);
            if (p.heading == null && p.text.length() <= 12 && ROMAN_LOOKING.matcher(p.text).matches()) {
                missed.add(i + ": \"" + p.text + "\"");
            }
        }
        listOrNone(missed, out);

        out.println();
        out.println("== Runs of note-like blocks (start with a back-arrow or are footnote items) ==");
        List<String> runs = new ArrayList<>();
        int runStart = -1;
        for (int i = 0; i <= book.paragraphs.size(); i++) {
            boolean noteLike = i < book.paragraphs.size() && Labeler.isNoteLike(book.paragraphs.get(i));
            if (noteLike && runStart < 0) {
                runStart = i;
            } else if (!noteLike && runStart >= 0) {
                if (i - runStart >= 2) {
                    Paragraph first = book.paragraphs.get(runStart);
                    runs.add("paragraphs " + runStart + ".." + (i - 1) + " (" + (i - runStart) + ") in document "
                            + first.doc + ", first: \"" + SequenceChecker.shorten(first.text) + "\"");
                }
                runStart = -1;
            }
        }
        listOrNone(runs, out);

        out.println();
        out.println("== First block of each document, when repeated in several documents ==");
        Map<String, Integer> firsts = new LinkedHashMap<>();
        boolean[] seen = new boolean[book.documents.size()];
        for (Paragraph p : book.paragraphs) {
            if (!seen[p.doc]) {
                seen[p.doc] = true;
                firsts.merge(p.text, 1, Integer::sum);
            }
        }
        List<String> repeated = new ArrayList<>();
        firsts.forEach((text, n) -> {
            if (n >= 3) {
                repeated.add(n + " x \"" + SequenceChecker.shorten(text) + "\"");
            }
        });
        listOrNone(repeated, out);

        out.println();
        out.println("== Label ranges other than body (paragraph indexes; fix with --labels) ==");
        List<String> ranges = new ArrayList<>();
        int start = 0;
        for (int i = 1; i <= book.paragraphs.size(); i++) {
            if (i == book.paragraphs.size() || !book.paragraphs.get(i).kind.equals(book.paragraphs.get(start).kind)) {
                Paragraph first = book.paragraphs.get(start);
                if (!Kinds.BODY.equals(first.kind)) {
                    ranges.add(String.format("%d..%d %-7s %s", start, i - 1, first.kind, SequenceChecker.shorten(first.text)));
                }
                start = i;
            }
        }
        listOrNone(ranges, out);

        out.println();
        out.println("== Separator-like blocks ==");
        Map<String, Integer> separators = new LinkedHashMap<>();
        for (Paragraph p : book.paragraphs) {
            if (SEPARATOR.matcher(p.text).matches()) {
                separators.merge(p.text, 1, Integer::sum);
            }
        }
        List<String> separatorLines = new ArrayList<>();
        separators.forEach((text, n) -> separatorLines.add(n + " x \"" + text + "\""));
        listOrNone(separatorLines, out);
    }

    private static void listOrNone(List<String> lines, PrintStream out) {
        if (lines.isEmpty()) {
            out.println("none");
            return;
        }
        lines.stream().limit(LIST_LIMIT).forEach(l -> out.println("  " + l));
        if (lines.size() > LIST_LIMIT) {
            out.println("  ... " + (lines.size() - LIST_LIMIT) + " more");
        }
    }
}
