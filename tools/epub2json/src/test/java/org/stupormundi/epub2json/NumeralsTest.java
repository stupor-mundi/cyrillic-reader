package org.stupormundi.epub2json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NumeralsTest {

    @Test
    void parsesRomanNumerals() {
        assertEquals(1, Numerals.parseRoman("I."));
        assertEquals(9, Numerals.parseRoman("IX"));
        assertEquals(14, Numerals.parseRoman("XIV."));
        assertEquals(25, Numerals.parseRoman("XXV"));
        assertEquals(49, Numerals.parseRoman("XLIX"));
    }

    @Test
    void foldsCyrillicLookalikes() {
        // U+0425 is the Cyrillic letter Х, not the Latin X.
        assertEquals(10, Numerals.parseRoman("\u0425."));
        assertEquals(19, Numerals.parseRoman("\u0425IX."));
        assertEquals(1, Numerals.parseRoman("\u0406"));
    }

    @Test
    void rejectsNonNumerals() {
        assertNull(Numerals.parseRoman("Mix"));
        assertNull(Numerals.parseRoman("IIII"));
        assertNull(Numerals.parseRoman("ЧАСТЬ"));
        assertNull(Numerals.parseRoman(""));
        assertFalse(Numerals.isRoman("Hello"));
        assertTrue(Numerals.isRoman("VII."));
    }

    @Test
    void parsesWordsAndDigits() {
        assertEquals(1, Numerals.parse("ПЕРВАЯ"));
        assertEquals(3, Numerals.parse("ТРЕТЬЯ"));
        assertEquals(4, Numerals.parse("Четвёртая"));
        assertEquals(15, Numerals.parse("пятнадцатая"));
        assertEquals(1, Numerals.parse("One"));
        assertEquals(12, Numerals.parse("twelfth"));
        assertEquals(7, Numerals.parse("7."));
        assertEquals(14, Numerals.parse("XIV"));
        assertNull(Numerals.parse("hello"));
        assertNull(Numerals.parse(null));
    }
}
