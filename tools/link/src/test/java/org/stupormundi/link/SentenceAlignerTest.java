package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SentenceAlignerTest {

    private static final List<Sentence> RU = List.of(new Sentence("ru-1", 0, 1, "Раз два."), new Sentence("ru-1", 2, 3, "Три четыре."));
    private static final List<Sentence> EN = List.of(new Sentence("en-1", 0, 1, "One two."), new Sentence("en-1", 2, 3, "Three four."));

    private static final String GOOD =
            "{\"groups\":[{\"ru\":[1],\"en\":[1],\"confidence\":\"high\"},{\"ru\":[2],\"en\":[2],\"confidence\":\"high\"}]}";
    private static final String BAD = "{\"groups\":[{\"ru\":[1],\"en\":[1],\"confidence\":\"high\"}]}";

    @Test
    void returnsTheGroupsOfAValidAnswer() throws Exception {
        List<Group> groups = new SentenceAligner(prompt -> GOOD).align(RU, EN);
        assertEquals(2, groups.size());
    }

    @Test
    void retriesAnInvalidAnswerWithAStricterMessage() throws Exception {
        List<String> prompts = new ArrayList<>();
        int[] calls = {0};
        LlmClient llm = prompt -> {
            prompts.add(prompt);
            return calls[0]++ < 2 ? BAD : GOOD;
        };
        List<Group> groups = new SentenceAligner(llm).align(RU, EN);
        assertEquals(2, groups.size());
        assertEquals(3, prompts.size());
        assertTrue(prompts.get(1).contains("Your previous output was invalid"));
        assertTrue(prompts.get(2).contains("INVALID OUTPUT"));
    }

    @Test
    void retriesAnUnparseableAnswer() throws Exception {
        int[] calls = {0};
        LlmClient llm = prompt -> calls[0]++ == 0 ? "sorry, no JSON" : GOOD;
        assertEquals(2, new SentenceAligner(llm).align(RU, EN).size());
    }

    @Test
    void givesUpAfterFourAttempts() {
        int[] calls = {0};
        LlmClient llm = prompt -> {
            calls[0]++;
            return BAD;
        };
        assertThrows(IllegalArgumentException.class, () -> new SentenceAligner(llm).align(RU, EN));
        assertEquals(4, calls[0]);
    }

    @Test
    void promptListsNumberedSentencesWithParagraphMarks() {
        String prompt = PromptBuilder.build(RU, EN);
        assertTrue(prompt.contains("R1 ¶1: Раз два."));
        assertTrue(prompt.contains("R2 ¶1: Три четыре."));
        assertTrue(prompt.contains("E2 ¶1: Three four."));
    }
}
