package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ChunkLinkerTest {

    private static final Map<String, Inputs.RuParagraph> RU = Map.of(
            "ru-1", new Inputs.RuParagraph("ru-1", "Глава I"),
            "ru-2", new Inputs.RuParagraph("ru-2", "Раз два. Три четыре пять."));
    private static final Map<String, Inputs.EnParagraph> EN = Map.of(
            "en-1", new Inputs.EnParagraph("en-1", "CHAPTER I."),
            "en-2", new Inputs.EnParagraph("en-2", "One two. Three four five six."));

    private static ChunkLinker linker(LlmClient llm) {
        return new ChunkLinker(new SentenceAligner(llm), RU, EN);
    }

    @Test
    void oneSentenceOnEachSideNeedsNoModelCall() throws Exception {
        int[] calls = {0};
        ChunkLinker.Result r = linker(p -> {
            calls[0]++;
            return "";
        }).link(new Inputs.ChunkEntry("c1", List.of("ru-1"), List.of("en-1")));
        assertEquals(0, calls[0]);
        assertEquals(1, r.links().size());
        assertEquals("high", r.links().get(0).confidence());
        assertEquals(List.of(new Link.Range("ru-1", 0, 1)), r.links().get(0).ru());
    }

    @Test
    void usesTheModelForSeveralSentences() throws Exception {
        String answer = "{\"groups\":[{\"ru\":[1],\"en\":[1],\"confidence\":\"high\"},"
                + "{\"ru\":[2],\"en\":[2],\"confidence\":\"medium\"}]}";
        ChunkLinker.Result r = linker(p -> answer).link(new Inputs.ChunkEntry("c2", List.of("ru-2"), List.of("en-2")));
        assertFalse(r.failed());
        assertEquals(2, r.links().size());
        assertEquals(List.of(new Link.Range("ru-2", 2, 4)), r.links().get(1).ru());
        assertEquals(List.of(new Link.Range("en-2", 2, 5)), r.links().get(1).en());
        assertEquals(5, r.ruWords());
        assertEquals(6, r.enWords());
    }

    @Test
    void aChunkWithoutAValidAnswerGivesNoLinksAndIsMarkedFailed() throws Exception {
        ChunkLinker.Result r = linker(p -> "no").link(new Inputs.ChunkEntry("c2", List.of("ru-2"), List.of("en-2")));
        assertTrue(r.failed());
        assertTrue(r.links().isEmpty());
    }

    @Test
    void aChunkWithoutEnglishGivesNoLinks() throws Exception {
        ChunkLinker.Result r = linker(p -> "").link(new Inputs.ChunkEntry("c3", List.of("ru-2"), List.of()));
        assertFalse(r.failed());
        assertTrue(r.links().isEmpty());
    }
}
