package org.stupormundi.chapmap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests on a made-up book: six chapters of 25 paragraphs whose characters change from chapter to chapter. */
class ChapterMatcherTest {

    private static final String[][] NAMES = {
        {"Борис", "Boris"}, {"Иван", "Ivan"}, {"Дмитрий", "Dmitri"}, {"Сергей", "Sergei"},
        {"Николай", "Nikolai"}, {"Ольга", "Olga"}, {"Федор", "Fedor"}, {"Григорий", "Grigori"},
        {"Василий", "Vasili"}, {"Павел", "Pavel"}, {"Михаил", "Mikhail"}, {"Кирилл", "Kirill"},
        {"Леонид", "Leonid"}, {"Валентин", "Valentin"}, {"Роман", "Roman"}, {"Тимофей", "Timofei"},
        {"Захар", "Zakhar"}, {"Прохор", "Prokhor"}, {"Алексей", "Alexei"}};

    private static final int PER_CHAPTER = 25;

    private static String[] cast(int chapter, int j) {
        return NAMES[(chapter * 3 + j % 5) % NAMES.length];
    }

    private static String russian(int chapter, int i) {
        return "Тогда " + cast(chapter, i)[0] + " сказал " + cast(chapter, i + 2)[0]
                + " о дороге, и все пошли дальше по длинной дороге к дому " + "и снова и снова ".repeat(i % 6);
    }

    private static String english(int chapter, int i) {
        return "Then " + cast(chapter, i)[1] + " told " + cast(chapter, i + 2)[1]
                + " about the road, and everyone went on along the long road home " + "and again and again ".repeat(i % 6);
    }

    /** Russian book: a heading before each chapter. */
    private static List<Para> russianBook(int chapters) {
        List<Para> book = new ArrayList<>();
        for (int c = 0; c < chapters; c++) {
            book.add(new Para("ru-h" + c, "Глава " + (c + 1), "chapter"));
            for (int i = 0; i < PER_CHAPTER; i++) {
                book.add(new Para("ru-" + c + "-" + i, russian(c, i), null));
            }
        }
        return book;
    }

    /**
     * English book of the same paragraphs. {@code headingBefore(chapter, paragraph)} says where the English
     * puts a chapter heading (before the given paragraph), so the cuts can differ from the Russian ones.
     */
    private static List<Para> englishBook(int chapters, java.util.function.BiPredicate<Integer, Integer> headingBefore) {
        List<Para> book = new ArrayList<>();
        int n = 0;
        for (int c = 0; c < chapters; c++) {
            for (int i = 0; i < PER_CHAPTER; i++) {
                if (headingBefore.test(c, i)) {
                    book.add(new Para("en-h" + n, "CHAPTER " + (++n), "chapter"));
                }
                book.add(new Para("en-" + c + "-" + i, english(c, i), null));
            }
        }
        return book;
    }

    private static int indexOf(List<Para> book, String id) {
        for (int i = 0; i < book.size(); i++) {
            if (book.get(i).id().equals(id)) {
                return i;
            }
        }
        throw new AssertionError(id);
    }

    @Test
    void findsTheStartsWhenTheCutsAreTheSame() {
        List<Para> ru = russianBook(6);
        List<Para> en = englishBook(6, (c, i) -> i == 0);

        ChapterMatcher.Result result = ChapterMatcher.match(ru, en, "chapter", 0);

        assertEquals(6, result.matches().size());
        for (int c = 0; c < 6; c++) {
            ChapterMatcher.Match m = result.matches().get(c);
            assertTrue(m.found(), "chapter " + c);
            assertEquals("en-h" + c, en.get(m.enIndex()).id(), "chapter " + c);
        }
        assertEquals(1.1, result.ratio(), 0.1);
    }

    @Test
    void copesWithAnEnglishCutThatTheRussianDoesNotHave() {
        List<Para> ru = russianBook(6);
        // English: no heading before chapter 4, and an extra heading in the middle of chapter 2.
        List<Para> en = englishBook(6, (c, i) -> (i == 0 && c != 3) || (c == 1 && i == 12));

        ChapterMatcher.Result result = ChapterMatcher.match(ru, en, "chapter", 0);

        int truth = indexOf(en, "en-3-0");
        ChapterMatcher.Match fourth = result.matches().get(3);
        assertTrue(fourth.found());
        assertTrue(Math.abs(fourth.enIndex() - truth) <= 3, "found " + fourth.enIndex() + ", expected " + truth);
        assertFalse(fourth.snapped());
        // The others are still found at their headings, in order.
        int previous = -1;
        for (int c = 0; c < 6; c++) {
            ChapterMatcher.Match m = result.matches().get(c);
            assertTrue(m.found(), "chapter " + c);
            assertTrue(m.enIndex() > previous);
            previous = m.enIndex();
            if (c != 3 && c != 2 && c != 1) {
                int expected = indexOf(en, "en-" + c + "-0") - 1;
                assertEquals(expected, m.enIndex(), "chapter " + c);
            }
        }
    }

    @Test
    void chaptersBeyondTheEndOfAPartialEnglishAreNotFound() {
        List<Para> ru = russianBook(6);
        // The English has only the first four chapters.
        List<Para> en = englishBook(4, (c, i) -> i == 0);

        List<ChapterMatcher.Match> matches = ChapterMatcher.match(ru, en, "chapter", 0).matches();

        for (int c = 0; c < 4; c++) {
            assertTrue(matches.get(c).found(), "chapter " + c);
        }
        assertFalse(matches.get(5).found());
    }

    @Test
    void anExplicitRatioIsUsed() {
        ChapterMatcher.Result result = ChapterMatcher.match(
                russianBook(4), englishBook(4, (c, i) -> i == 0), "chapter", 1.2);
        assertEquals(1.2, result.ratio(), 1e-9);
    }

    @Test
    void aMissingLevelIsAnError() {
        assertThrows(IllegalStateException.class,
                () -> ChapterMatcher.match(russianBook(3), englishBook(3, (c, i) -> i == 0), "part", 0));
    }

    @Test
    void pairFitPrefersMatchingLengthAndShape() {
        double good = ChapterMatcher.pairFit("— Да, сказал он.", "“Yes,” he said.", 1.0);
        double wrongShape = ChapterMatcher.pairFit("— Да, сказал он.", "He said yes.", 1.0);
        double wrongLength = ChapterMatcher.pairFit("— Да, сказал он.", "“" + "Yes ".repeat(60), 1.0);
        assertTrue(good > wrongShape);
        assertTrue(good > wrongLength);
    }
}
