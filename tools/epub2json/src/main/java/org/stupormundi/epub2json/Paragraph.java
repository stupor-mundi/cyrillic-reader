package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One block of text from an e-book, with the evidence the markup gave about it. Nothing is
 * thrown away: front matter, notes and licence text are paragraphs too, so a later step can
 * label them without extracting again.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Paragraph {

    public String text;

    /** Index into the {@code documents} list of the output. */
    public int doc;

    /** Tag of the block element the text came from, for example "p", "div", "li", "h3". */
    public String tag;

    @JsonProperty("class")
    public String cssClass;

    public String role;

    public Integer ariaLevel;

    public String epubType;

    /** True when the block was centered by an inline style or a class with "center" in it. */
    public Boolean centered;

    /** Number of note references (footnote markers) that were removed from the text. */
    public Integer refs;

    /**
     * The footnote markers removed from the text, in order, with their position and the note they point to
     * (see {@link NoteRef}). Same count as {@link #refs}.
     */
    public java.util.List<NoteRef> noteRefs;

    /** Ids found on the block and the inline elements in it: the targets that note markers can point to. */
    @JsonIgnore
    public java.util.List<String> anchorIds;

    /** Set when the paragraph is a heading. */
    public Heading heading;

    /** What the paragraph is: body, heading, note, front, back or other (see {@link Kinds}). */
    public String kind;

    /** True when the markup itself marks the block as a heading (h1-h6 or role="heading"). */
    @JsonIgnore
    public boolean isStructuralHeading() {
        if ("heading".equals(role)) {
            return true;
        }
        return tag != null && tag.length() == 2 && tag.charAt(0) == 'h' && Character.isDigit(tag.charAt(1));
    }
}
