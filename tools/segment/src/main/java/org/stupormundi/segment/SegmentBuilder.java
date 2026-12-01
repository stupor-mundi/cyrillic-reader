package org.stupormundi.segment;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Finds chapter headings in the Russian paragraphs and turns each chapter into a {@link Segment}. */
final class SegmentBuilder {

    private static final String CHAPTER_PREFIX = "глава";

    /** The heading level used when the book has headings and the caller names none. */
    static final String DEFAULT_LEVEL = "chapter";

    /** The level epub2json gives to headings that match no rule. They end a chapter but are not part of titles. */
    private static final String UNSPECIFIC_LEVEL = "heading";

    private SegmentBuilder() {
    }

    /** Like {@link #build(List, String)} with no level given. */
    static List<Segment> build(List<Paragraph> paragraphs) {
        return build(paragraphs, null);
    }

    /**
     * Builds one segment per chapter.
     *
     * <p>If any paragraph carries {@code heading} data, the chapters are the headings of the chosen
     * {@code level} (default {@value #DEFAULT_LEVEL}). A chapter ends before the next heading of that level or
     * of an outer level (one that appears earlier in the book, e.g. a part) or an unspecific "heading", so those
     * headings belong to no chapter. The title of a chapter is its heading text, prefixed by the enclosing outer headings.
     *
     * <p>Otherwise (old {@code ru.json} files) a chapter starts at every paragraph whose text, ignoring leading
     * whitespace and case, starts with "глава", and runs to the paragraph before the next one. {@code level}
     * must be null then.
     *
     * <p>Paragraphs before the first chapter belong to no segment. The segments have no {@code id} and no
     * {@code audioFile} yet.
     *
     * @throws IllegalStateException if there is no chapter heading, or the level does not exist
     */
    static List<Segment> build(List<Paragraph> paragraphs, String level) {
        boolean hasHeadings = paragraphs.stream().anyMatch(p -> p.heading != null && p.heading.level != null);
        if (!hasHeadings) {
            if (level != null) {
                throw new IllegalStateException(
                        "ru.json has no heading data, so --level " + level + " cannot be used");
            }
            return buildByPrefix(paragraphs);
        }
        return buildByHeadings(paragraphs, level == null ? DEFAULT_LEVEL : level);
    }

    private static List<Segment> buildByPrefix(List<Paragraph> paragraphs) {
        List<Integer> starts = new ArrayList<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            String cyr = paragraphs.get(i).cyr;
            String normalized = cyr == null ? "" : cyr.stripLeading().toLowerCase();
            if (normalized.startsWith(CHAPTER_PREFIX)) {
                starts.add(i);
            }
        }
        if (starts.isEmpty()) {
            throw new IllegalStateException("No chapter markers found (paragraphs starting with 'Глава')");
        }

        List<Segment> segments = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) - 1 : paragraphs.size() - 1;
            Segment segment = buildSegment(paragraphs, starts.get(i), end);
            segment.title = Objects.requireNonNullElse(paragraphs.get(starts.get(i)).cyr, "");
            segments.add(segment);
        }
        return segments;
    }

    private static List<Segment> buildByHeadings(List<Paragraph> paragraphs, String level) {
        // Levels in order of first appearance: outer levels (volume, part) come before inner ones (chapter).
        Set<String> levels = new LinkedHashSet<>();
        for (Paragraph p : paragraphs) {
            if (p.heading != null && p.heading.level != null) {
                levels.add(p.heading.level);
            }
        }
        if (!levels.contains(level)) {
            throw new IllegalStateException(
                    "No headings of level '" + level + "' found; levels in ru.json: " + levels + " (use --level)");
        }
        Set<String> outer = new LinkedHashSet<>();
        for (String l : levels) {
            if (l.equals(level)) {
                break;
            }
            if (!UNSPECIFIC_LEVEL.equals(l)) {
                outer.add(l);
            }
        }

        List<Integer> starts = new ArrayList<>();
        List<Integer> boundaries = new ArrayList<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            Paragraph.Heading h = paragraphs.get(i).heading;
            if (h == null || h.level == null) {
                continue;
            }
            if (h.level.equals(level)) {
                starts.add(i);
                boundaries.add(i);
            } else if (outer.contains(h.level) || UNSPECIFIC_LEVEL.equals(h.level)) {
                boundaries.add(i);
            }
        }

        List<Segment> segments = new ArrayList<>();
        for (int start : starts) {
            int next = boundaries.stream().filter(b -> b > start).findFirst().orElse(paragraphs.size());
            Segment segment = buildSegment(paragraphs, start, next - 1);
            segment.title = title(paragraphs, start, outer);
            segments.add(segment);
        }
        return segments;
    }

    /** The heading text, preceded by the most recent heading of each outer level, e.g. "ЧАСТЬ ПЕРВАЯ, I.". */
    private static String title(List<Paragraph> paragraphs, int start, Set<String> outer) {
        List<String> parts = new ArrayList<>();
        for (String outerLevel : outer) {
            for (int i = start - 1; i >= 0; i--) {
                Paragraph.Heading h = paragraphs.get(i).heading;
                if (h != null && outerLevel.equals(h.level)) {
                    parts.add(stripTrailingPeriod(Objects.requireNonNullElse(paragraphs.get(i).cyr, "").strip()));
                    break;
                }
            }
        }
        parts.add(Objects.requireNonNullElse(paragraphs.get(start).cyr, "").strip());
        return String.join(", ", parts);
    }

    private static String stripTrailingPeriod(String text) {
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    }

    private static Segment buildSegment(List<Paragraph> paragraphs, int startIndex, int endIndex) {
        if (endIndex < startIndex) {
            throw new IllegalStateException(
                    "Invalid chapter range: end index before start index for chapter at paragraph index " + startIndex);
        }

        Paragraph start = paragraphs.get(startIndex);
        Paragraph end = paragraphs.get(endIndex);

        Segment segment = new Segment();
        segment.title = Objects.requireNonNullElse(start.cyr, "");
        segment.startParagraph = start.id;
        segment.endParagraph = end.id;
        segment.contentStartParagraph = contentStart(paragraphs, startIndex, endIndex);
        return segment;
    }

    /** The first paragraph after the heading, or the heading itself if the chapter has no content. */
    private static String contentStart(List<Paragraph> paragraphs, int startIndex, int endIndex) {
        Paragraph start = paragraphs.get(startIndex);
        int contentIndex = startIndex + 1;
        if (contentIndex <= endIndex) {
            return paragraphs.get(contentIndex).id;
        }

        if (startIndex == paragraphs.size() - 1) {
            System.err.println("Warning: chapter marker at paragraph '" + start.id + "' is the final paragraph of the book");
        } else {
            System.err.println("Warning: chapter marker at paragraph '" + start.id + "' is immediately followed by another chapter marker");
        }
        return start.id;
    }
}
