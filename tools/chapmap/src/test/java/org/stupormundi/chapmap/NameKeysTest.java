package org.stupormundi.chapmap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class NameKeysTest {

    @Test
    void russianAndEnglishSpellingsOfANameGiveTheSameKey() {
        assertEquals(NameKeys.skeleton("Пьер"), NameKeys.skeleton("Pierre"));
        assertEquals(NameKeys.skeleton("Пьера"), NameKeys.skeleton("Pierre"));
        assertEquals(NameKeys.skeleton("Болконский"), NameKeys.skeleton("Bolkónski"));
        assertEquals(NameKeys.skeleton("Андрей"), NameKeys.skeleton("Andrew"));
        assertEquals(NameKeys.skeleton("Василий"), NameKeys.skeleton("Vasíli"));
        assertEquals(NameKeys.skeleton("Щербатский"), NameKeys.skeleton("Shcherbátsky"));
        assertEquals(NameKeys.skeleton("Алексей"), NameKeys.skeleton("Alexei"));
    }

    @Test
    void differentNamesGiveDifferentKeys() {
        assertFalse(NameKeys.skeleton("Борис").equals(NameKeys.skeleton("Наташа")));
        assertFalse(NameKeys.skeleton("Pierre").equals(NameKeys.skeleton("Natásha")));
    }

    @Test
    void sentenceInitialWordsAndStopWordsAreSkipped() {
        Map<String, Integer> keys = NameKeys.keys("Then Pierre said to Prince Andrew. Natásha laughed.");
        assertEquals(Map.of(NameKeys.skeleton("Pierre"), 1, NameKeys.skeleton("Andrew"), 1), keys);
    }

    @Test
    void yearsAreKeysAndLowerCaseWordsAreNot() {
        Map<String, Integer> keys = NameKeys.keys("в июле 1805 года, и в 1805 тоже");
        assertEquals(Map.of("#1805", 2), keys);
    }

    @Test
    void aWordAfterAnOpeningDashStartsASentence() {
        assertTrue(NameKeys.keys("— Борис пришел").isEmpty());
        assertEquals(1, NameKeys.keys("— Сказал Борис").size());
    }
}
