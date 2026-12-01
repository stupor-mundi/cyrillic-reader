package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonInclude;

/** What a paragraph is, as a heading: its level name from the profile and, when known, its number. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Heading {

    /** Level used for headings that the markup marks (h1-h6, role="heading") but no profile rule names. */
    public static final String GENERIC_LEVEL = "heading";

    /** Level name from the profile, for example "part" or "chapter". */
    public String level;

    /** Number of the part, chapter, etc. (Roman numerals and number words are converted), or null. */
    public Integer number;

    /** True when a separate title block was merged into this heading. */
    public Boolean joined;

    public Heading() {
    }

    public Heading(String level, Integer number) {
        this.level = level;
        this.number = number;
    }
}
