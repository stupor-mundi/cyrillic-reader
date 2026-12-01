package org.stupormundi.epub2json;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Gives every paragraph a {@code kind}, so that front matter, notes and the like are labelled instead of cut.
 *
 * <p>Rules, strongest first: (1) the labels file; (2) a profile {@code documents} rule; (3) an EPUB landmark
 * such as {@code copyright-page} ({@code front} before the first ordinary document, {@code back} after it);
 * (4) a note-like paragraph is a {@code note}; (5) everything before the first heading that a profile rule names
 * is {@code front} (title page, contents list, "exported from ..."); (6) a heading is a {@code heading};
 * (7) the rest is {@code body}.
 */
final class Labeler {

    private static final String NOTE_MARKERS = "\u2191^\u21A9";

    /** EPUB landmark / epub:type words of documents that are not the text of the book. */
    private static final Set<String> NON_BODY_LANDMARKS = Set.of("titlepage", "halftitlepage", "cover",
            "copyright-page", "toc", "colophon", "imprint", "frontmatter", "backmatter", "dedication");

    private Labeler() {
    }

    static List<LabelRange> loadRanges(Path file) throws IOException {
        List<LabelRange> ranges = Arrays.asList(new ObjectMapper().readValue(file.toFile(), LabelRange[].class));
        for (LabelRange range : ranges) {
            Kinds.require(range.kind);
        }
        return ranges;
    }

    static void label(BookSource book, Profile profile, List<LabelRange> overlay) {
        String[] documentKind = documentKinds(book, profile);

        int firstNamedHeading = -1;
        for (int i = 0; i < book.paragraphs.size(); i++) {
            Paragraph p = book.paragraphs.get(i);
            if (documentKind[p.doc] == null && p.heading != null && !Heading.GENERIC_LEVEL.equals(p.heading.level)) {
                firstNamedHeading = i;
                break;
            }
        }

        for (int i = 0; i < book.paragraphs.size(); i++) {
            Paragraph p = book.paragraphs.get(i);
            if (documentKind[p.doc] != null) {
                p.kind = documentKind[p.doc];
            } else if (isNoteLike(p)) {
                p.kind = Kinds.NOTE;
            } else if (firstNamedHeading >= 0 && i < firstNamedHeading) {
                p.kind = Kinds.FRONT;
            } else if (p.heading != null) {
                p.kind = Kinds.HEADING;
            } else {
                p.kind = Kinds.BODY;
            }
        }

        for (LabelRange range : overlay) {
            Kinds.require(range.kind);
            if (range.from < 0 || range.to < range.from || range.to >= book.paragraphs.size()) {
                throw new IllegalArgumentException("Labels range " + range.from + ".." + range.to
                        + " is outside the book (0.." + (book.paragraphs.size() - 1) + ")");
            }
            for (int i = range.from; i <= range.to; i++) {
                book.paragraphs.get(i).kind = range.kind;
            }
        }
    }

    /** The kind forced on each document by a profile rule or a landmark, or null for ordinary documents. */
    private static String[] documentKinds(BookSource book, Profile profile) {
        String[] kinds = new String[book.documents.size()];
        boolean[] landmarkOnly = new boolean[kinds.length];
        for (BookSource.DocumentInfo doc : book.documents) {
            for (DocumentRule rule : profile.documents) {
                if (rule.matches(doc.path)) {
                    kinds[doc.index] = rule.kind;
                    break;
                }
            }
            if (kinds[doc.index] == null && isNonBodyLandmark(doc.landmark)) {
                landmarkOnly[doc.index] = true;
            }
        }

        int firstOrdinary = -1;
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i] == null && !landmarkOnly[i]) {
                firstOrdinary = i;
                break;
            }
        }
        for (int i = 0; i < kinds.length; i++) {
            if (landmarkOnly[i]) {
                kinds[i] = firstOrdinary < 0 || i < firstOrdinary ? Kinds.FRONT : Kinds.BACK;
            }
        }
        return kinds;
    }

    private static boolean isNonBodyLandmark(String landmark) {
        if (landmark == null) {
            return false;
        }
        return Arrays.stream(landmark.trim().split("\\s+")).anyMatch(NON_BODY_LANDMARKS::contains);
    }

    /** A footnote item: starts with a back-arrow marker or is declared a footnote by the EPUB. */
    static boolean isNoteLike(Paragraph p) {
        if (!p.text.isEmpty() && NOTE_MARKERS.indexOf(p.text.charAt(0)) >= 0) {
            return true;
        }
        return p.epubType != null && (p.epubType.contains("footnote") || p.epubType.contains("endnote")
                || p.epubType.contains("rearnote"));
    }
}
