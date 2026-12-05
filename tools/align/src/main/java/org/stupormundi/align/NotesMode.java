package org.stupormundi.align;

import java.util.Locale;

/**
 * Whether the footnotes of a paragraph (the {@code notes} of {@code ru.json}) are read aloud in the audio.
 * Some narrators read a note in place of the passage it belongs to (for example the Russian translation of a
 * French passage); others skip notes.
 */
enum NotesMode {
    /** The audio contains the notes, at the place of their marker: they are matched as spoken text. */
    SPOKEN,
    /** The audio does not contain the notes: they are not used. */
    IGNORED,
    /** Decide for each segment: try both and take the notes if they explain clearly more of the transcript. */
    AUTO;

    static NotesMode parse(String text) {
        if (text == null) {
            return AUTO;
        }
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AlignException("align.json: \"notes\" must be \"spoken\", \"ignored\" or \"auto\", not \"" + text + "\"");
        }
    }
}
