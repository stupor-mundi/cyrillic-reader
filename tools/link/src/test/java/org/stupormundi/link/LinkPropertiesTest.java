package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Rules that must hold for any text and any answer of the model, checked on many seeded random ones (plain
 * JUnit, no property-testing library). A failure message names the seed, which reproduces the case exactly.
 */
class LinkPropertiesTest {

    private static final int CASES = 2000;

    /** Pieces that make the splitter's rules matter: terminators, quotes, dashes, initials, abbreviations, numbers. */
    private static final String[] PIECES = {
        "Он", "сказал", "дом", "the", "Mr.", "Ю.", "M.", "т.д.", "см.", "Да.", "Нет!", "Что?", "ну…", "«Что?»", "«Ахти!»",
        "—", "–", "-", "«", "»", "\"", "(", ")", "1.", "2", "Петр", "Иванович,", "«Молчи!»", "...", ".", "?!", "ёж.", "Конец."
    };

    private static final String[] SEPARATORS = {" ", " ", " ", "  ", "\n", "\t", "\u00a0", "\u2003", "\ufeff", " \r\n "};

    private static String randomText(Random random) {
        StringBuilder text = new StringBuilder();
        if (random.nextInt(8) == 0) {
            text.append(SEPARATORS[random.nextInt(SEPARATORS.length)]);
        }
        int pieces = random.nextInt(40);
        for (int i = 0; i < pieces; i++) {
            if (i > 0) {
                text.append(SEPARATORS[random.nextInt(SEPARATORS.length)]);
            }
            text.append(PIECES[random.nextInt(PIECES.length)]);
        }
        if (random.nextInt(8) == 0) {
            text.append(SEPARATORS[random.nextInt(SEPARATORS.length)]);
        }
        return text.toString();
    }

    @Test
    void wordsAreNeverEmptyHaveNoWhitespaceAndSurviveBeingJoinedAgain() {
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            List<String> words = SentenceSplitter.words(randomText(new Random(seed)));

            for (String word : words) {
                assertTrue(!word.isEmpty(), where);
                assertTrue(word.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0xFEFF),
                        where + ": whitespace inside '" + word + "'");
            }
            assertEquals(words, SentenceSplitter.words(String.join(" ", words)), where);
        }
    }

    @Test
    void sentencesCoverEveryWordOnceInOrderForAnyText() {
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            String text = randomText(new Random(seed));
            List<String> words = SentenceSplitter.words(text);

            List<Sentence> sentences = SentenceSplitter.split("p1", text);

            assertEquals(words.isEmpty(), sentences.isEmpty(), where);
            int next = 0;
            List<String> rejoined = new ArrayList<>();
            for (Sentence sentence : sentences) {
                // each sentence starts where the one before ended, has at least one word and lies inside the paragraph
                assertEquals("p1", sentence.paragraphId(), where);
                assertEquals(next, sentence.firstWord(), where + ": gap or overlap");
                assertTrue(sentence.lastWord() >= sentence.firstWord() && sentence.lastWord() < words.size(), where + ": range");
                assertEquals(String.join(" ", words.subList(sentence.firstWord(), sentence.lastWord() + 1)), sentence.text(), where);
                assertEquals(sentence.lastWord() - sentence.firstWord() + 1, sentence.wordCount(), where);
                rejoined.addAll(SentenceSplitter.words(sentence.text()));
                next = sentence.lastWord() + 1;
            }
            assertEquals(words.size(), next, where + ": words left over");
            assertEquals(words, rejoined, where);
        }
    }

    /** The groups of a valid answer: every sentence number once, in order, in runs of 0 to 3. */
    private static List<AlignResponse.RawGroup> validAnswer(Random random, int ruCount, int enCount) {
        List<AlignResponse.RawGroup> groups = new ArrayList<>();
        int ru = 1;
        int en = 1;
        String[] confidences = {"high", "medium", "low"};
        while (ru <= ruCount || en <= enCount) {
            List<Integer> ruRun = new ArrayList<>();
            List<Integer> enRun = new ArrayList<>();
            int ruTake = Math.min(ruCount - ru + 1, random.nextInt(4));
            int enTake = Math.min(enCount - en + 1, random.nextInt(4));
            if (ruTake == 0 && enTake == 0) {
                // no group may be empty: take one from whichever side still has sentences
                if (ru <= ruCount) {
                    ruTake = 1;
                } else {
                    enTake = 1;
                }
            }
            for (int i = 0; i < ruTake; i++) {
                ruRun.add(ru++);
            }
            for (int i = 0; i < enTake; i++) {
                enRun.add(en++);
            }
            groups.add(new AlignResponse.RawGroup(ruRun, enRun, confidences[random.nextInt(3)]));
        }
        return groups;
    }

    @Test
    void aValidAnswerIsAcceptedAndGivesEverySentenceExactlyOnceInOrder() {
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            Random random = new Random(seed);
            int ruCount = random.nextInt(12);
            int enCount = random.nextInt(12);
            if (ruCount + enCount == 0) {
                continue;
            }
            List<AlignResponse.RawGroup> raw = validAnswer(random, ruCount, enCount);

            List<Group> groups = GroupValidator.validate(new AlignResponse(raw), ruCount, enCount);

            assertEquals(raw.size(), groups.size(), where);
            List<Integer> ru = new ArrayList<>();
            List<Integer> en = new ArrayList<>();
            for (int i = 0; i < groups.size(); i++) {
                ru.addAll(groups.get(i).ru());
                en.addAll(groups.get(i).en());
                assertEquals(raw.get(i).confidence(), groups.get(i).confidence(), where);
                assertTrue(!groups.get(i).ru().isEmpty() || !groups.get(i).en().isEmpty(), where + ": empty group");
            }
            assertEquals(range(ruCount), ru, where);   // 0-based, each once, increasing
            assertEquals(range(enCount), en, where);
        }
    }

    @Test
    void anAnswerWithAnySentenceDroppedRepeatedOrOutOfOrderIsRejected() {
        int rejected = 0;
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            Random random = new Random(seed);
            int ruCount = 2 + random.nextInt(10);
            int enCount = 2 + random.nextInt(10);
            List<AlignResponse.RawGroup> raw = validAnswer(random, ruCount, enCount);

            // break one thing: pick a group with a Russian or an English number and damage that number
            List<AlignResponse.RawGroup> broken = new ArrayList<>(raw);
            int victim = random.nextInt(broken.size());
            AlignResponse.RawGroup group = broken.get(victim);
            boolean russian = !group.ru().isEmpty() && (group.en().isEmpty() || random.nextBoolean());
            List<Integer> side = new ArrayList<>(russian ? group.ru() : group.en());
            int at = random.nextInt(side.size());
            switch (random.nextInt(3)) {
                case 0 -> side.remove(at);                          // a sentence dropped
                case 1 -> side.set(at, side.get(at) + 1 + random.nextInt(3)); // a wrong number (skips ahead)
                default -> side.add(at, side.get(at));              // a sentence repeated
            }
            if (side.isEmpty() && (russian ? group.en() : group.ru()).isEmpty()) {
                continue;   // that would be an empty group, rejected for another reason: not what is tested here
            }
            broken.set(victim, russian
                    ? new AlignResponse.RawGroup(side, group.en(), group.confidence())
                    : new AlignResponse.RawGroup(group.ru(), side, group.confidence()));

            assertThrows(IllegalArgumentException.class,
                    () -> GroupValidator.validate(new AlignResponse(broken), ruCount, enCount), where);
            rejected++;
        }
        assertTrue(rejected > CASES / 2, "only " + rejected + " broken answers were tried");
    }

    private static List<Integer> range(int count) {
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            numbers.add(i);
        }
        return numbers;
    }
}
