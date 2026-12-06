package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LinkTest {

    @Test
    void aRangeCountsBothEndsAsWords() {
        assertEquals(1, new Link.Range("ru-1", 7, 7).wordCount());
        assertEquals(3, new Link.Range("ru-1", 3, 5).wordCount());
        assertEquals(10, new Link.Range("en-2", 0, 9).wordCount());
    }
}
