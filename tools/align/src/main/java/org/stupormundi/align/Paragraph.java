package org.stupormundi.align;

import java.util.List;

public class Paragraph {
    public String id;
    public String cyr;
    /** Footnotes linked to this paragraph, in text order; empty when there are none. */
    public List<Note> notes = List.of();
}
