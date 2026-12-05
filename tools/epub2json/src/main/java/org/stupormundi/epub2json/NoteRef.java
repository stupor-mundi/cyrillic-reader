package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A footnote marker that was removed from the text of a paragraph: where it stood and which note it pointed to.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class NoteRef {

    /** The marker stood after this many characters of the paragraph's {@code text}. */
    public int at;

    /** The link target as written in the marker, for example {@code #cite_note-n1-1}; null if it had none. */
    public String to;

    /** Index in the {@code paragraphs} list of the paragraph that holds the note, or null if not found. */
    public Integer note;

    public NoteRef() {
    }

    public NoteRef(int at, String to) {
        this.at = at;
        this.to = to;
    }
}
