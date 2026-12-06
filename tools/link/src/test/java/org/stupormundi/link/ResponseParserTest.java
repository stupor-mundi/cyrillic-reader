package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ResponseParserTest {

    @Test
    void parsesPlainJson() {
        AlignResponse r = ResponseParser.parse("{\"groups\":[{\"ru\":[1],\"en\":[1,2],\"confidence\":\"high\"}]}");
        assertEquals(1, r.groups().size());
        assertEquals(2, r.groups().get(0).en().size());
        assertEquals("high", r.groups().get(0).confidence());
    }

    @Test
    void ignoresCodeFencesAndProse() {
        AlignResponse r = ResponseParser.parse(
                "Here you go:\n```json\n{\"groups\":[{\"ru\":[1],\"en\":[1],\"confidence\":\"low\"}],\"note\":\"x\"}\n```\n");
        assertEquals(1, r.groups().size());
    }

    @Test
    void dropsTextAfterTheJsonWhenTheJsonStartsTheReply() {
        AlignResponse r = ResponseParser.parse("{\"groups\":[{\"ru\":[1],\"en\":[1],\"confidence\":\"low\"}]} Hope that helps!");
        assertEquals(1, r.groups().size());
    }

    @Test
    void rejectsGarbageAndNull() {
        assertThrows(IllegalArgumentException.class, () -> ResponseParser.parse("not json"));
        assertThrows(IllegalArgumentException.class, () -> ResponseParser.parse(null));
        assertThrows(IllegalArgumentException.class, () -> ResponseParser.parse("{\"groups\":[{\"ru\":\"one\"}]}"));
    }
}
