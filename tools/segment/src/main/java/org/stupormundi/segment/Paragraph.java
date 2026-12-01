package org.stupormundi.segment;

/** A paragraph of {@code ru.json}. Only the fields this tool needs are bound. */
public class Paragraph {
    public String id;
    public String cyr;
    public String lat;
    /** Present on headings written by {@code textprep} from an {@code epub2json} source. */
    public Heading heading;

    /** The level (e.g. "part", "chapter") and, when known, the number of a heading. */
    public static class Heading {
        public String level;
        public Integer number;
    }
}
