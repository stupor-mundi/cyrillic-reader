package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How to read one book's markup. Everything is optional: with no profile only headings that the markup
 * itself marks (h1-h6, role="heading") are recognised, and they all get the generic level "heading".
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public class Profile {

    /**
     * Level names from the outermost to the innermost, for example ["volume", "part", "chapter"]. Used for
     * the number checks and the outline. When missing, the order in which {@link #headings} first mention
     * the levels is used.
     */
    public List<String> levels;

    /** Heading rules, tried in order; the first that matches a block decides its level. */
    public List<HeadingRule> headings = new ArrayList<>();

    /**
     * Whole documents (EPUB files, or a text file) that get a fixed kind, for example a commentary file that
     * is not in the audiobook. Matched on the document path; the first rule that matches wins.
     */
    public List<DocumentRule> documents = new ArrayList<>();

    /** Remove footnote markers (superscript links to notes) from the text. */
    public boolean dropNoteRefs = true;

    /**
     * For plain text input: what a single line break inside a paragraph means. "join" (default) makes it a
     * space, which suits hard-wrapped files; "split" makes every line its own paragraph, which suits verse.
     */
    public String txtLines = "join";

    public static Profile empty() {
        return new Profile();
    }

    public static Profile load(Path file) throws IOException {
        Profile profile = new ObjectMapper().readValue(Files.readString(file), Profile.class);
        profile.validate();
        return profile;
    }

    /** The level names, outermost first. */
    public List<String> effectiveLevels() {
        if (levels != null && !levels.isEmpty()) {
            return levels;
        }
        List<String> derived = new ArrayList<>();
        for (HeadingRule rule : headings) {
            if (!derived.contains(rule.level)) {
                derived.add(rule.level);
            }
        }
        return derived;
    }

    public void validate() {
        if (!"join".equals(txtLines) && !"split".equals(txtLines)) {
            throw new IllegalArgumentException("txtLines must be \"join\" or \"split\", not \"" + txtLines + "\"");
        }
        for (HeadingRule rule : headings) {
            rule.compile();
        }
        for (DocumentRule rule : documents) {
            rule.validate();
        }
    }
}
