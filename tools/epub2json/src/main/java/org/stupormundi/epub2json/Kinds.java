package org.stupormundi.epub2json;

import java.util.List;

/**
 * The labels a paragraph can carry in {@code kind}. Only {@link #BODY} and {@link #HEADING} are text that is
 * read in the audiobook; the rest is kept in the output but left out when {@code textprep} builds
 * {@code ru.json} / {@code en.json}.
 */
final class Kinds {

    static final String BODY = "body";
    static final String HEADING = "heading";
    static final String NOTE = "note";
    static final String FRONT = "front";
    static final String BACK = "back";
    static final String OTHER = "other";

    static final List<String> ALL = List.of(BODY, HEADING, NOTE, FRONT, BACK, OTHER);

    private Kinds() {
    }

    static void require(String kind) {
        if (!ALL.contains(kind)) {
            throw new IllegalArgumentException("Unknown kind \"" + kind + "\"; use one of " + ALL);
        }
    }
}
