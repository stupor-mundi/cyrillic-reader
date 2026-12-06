package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SentenceSplitterTest {

    private static List<String> texts(String paragraph) {
        return SentenceSplitter.split("p", paragraph).stream().map(Sentence::text).toList();
    }

    @Test
    void splitsAtFullStopsFollowedByCapital() {
        assertEquals(List.of("Отец мой служил.", "Мать была дочерью бедного дворянина."),
                texts("Отец мой служил. Мать была дочерью бедного дворянина."));
    }

    @Test
    void doesNotSplitAfterInitialsOrAbbreviations() {
        assertEquals(List.of("Женился на Авдотье Васильевне Ю. Бедного дворянина."),
                texts("Женился на Авдотье Васильевне Ю. Бедного дворянина."));
        assertEquals(List.of("He engaged M. Beaupré, who came from Moscow."), texts("He engaged M. Beaupré, who came from Moscow."));
        assertEquals(List.of("Mr. Smith left."), texts("Mr. Smith left."));
    }

    @Test
    void aLoneDashAtTheEndOfTheParagraphIsNotABoundary() {
        assertEquals(List.of("Он ушёл. —"), texts("Он ушёл. —"));
        assertEquals(List.of("Он ушёл.", "— Да."), texts("Он ушёл. — Да."));
    }

    @Test
    void aLoneOpeningQuoteDoesNotStartASentence() {
        assertEquals(List.of("Он ушёл. « Да."), texts("Он ушёл. « Да."));
    }

    @Test
    void aWordThatIsOnlyClosingQuotesDoesNotEndASentence() {
        assertEquals(List.of("Он » Да."), texts("Он » Да."));
        assertEquals(List.of(), SentenceSplitter.words(null));
        assertEquals(List.of(), SentenceSplitter.words("  "));
    }

    @Test
    void doesNotSplitBeforeLowercaseOrDash() {
        assertEquals(List.of("«Слава богу! — ворчал он про себя»."), texts("«Слава богу! — ворчал он про себя»."));
        assertEquals(List.of("«Что?» — спросил он."), texts("«Что?» — спросил он."));
        assertEquals(List.of("в 17.. году жил он тут."), texts("в 17.. году жил он тут."));
    }

    @Test
    void aDialogueDashDecidesByTheWordAfterIt() {
        // A new speaker: boundary.
        assertEquals(List.of("«Ахти господи! отроду такого греха не бывало!»", "— «Молчи, хрыч! — отвечал я ему»."),
                texts("«Ахти господи! отроду такого греха не бывало!» — «Молчи, хрыч! — отвечал я ему»."));
        assertEquals(List.of("Он молчал.", "— Да, — сказал я."), texts("Он молчал. — Да, — сказал я."));
        // The author's remark after the speech: no boundary.
        assertEquals(List.of("«Как! зачем?» — спросил изумленный Савельич."),
                texts("«Как! зачем?» — спросил изумленный Савельич."));
        assertEquals(List.of("«Должен! — возразил Савельич; — да когда же?»"),
                texts("«Должен! — возразил Савельич; — да когда же?»"));
        // A dash at the very end gives nothing to look at.
        assertEquals(List.of("Конец. —"), texts("Конец. —"));
    }

    @Test
    void splitsAfterClosingQuoteAndBeforeOpeningQuote() {
        assertEquals(List.of("Он сказал: «Иду».", "«Хорошо», — ответил я."),
                texts("Он сказал: «Иду». «Хорошо», — ответил я."));
        assertEquals(List.of("He said \"Go.\"", "\"Fine,\" I said."), texts("He said \"Go.\" \"Fine,\" I said."));
    }

    @Test
    void splitsAfterQuestionExclamationAndEllipsis() {
        assertEquals(List.of("Кто там?", "Это я!", "Ну…", "Хорошо."), texts("Кто там? Это я! Ну… Хорошо."));
        assertEquals(List.of("Ну… хорошо."), texts("Ну… хорошо."));
    }

    @Test
    void wordIndicesFollowTheWhitespaceSplit() {
        List<Sentence> s = SentenceSplitter.split("p", "Один два. Три — четыре пять.");
        assertEquals(2, s.size());
        assertEquals(0, s.get(0).firstWord());
        assertEquals(1, s.get(0).lastWord());
        assertEquals(2, s.get(1).firstWord());
        assertEquals(5, s.get(1).lastWord()); // the lone dash counts as a word
        assertEquals(4, s.get(1).wordCount());
    }

    @Test
    void emptyAndBlankTextGiveNoSentences() {
        assertEquals(0, SentenceSplitter.split("p", "").size());
        assertEquals(0, SentenceSplitter.split("p", "  \n ").size());
        assertEquals(0, SentenceSplitter.split("p", null).size());
    }

    @Test
    void treatsNonBreakingSpaceAsSeparator() {
        assertEquals(List.of("a", "b"), SentenceSplitter.words("a\u00a0b"));
    }

    @Test
    void textWithoutTerminatorIsOneSentence() {
        assertEquals(List.of("Глава I"), texts("Глава I"));
    }
}
