package org.stupormundi.align;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic text and times only; nothing here is derived from real audio. */
class WordTimerTest {

    private static List<CueWord> heard(Object... textAndStart) {
        List<CueWord> list = new ArrayList<>();
        for (int i = 0; i < textAndStart.length; i += 2) {
            CueWord w = new CueWord();
            w.text = (String) textAndStart[i];
            w.start = ((Number) textAndStart[i + 1]).doubleValue();
            w.end = w.start + 0.4;
            list.add(w);
        }
        return list;
    }

    @Test
    void spansSplitLikeTheRenderer() {
        assertArrayEquals(new String[] {"—", "Да", "нет"}, WordTimer.spans("  — Да   нет \n"));
        assertEquals(0, WordTimer.spans("").length);
        assertEquals(0, WordTimer.spans(null).length);
    }

    @Test
    void identicalWordsGetTheirOwnTimes() {
        double[] t = WordTimer.wordStarts("мама мыла раму", heard("мама", 1.0, "мыла", 2.0, "раму", 3.0), 1.0, 3.4);
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, t, 1e-9);
    }

    @Test
    void aStandaloneDashDoesNotShiftTheFollowingWords() {
        // The dash is a span but is never spoken; the words after it must keep their own times.
        double[] t = WordTimer.wordStarts("— Да нет сказал он", heard("да", 5.0, "нет", 6.0, "сказал", 7.0, "он", 8.0), 5.0, 8.4);
        assertEquals(5, t.length);
        assertEquals(5.0, t[1], 1e-9);
        assertEquals(6.0, t[2], 1e-9);
        assertEquals(7.0, t[3], 1e-9);
        assertEquals(8.0, t[4], 1e-9);
        assertTrue(t[0] >= 5.0 && t[0] <= 5.0 + 1e-9, "dash sits at the cue start");
    }

    @Test
    void aDashInTheMiddleTakesTheTimeOfTheNextWord() {
        double[] t = WordTimer.wordStarts("он сказал — да", heard("он", 1.0, "сказал", 2.0, "да", 3.0), 1.0, 3.4);
        assertEquals(3.0, t[2], 1e-9);
        assertEquals(3.0, t[3], 1e-9);
    }

    @Test
    void aWordTheTranscriptDroppedIsInterpolatedBetweenItsNeighbours() {
        double[] t = WordTimer.wordStarts("аааа бббб вввв", heard("аааа", 1.0, "вввв", 3.0), 1.0, 3.4);
        assertEquals(1.0, t[0], 1e-9);
        assertEquals(2.0, t[1], 1e-9);
        assertEquals(3.0, t[2], 1e-9);
    }

    @Test
    void extraTranscriptWordsDoNotShiftTheRest() {
        double[] t = WordTimer.wordStarts("мама мыла раму",
                heard("мама", 1.0, "вдруг", 1.5, "мыла", 2.0, "раму", 3.0), 1.0, 3.4);
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, t, 1e-9);
    }

    @Test
    void yoAndSpellingVariantsStillAlign() {
        double[] t = WordTimer.wordStarts("всё Кузьмич пришёл", heard("все", 1.0, "Кузмич", 2.0, "пришел", 3.0), 1.0, 3.4);
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, t, 1e-9);
    }

    @Test
    void leadingWordsTheTranscriptDroppedSitBetweenTheCueStartAndTheFirstHeardWord() {
        double[] t = WordTimer.wordStarts("лишнее начало мама мыла", heard("мама", 4.0, "мыла", 5.0), 4.0, 5.4);
        assertEquals(4.0, t[0], 1e-9);
        assertEquals(4.0, t[1], 1e-9);
        assertEquals(4.0, t[2], 1e-9);
        assertEquals(5.0, t[3], 1e-9);
    }

    @Test
    void trailingWordsRunUpToTheCueEnd() {
        double[] t = WordTimer.wordStarts("мама мыла раму тихо", heard("мама", 1.0, "мыла", 2.0), 1.0, 4.0);
        assertEquals(1.0, t[0], 1e-9);
        assertEquals(2.0, t[1], 1e-9);
        assertTrue(t[2] > 2.0 && t[2] < 4.0);
        assertTrue(t[3] > t[2] && t[3] <= 4.0);
    }

    @Test
    void timesNeverDecreaseEvenIfTheTranscriptIsOutOfOrder() {
        double[] t = WordTimer.wordStarts("аааа бббб вввв", heard("аааа", 3.0, "бббб", 2.0, "вввв", 4.0), 2.0, 4.4);
        for (int i = 1; i < t.length; i++) {
            assertTrue(t[i] >= t[i - 1]);
        }
    }

    @Test
    void noTranscriptMatchSpreadsTheWordsAcrossTheCue() {
        double[] t = WordTimer.wordStarts("аааа бббб", heard("яяяя", 1.0, "ююююю", 2.0), 1.0, 3.0);
        assertEquals(1.0, t[0], 1e-9);
        assertTrue(t[1] > 1.0 && t[1] < 3.0);
    }

    @Test
    void emptyParagraphGivesNoTimes() {
        assertEquals(0, WordTimer.wordStarts("", heard("да", 1.0), 1.0, 2.0).length);
    }

    @Test
    void shortWordsOnlyAlignWhenEqual() {
        // "и" must not be paired with a different short word.
        int[] a = WordTimer.align(new String[] {"и", "он"}, new String[] {"в", "ты"});
        assertArrayEquals(new int[] {-1, -1}, a);
    }

    @Test
    void alignPrefersExactOverFuzzyPairs() {
        int[] a = WordTimer.align(new String[] {"савельич"}, new String[] {"савельича", "савельич"});
        assertArrayEquals(new int[] {1}, a);
    }

    @Test
    void refusesToBuildAnAlignmentTableThatWouldNotFitInMemory() {
        org.junit.jupiter.api.Assertions.assertThrows(AlignException.class,
                () -> WordTimer.align(new String[10_000], new String[10_000]));
    }

    // ---- fuzzy pairing: how many letters a word may differ by ----
    //
    // Two different words pair up when they have at least 4 letters and their edit distance (substitution,
    // insertion or deletion of a letter) is at most min(3, (length of the longer + 3) / 4): 1 up to 4 letters,
    // 2 for 5-8, 3 for 9 and more. An exact pair scores 2, a fuzzy pair 1, no pair 0. These tests pin the
    // distance down at the edge of each limit.

    private static int pairScore(String a, String b) {
        return WordTimer.score(new String[] {a}, new String[] {b});
    }

    @Test
    void fourLetterWordsPairWithOneDifferentLetterButNotTwo() {
        assertEquals(1, pairScore("доба", "дома"));
        assertEquals(0, pairScore("доба", "дому"));
        assertEquals(0, pairScore("абвг", "жзик"));
    }

    @Test
    void aMismatchInTheLastLetterStillCountsAsOneDifference() {
        // The distance is only known once the last row is done; the early exit must not give up on it.
        assertEquals(1, pairScore("абвг", "абвд"));
    }

    @Test
    void fiveToEightLetterWordsAllowTwoDifferences() {
        assertEquals(1, pairScore("абвгдежз", "абвгдеыы"));
        assertEquals(0, pairScore("абвгдежз", "абвгдыыы"));
        assertEquals(1, pairScore("абвгд", "абвжз"));
        assertEquals(0, pairScore("абвгд", "абжзи"));
    }

    @Test
    void nineOrMoreLetterWordsAllowThreeDifferences() {
        assertEquals(1, pairScore("абвгдежзик", "абвгдежыыы"));
        assertEquals(0, pairScore("абвгдежзик", "абвгдеыыыы"));
        // Never more than three, however long the words are.
        assertEquals(0, pairScore("абвгдежзиклмнопр", "абвгдежзиклмыыыы"));
    }

    @Test
    void insertedAndDroppedLettersCountAsOneDifferenceEach() {
        assertEquals(1, pairScore("абвгдежз", "абвгдеж"));
        assertEquals(1, pairScore("абвгдежз", "абвгде"));
        assertEquals(0, pairScore("абвгдежз", "абвгд"));
        assertEquals(1, pairScore("абвгдеж", "абвгд"));
        assertEquals(0, pairScore("абвгд", "абвгдежз"));
    }

    @Test
    void twoSwappedLettersAreTwoDifferences() {
        assertEquals(1, pairScore("абвгдежз", "абвгдезж"));
        assertEquals(0, pairScore("абвг", "абгв"));
    }

    @Test
    void anExactPairScoresMoreThanAFuzzyOneAndAShortOneNeedsToBeExact() {
        assertEquals(2, pairScore("абвг", "абвг"));
        assertEquals(2, pairScore("мир", "мир"));
        assertEquals(0, pairScore("мир", "мор"));
        assertEquals(0, pairScore("", "абвг"));
    }

    /** The edit distance by the textbook full table, to compare the fast version against. */
    private static int referenceDistance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
            }
        }
        return d[a.length()][b.length()];
    }

    /** A word with up to {@code edits} random substitutions, insertions and deletions applied. */
    private static String edited(String word, int edits, java.util.Random random, String alphabet) {
        StringBuilder s = new StringBuilder(word);
        for (int k = 0; k < edits; k++) {
            int kind = random.nextInt(3);
            char c = alphabet.charAt(random.nextInt(alphabet.length()));
            if (kind == 0 && s.length() > 0) {
                s.setCharAt(random.nextInt(s.length()), c);
            } else if (kind == 1) {
                s.insert(random.nextInt(s.length() + 1), c);
            } else if (s.length() > 0) {
                s.deleteCharAt(random.nextInt(s.length()));
            }
        }
        return s.toString();
    }

    @Test
    void pairingAgreesWithTheTextbookEditDistanceOnManyRandomWordPairs() {
        java.util.Random random = new java.util.Random(20261206L);
        String alphabet = "абвг"; // few letters, so that near misses are common
        for (int n = 0; n < 20_000; n++) {
            StringBuilder word = new StringBuilder();
            int length = 1 + random.nextInt(14);
            for (int i = 0; i < length; i++) {
                word.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String a = word.toString();
            String b = edited(a, random.nextInt(6), random, alphabet);

            int expected;
            if (a.isEmpty() || b.isEmpty()) {
                expected = 0;
            } else if (a.equals(b)) {
                expected = 2;
            } else if (Math.min(a.length(), b.length()) < 4) {
                expected = 0;
            } else {
                int allowed = Math.min(3, (Math.max(a.length(), b.length()) + 3) / 4);
                expected = referenceDistance(a, b) <= allowed ? 1 : 0;
            }
            assertEquals(expected, pairScore(a, b), "\"" + a + "\" and \"" + b + "\"");
        }
    }
}
