package org.stupormundi.epub2json;

import java.util.regex.Pattern;

/** Profile entry that gives every paragraph of the documents whose path matches a fixed kind. */
public class DocumentRule {

    /** Regular expression searched in the document path inside the EPUB (or the text file name). */
    public String path;

    /** The kind to give: front, back, note or other (see {@link Kinds}). */
    public String kind;

    void validate() {
        if (path == null || kind == null) {
            throw new IllegalArgumentException("A documents rule needs 'path' and 'kind'");
        }
        Kinds.require(kind);
        Pattern.compile(path);
    }

    boolean matches(String documentPath) {
        return Pattern.compile(path).matcher(documentPath).find();
    }
}
