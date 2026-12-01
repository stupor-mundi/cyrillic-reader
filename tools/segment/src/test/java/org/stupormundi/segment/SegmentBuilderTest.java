package org.stupormundi.segment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Characterization tests for {@link SegmentBuilder}. */
class SegmentBuilderTest {

    private static List<Paragraph> paragraphs(String... texts) {
        List<Paragraph> list = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            Paragraph p = new Paragraph();
            p.id = String.format("ru-%06d", i + 1);
            p.cyr = texts[i];
            list.add(p);
        }
        return list;
    }

    @Test
    void buildsOneSegmentPerChapterHeading() {
        List<Segment> segments = SegmentBuilder.build(paragraphs(
                "Глава I", "text a", "text b",
                "Глава II", "text c"));

        assertEquals(2, segments.size());

        Segment first = segments.get(0);
        assertEquals("Глава I", first.title);
        assertEquals("ru-000001", first.startParagraph);
        assertEquals("ru-000002", first.contentStartParagraph);
        assertEquals("ru-000003", first.endParagraph);

        Segment second = segments.get(1);
        assertEquals("Глава II", second.title);
        assertEquals("ru-000004", second.startParagraph);
        assertEquals("ru-000005", second.contentStartParagraph);
        assertEquals("ru-000005", second.endParagraph);
    }

    @Test
    void lastChapterRunsToTheEndOfTheBook() {
        List<Segment> segments = SegmentBuilder.build(paragraphs("Глава I", "a", "b", "c"));
        assertEquals("ru-000004", segments.get(0).endParagraph);
    }

    @Test
    void paragraphsBeforeTheFirstChapterBelongToNoSegment() {
        List<Segment> segments = SegmentBuilder.build(paragraphs("Предисловие", "Глава I", "a"));
        assertEquals(1, segments.size());
        assertEquals("ru-000002", segments.get(0).startParagraph);
    }

    @Test
    void headingDetectionIgnoresCaseAndLeadingWhitespace() {
        List<Segment> segments = SegmentBuilder.build(paragraphs("  ГЛАВА I", "a", "\tглава II", "b"));
        assertEquals(2, segments.size());
    }

    @Test
    void anyParagraphStartingWithGlavaCountsAsAHeading() {
        // Known quirk: the check is a plain prefix test, so "Главарь ..." (gang leader) matches too.
        List<Segment> segments = SegmentBuilder.build(paragraphs("Глава I", "a", "Главарь шайки молчал.", "b"));
        assertEquals(2, segments.size());
    }

    @Test
    void headingFollowedByAnotherHeadingUsesItselfAsContentStart() {
        List<Segment> segments = SegmentBuilder.build(paragraphs("Глава I", "Глава II", "a"));
        assertEquals(2, segments.size());
        assertEquals("ru-000001", segments.get(0).startParagraph);
        assertEquals("ru-000001", segments.get(0).contentStartParagraph);
        assertEquals("ru-000001", segments.get(0).endParagraph);
    }

    @Test
    void headingAsTheFinalParagraphUsesItselfAsContentStart() {
        List<Segment> segments = SegmentBuilder.build(paragraphs("Глава I", "a", "Глава II"));
        Segment last = segments.get(1);
        assertEquals("ru-000003", last.startParagraph);
        assertEquals("ru-000003", last.contentStartParagraph);
        assertEquals("ru-000003", last.endParagraph);
    }

    @Test
    void idAndAudioFileAreNotSetHere() {
        Segment segment = SegmentBuilder.build(paragraphs("Глава I", "a")).get(0);
        assertNull(segment.id);
        assertNull(segment.audioFile);
    }

    @Test
    void throwsWhenThereIsNoChapterHeading() {
        IllegalStateException e = assertThrows(
                IllegalStateException.class, () -> SegmentBuilder.build(paragraphs("a", "b")));
        assertEquals("No chapter markers found (paragraphs starting with 'Глава')", e.getMessage());
    }

    @Test
    void nullTextIsTreatedAsNotAHeading() {
        List<Paragraph> list = paragraphs("Глава I", "a");
        list.get(1).cyr = null;
        assertEquals(1, SegmentBuilder.build(list).size());
    }

    private static Paragraph heading(Paragraph p, String level) {
        p.heading = new Paragraph.Heading();
        p.heading.level = level;
        return p;
    }

    /** Part 1 has chapters I and II, part 2 has chapter I; ru-000001 is a frame heading before everything. */
    private static List<Paragraph> twoParts() {
        List<Paragraph> ps = paragraphs(
                "Рамка", "ЧАСТЬ ПЕРВАЯ.", "I.", "a", "II.", "b", "ЧАСТЬ ВТОРАЯ.", "I.", "c");
        heading(ps.get(0), "heading");
        heading(ps.get(1), "part");
        heading(ps.get(2), "chapter");
        heading(ps.get(4), "chapter");
        heading(ps.get(6), "part");
        heading(ps.get(7), "chapter");
        return ps;
    }

    @Test
    void chaptersComeFromHeadingLevelAndStopAtOuterHeadings() {
        List<Segment> segments = SegmentBuilder.build(twoParts());

        assertEquals(3, segments.size());
        assertEquals("ЧАСТЬ ПЕРВАЯ, I.", segments.get(0).title);
        assertEquals("ru-000003", segments.get(0).startParagraph);
        assertEquals("ru-000004", segments.get(0).endParagraph);
        assertEquals("ЧАСТЬ ПЕРВАЯ, II.", segments.get(1).title);
        // The part 2 heading ends chapter II and belongs to no chapter.
        assertEquals("ru-000006", segments.get(1).endParagraph);
        assertEquals("ЧАСТЬ ВТОРАЯ, I.", segments.get(2).title);
        assertEquals("ru-000009", segments.get(2).endParagraph);
    }

    @Test
    void anotherLevelCanBeChosen() {
        List<Segment> segments = SegmentBuilder.build(twoParts(), "part");

        assertEquals(2, segments.size());
        assertEquals("ЧАСТЬ ПЕРВАЯ.", segments.get(0).title);
        assertEquals("ru-000002", segments.get(0).startParagraph);
        // The second part heading ends the first part.
        assertEquals("ru-000006", segments.get(0).endParagraph);
    }

    @Test
    void anUnspecificHeadingEndsAChapter() {
        List<Paragraph> ps = paragraphs("I.", "a", "Эпилог", "b");
        heading(ps.get(0), "chapter");
        heading(ps.get(2), "heading");

        List<Segment> segments = SegmentBuilder.build(ps);

        assertEquals(1, segments.size());
        assertEquals("I.", segments.get(0).title);
        assertEquals("ru-000002", segments.get(0).endParagraph);
    }

    @Test
    void anUnknownLevelNamesTheLevelsThatExist() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> SegmentBuilder.build(twoParts(), "volume"));
        assertEquals(true, e.getMessage().contains("[heading, part, chapter]"));
    }

    @Test
    void aLevelNeedsHeadingData() {
        assertThrows(IllegalStateException.class,
                () -> SegmentBuilder.build(paragraphs("Глава I", "a"), "chapter"));
    }
}
