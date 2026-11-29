package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class LinkBuilderTest {

    private static final List<Sentence> RU = List.of(
            new Sentence("ru-1", 0, 4, "a"), new Sentence("ru-1", 5, 9, "b"), new Sentence("ru-2", 0, 3, "c"));
    private static final List<Sentence> EN = List.of(
            new Sentence("en-1", 0, 5, "x"), new Sentence("en-1", 6, 11, "y"), new Sentence("en-1", 12, 15, "z"));

    @Test
    void joinsSentencesOfOneParagraphIntoOneRange() {
        List<Link> links = LinkBuilder.build("c1", RU, EN, List.of(new Group(List.of(0, 1), List.of(0), "high")));
        assertEquals(1, links.size());
        Link l = links.get(0);
        assertEquals("c1", l.chunk());
        assertEquals("sentence", l.level());
        assertEquals(List.of(new Link.Range("ru-1", 0, 9)), l.ru());
        assertEquals(List.of(new Link.Range("en-1", 0, 5)), l.en());
        assertEquals(10.0 / 6.0 > 0 ? Math.round(6.0 / 10.0 * 1000) / 1000.0 : 0, l.lengthRatio(), 1e-9);
    }

    @Test
    void aGroupAcrossParagraphsHasOneRangePerParagraph() {
        List<Link> links = LinkBuilder.build("c1", RU, EN, List.of(new Group(List.of(1, 2), List.of(1, 2), "medium")));
        assertEquals(List.of(new Link.Range("ru-1", 5, 9), new Link.Range("ru-2", 0, 3)), links.get(0).ru());
        assertEquals(List.of(new Link.Range("en-1", 6, 15)), links.get(0).en());
    }

    @Test
    void groupsWithAnEmptySideGiveNoLink() {
        List<Link> links = LinkBuilder.build("c1", RU, EN, List.of(
                new Group(List.of(0), List.of(), "low"),
                new Group(List.of(1), List.of(0), "high"),
                new Group(List.of(2), List.of(), "low")));
        assertEquals(1, links.size());
        assertEquals(List.of(new Link.Range("ru-1", 5, 9)), links.get(0).ru());
    }

    @Test
    void scoreAndConfidenceAreCarriedOver() {
        Link l = LinkBuilder.build("c1", RU, EN, List.of(new Group(List.of(0), List.of(0), "medium"))).get(0);
        assertEquals("medium", l.confidence());
        assertEquals(Math.round(Scoring.score("medium", 5, 6) * 1000) / 1000.0, l.score(), 1e-9);
    }
}
